package ai.tambo.foundation.ngoma.account

import ai.tambo.foundation.ngoma.models.User
import ai.tambo.foundation.ngoma.models.Session
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.toInstant

object AccountCore {

    private fun escapeJson(value: String): String {
        return buildString {
            value.forEach { character ->
                when (character) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> {
                        if (character.code < 32) {
                            append("\\u")
                            append(character.code.toString(16).padStart(4, '0'))
                        } else {
                            append(character)
                        }
                    }
                }
            }
        }
    }

    private fun userJson(user: User): String {
        val name = escapeJson(user.name_)
        val identifier = escapeJson(user.identifier_)
        val bio = escapeJson(user.bio_)

        val joinedAt = user.joinedAt_
            .toInstant(TimeZone.currentSystemDefault())
            .toEpochMilliseconds()

        return """
            {
                "id": ${user._id_},
                "name": "$name",
                "identifier": "$identifier",
                "bio": "$bio",
                "joinedAt": $joinedAt
            }
        """.trimIndent()
    }

    private fun errorJson(code: String): String {
        return """{"error":"${escapeJson(code)}"}"""
    }

    private fun respond(callback: (String) -> Unit, payload: String) {
        TGate.main { callback(payload) }
    }

    private fun localId(value: Double): Long? {
        if (!value.isFinite() || value <= 0.0 || value % 1.0 != 0.0) return null
        return value.toLong()
    }

    context(TmsScope)
    private fun saveSession(user: User) {
        val sessions = Session.tms.all()
        val session = sessions.firstOrNull() ?: Session()

        session.userLocalId_ = user._id_.toString()
        Session.tms.save(session)

        if (sessions.size > 1) {
            Session.tms.delete(true, sessions.drop(1))
        }
    }

    context(TmsScope)
    private fun clearSession() {
        val sessions = Session.tms.all()

        if (sessions.isNotEmpty()) {
            Session.tms.delete(true, sessions)
        }
    }

    context(TmsScope)
    fun currentUser(): User? {
        val localId = Session.tms.all().firstOrNull()?.userLocalId_?.toLongOrNull()
            ?: return null

        return User.tms.all().firstOrNull { it._id_ == localId }
    }

    fun restoreSession(callback: (String) -> Unit) {
        TGate.data {
            try {
                val session = Session.tms.all().firstOrNull()
                val localId = session?.userLocalId_?.toLongOrNull()

                val user = if (localId != null) {
                    User.tms.all().firstOrNull {
                        it._id_ == localId
                    }
                } else {
                    null
                }

                if (user == null) {
                    clearSession()
                    respond(callback, "")
                } else {
                    respond(callback, userJson(user))
                }
            } catch (_: Throwable) {
                respond(callback, errorJson("SESSION_RESTORE_FAILED"))
            }
        }
    }

    /** Une seule écriture par identifiant : « Awa@Test.ci » et « awa@test.ci » sont le même compte. */
    private fun normalizeIdentifier(value: String): String =
        value.filterNot { it.isWhitespace() }.lowercase()

    // Une empreinte PBKDF2-SHA-256 écrite en hexadécimal : 64 caractères.
    private val fingerprintFormat = Regex("[0-9a-f]{64}")

    // Un sel tiré par crypto.randomUUID() : 36 caractères.
    private val saltFormat = Regex("[0-9a-f-]{36}")

    /** Compare sans s'arrêter à la première différence, pour que la durée ne donne aucun indice. */
    private fun sameFingerprint(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var difference = 0
        for (i in a.indices) difference = difference or (a[i].code xor b[i].code)
        return difference == 0
    }

    context(TmsScope)
    private fun identifierTaken(cleanIdentifier: String): Boolean =
        User.tms.all().any { it.identifier_ == cleanIdentifier }

    /**
     * Inscription. Le sel du compte et l'empreinte du mot de passe arrivent ici, et sont enregistrés
     * ensemble ; un mot de passe en clair est refusé.
     */
    fun register(
        name: String,
        identifier: String,
        passwordSalt: String,
        passwordFingerprint: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                val cleanName = name.trim()
                val cleanIdentifier = normalizeIdentifier(identifier)

                if (cleanName.isBlank() || cleanIdentifier.isBlank()) {
                    respond(callback, errorJson("INVALID_ACCOUNT_DATA"))
                    return@data
                }

                if (!saltFormat.matches(passwordSalt) || !fingerprintFormat.matches(passwordFingerprint)) {
                    respond(callback, errorJson("INVALID_PASSWORD"))
                    return@data
                }

                // Première barrière : un message clair, avant d'écrire.
                if (identifierTaken(cleanIdentifier)) {
                    respond(callback, errorJson("IDENTIFIER_ALREADY_EXISTS"))
                    return@data
                }

                val user = User()
                user.name_ = cleanName
                user.identifier_ = cleanIdentifier
                user.passwordSalt_ = passwordSalt
                user.passwordHash_ = passwordFingerprint
                user.bio_ = ""
                user.joinedAt_ = Clock.System.now()
                    .toLocalDateTime(TimeZone.currentSystemDefault())

                // Seconde barrière : unique() refuse la ligne si un autre compte
                // a pris l'identifiant entre la vérification et l'écriture.
                try {
                    User.tms.save(user)
                } catch (failure: Throwable) {
                    if (!identifierTaken(cleanIdentifier)) throw failure
                    respond(callback, errorJson("IDENTIFIER_ALREADY_EXISTS"))
                    return@data
                }
                saveSession(user)

                respond(callback, userJson(user))
            } catch (_: Throwable) {
                respond(callback, errorJson("ACCOUNT_CREATION_FAILED"))
            }
        }
    }

    /**
     * Le sel enregistré à l'inscription, pour recalculer l'empreinte à la connexion.
     * Sel vide si aucun compte n'a cet identifiant : login() refusera ensuite, comme pour un mauvais mot de passe.
     */
    fun passwordSalt(identifier: String, callback: (String) -> Unit) {
        TGate.data {
            try {
                val cleanIdentifier = normalizeIdentifier(identifier)
                val user = User.tms.all().firstOrNull { it.identifier_ == cleanIdentifier }
                respond(callback, """{"salt":"${escapeJson(user?.passwordSalt_ ?: "")}"}""")
            } catch (_: Throwable) {
                respond(callback, errorJson("LOGIN_FAILED"))
            }
        }
    }

    /**
     * Connexion par identifiant et mot de passe. Le nom affiché et le numéro interne n'ouvrent plus
     * de compte. La réponse est la même pour un compte inconnu et pour un mauvais mot de passe.
     */
    fun login(
        identifier: String,
        passwordFingerprint: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                val cleanIdentifier = normalizeIdentifier(identifier)

                val user = User.tms.all().firstOrNull {
                    it.identifier_ == cleanIdentifier
                }

                if (user == null || !sameFingerprint(user.passwordHash_, passwordFingerprint)) {
                    respond(callback, errorJson("INVALID_CREDENTIALS"))
                    return@data
                }

                saveSession(user)
                respond(callback, userJson(user))
            } catch (_: Throwable) {
                respond(callback, errorJson("LOGIN_FAILED"))
            }
        }
    }

    fun getUsers(query: String, callback: (String) -> Unit) {
        TGate.data {
            try {
                val cleanQuery = query.trim().lowercase()

                val users = User.tms.all().filter { user ->
                    cleanQuery.isBlank() ||
                    user.name_.lowercase().contains(cleanQuery) ||
                    user.identifier_.lowercase().contains(cleanQuery) ||
                    user.bio_.lowercase().contains(cleanQuery)
                }

                respond(
                    callback,
                    users.joinToString(
                        prefix = "[",
                        postfix = "]",
                        separator = ","
                    ) { userJson(it) }
                )
            } catch (_: Throwable) {
                respond(callback, errorJson("USERS_LOAD_FAILED"))
            }
        }
    }

    fun getUser(id: Double, callback: (String) -> Unit) {
        TGate.data {
            try {
                val requestedId = localId(id)
                val user = requestedId?.let { localId ->
                    User.tms.all().firstOrNull { it._id_ == localId }
                }

                respond(callback, user?.let { userJson(it) } ?: "")
            } catch (_: Throwable) {
                respond(callback, errorJson("USER_LOAD_FAILED"))
            }
        }
    }

    fun updateUser(
        id: Double,
        name: String,
        bio: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                val requestedId = localId(id)
                val signedInUser = currentUser()
                if (requestedId == null || signedInUser == null || signedInUser._id_ != requestedId) {
                    respond(callback, errorJson("FORBIDDEN"))
                    return@data
                }

                val user = User.tms.all().firstOrNull {
                    it._id_ == requestedId
                }

                if (user == null) {
                    respond(callback, errorJson("USER_NOT_FOUND"))
                    return@data
                }

                val cleanName = name.trim()

                if (cleanName.isBlank()) {
                    respond(callback, errorJson("INVALID_USER_NAME"))
                    return@data
                }

                user.name_ = cleanName
                user.bio_ = bio.trim()

                User.tms.save(user)

                respond(callback, userJson(user))
            } catch (_: Throwable) {
                respond(callback, errorJson("PROFILE_UPDATE_FAILED"))
            }
        }
    }

    fun deleteUser(id: Double, callback: (String) -> Unit) {
        TGate.data {
            try {
                val requestedId = localId(id)
                val signedInUser = currentUser()
                if (requestedId == null || signedInUser == null || signedInUser._id_ != requestedId) {
                    respond(callback, errorJson("FORBIDDEN"))
                    return@data
                }

                val user = User.tms.all().firstOrNull {
                    it._id_ == requestedId
                }

                if (user == null) {
                    respond(callback, errorJson("USER_NOT_FOUND"))
                    return@data
                }

                val session = Session.tms.all().firstOrNull()
                val isCurrentUser =
                    session?.userLocalId_ == user._id_.toString()

                User.tms.delete(true, listOf(user))

                if (isCurrentUser) {
                    clearSession()
                }

                respond(callback, """{"success":true}""")
            } catch (_: Throwable) {
                respond(callback, errorJson("ACCOUNT_DELETE_FAILED"))
            }
        }
    }

    fun logout(callback: (String) -> Unit) {
        TGate.data {
            try {
                clearSession()
                respond(callback, """{"success":true}""")
            } catch (_: Throwable) {
                respond(callback, errorJson("LOGOUT_FAILED"))
            }
        }
    }
}
