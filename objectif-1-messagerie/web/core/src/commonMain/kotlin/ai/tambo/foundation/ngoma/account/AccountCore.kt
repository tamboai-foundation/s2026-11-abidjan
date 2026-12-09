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
                    callback("")
                } else {
                    callback(userJson(user))
                }
            } catch (_: Throwable) {
                callback(errorJson("SESSION_RESTORE_FAILED"))
            }
        }
    }

    fun register(
        name: String,
        identifier: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                val cleanName = name.trim()
                val cleanIdentifier = identifier.trim()

                if (cleanName.isBlank() || cleanIdentifier.isBlank()) {
                    callback(errorJson("INVALID_ACCOUNT_DATA"))
                    return@data
                }

                val existing = User.tms.all().any {
                    it.identifier_.equals(cleanIdentifier, ignoreCase = true)
                }

                if (existing) {
                    callback(errorJson("IDENTIFIER_ALREADY_EXISTS"))
                    return@data
                }

                val user = User()
                user.name_ = cleanName
                user.identifier_ = cleanIdentifier
                user.bio_ = ""
                user.joinedAt_ = Clock.System.now()
                    .toLocalDateTime(TimeZone.currentSystemDefault())

                User.tms.save(user)
                saveSession(user)

                callback(userJson(user))
            } catch (_: Throwable) {
                callback(errorJson("ACCOUNT_CREATION_FAILED"))
            }
        }
    }

    fun login(
        identifier: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                val cleanIdentifier = identifier.trim()

                val user = User.tms.all().firstOrNull {
                    it.identifier_.equals(cleanIdentifier, ignoreCase = true) ||
                    it.name_.equals(cleanIdentifier, ignoreCase = true) ||
                    it._id_.toString() == cleanIdentifier
                }

                if (user == null) {
                    callback(errorJson("ACCOUNT_NOT_FOUND"))
                    return@data
                }

                saveSession(user)
                callback(userJson(user))
            } catch (_: Throwable) {
                callback(errorJson("LOGIN_FAILED"))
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

                callback(
                    users.joinToString(
                        prefix = "[",
                        postfix = "]",
                        separator = ","
                    ) { userJson(it) }
                )
            } catch (_: Throwable) {
                callback(errorJson("USERS_LOAD_FAILED"))
            }
        }
    }

    fun getUser(id: Double, callback: (String) -> Unit) {
        TGate.data {
            try {
                val user = User.tms.all().firstOrNull {
                    it._id_ == id.toLong()
                }

                callback(user?.let { userJson(it) } ?: "")
            } catch (_: Throwable) {
                callback(errorJson("USER_LOAD_FAILED"))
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
                val user = User.tms.all().firstOrNull {
                    it._id_ == id.toLong()
                }

                if (user == null) {
                    callback(errorJson("USER_NOT_FOUND"))
                    return@data
                }

                val cleanName = name.trim()

                if (cleanName.isBlank()) {
                    callback(errorJson("INVALID_USER_NAME"))
                    return@data
                }

                user.name_ = cleanName
                user.bio_ = bio.trim()

                User.tms.save(user)

                callback(userJson(user))
            } catch (_: Throwable) {
                callback(errorJson("PROFILE_UPDATE_FAILED"))
            }
        }
    }

    fun deleteUser(id: Double, callback: (String) -> Unit) {
        TGate.data {
            try {
                val user = User.tms.all().firstOrNull {
                    it._id_ == id.toLong()
                }

                if (user == null) {
                    callback(errorJson("USER_NOT_FOUND"))
                    return@data
                }

                val session = Session.tms.all().firstOrNull()
                val isCurrentUser =
                    session?.userLocalId_ == user._id_.toString()

                User.tms.delete(true, listOf(user))

                if (isCurrentUser) {
                    clearSession()
                }

                callback("""{"success":true}""")
            } catch (_: Throwable) {
                callback(errorJson("ACCOUNT_DELETE_FAILED"))
            }
        }
    }

    fun logout(callback: (String) -> Unit) {
        TGate.data {
            try {
                clearSession()
                callback("""{"success":true}""")
            } catch (_: Throwable) {
                callback(errorJson("LOGOUT_FAILED"))
            }
        }
    }
}
