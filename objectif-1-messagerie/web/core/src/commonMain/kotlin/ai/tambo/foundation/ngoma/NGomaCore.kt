
@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.foundation.ngoma.models.Session
import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.ConversationType
import ai.tambo.foundation.ngoma.models.ConversationMember
import ai.tambo.foundation.ngoma.models.MemberRole
import ai.tambo.foundation.ngoma.models.MembershipStatus
import ai.tambo.foundation.ngoma.models.Message
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope
import ai.tambo.tmodeler.tmodelerInit
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

object NGomaCore {

    const val DB_VERSION = 2

    private var ready = false

    fun init(dbName: String): Boolean {
        if (ready) return true

        registerAllTModels()

        if (!tmodelerInit("$dbName-$DB_VERSION")) return false

        ready = true
        return true
    }

    private fun now() =
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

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
        val bio = escapeJson(user.bio_ ?: "")

        return """
            {
                "id": ${user._id_},
                "name": "$name",
                "identifier": "$identifier",
                "bio": "$bio"
            }
        """.trimIndent()
    }

    private fun errorJson(code: String): String {
        return """{"error":"${escapeJson(code)}"}"""
    }

    // =========================================================
    // SESSION HELPERS
    // =========================================================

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

    // =========================================================
    // ACCOUNT
    // =========================================================

    fun restoreSession(callback: (String) -> Unit) {
        TGate.data {
            try {
                val session = Session.tms.all().firstOrNull()
                val localId = session?.userLocalId_?.toLongOrNull()

                val user = if (localId != null) {
                    User.tms.all().firstOrNull { it._id_ == localId }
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
                    (user.bio_ ?: "").lowercase().contains(cleanQuery)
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

    // =========================================================
    // MESSAGING - MEMBERSHIP HELPERS
    // =========================================================

    context(TmsScope)
    private fun ensureMembership(
        conversation: Conversation,
        user: User
    ) {
        val existingActiveMembership = ConversationMember.tms.all().firstOrNull {
            it.conversation_._id_ == conversation._id_ &&
            it.user_._id_ == user._id_ &&
            it.status_ == MembershipStatus.ACTIVE
        }

        if (existingActiveMembership != null) {
            return
        }

        val member = ConversationMember()
        member.conversation_ = conversation
        member.user_ = user
        member.joinedAt_ = now()
        member.role_ = MemberRole.MEMBER
        member.status_ = MembershipStatus.ACTIVE

        ConversationMember.tms.save(member)
    }

    context(TmsScope)
    private fun isActiveMember(
        conversationId: Long,
        userId: Long
    ): Boolean {
        return ConversationMember.tms.all().any {
            it.conversation_._id_ == conversationId &&
            it.user_._id_ == userId &&
            it.status_ == MembershipStatus.ACTIVE
        }
    }

    // =========================================================
    // MESSAGING - GROUP MEMBERSHIP HELPERS
    // =========================================================

    context(TmsScope)
    private fun findActiveMembership(
        conversationId: Long,
        userId: Long
    ): ConversationMember? {
        return ConversationMember.tms.all().firstOrNull {
            it.conversation_._id_ == conversationId &&
            it.user_._id_ == userId &&
            it.status_ == MembershipStatus.ACTIVE
        }
    }

    context(TmsScope)
    private fun isGroupAdmin(
        conversationId: Long,
        userId: Long
    ): Boolean {
        val conversation = Conversation.tms.all().firstOrNull {
            it._id_ == conversationId
        } ?: return false

        if (conversation.type_ != ConversationType.GROUP) {
            return false
        }

        return findActiveMembership(conversationId, userId)
            ?.role_ == MemberRole.ADMIN
    }

    context(TmsScope)
    private fun countActiveGroupAdmins(conversationId: Long): Int {
        return ConversationMember.tms.all().count {
            it.conversation_._id_ == conversationId &&
            it.status_ == MembershipStatus.ACTIVE &&
            it.role_ == MemberRole.ADMIN
        }
    }

    context(TmsScope)
    private fun addGroupMembership(
        conversation: Conversation,
        user: User
    ) {
        val existing = ConversationMember.tms.all().firstOrNull {
            it.conversation_._id_ == conversation._id_ &&
            it.user_._id_ == user._id_
        }

        if (existing != null) {
            existing.status_ = MembershipStatus.ACTIVE
            existing.role_ = MemberRole.MEMBER
            existing.joinedAt_ = now()
            existing.unreadCount_ = 0L
            ConversationMember.tms.save(existing)
            return
        }

        val member = ConversationMember()
        member.conversation_ = conversation
        member.user_ = user
        member.joinedAt_ = now()
        member.role_ = MemberRole.MEMBER
        member.status_ = MembershipStatus.ACTIVE

        ConversationMember.tms.save(member)
    }

    // =========================================================
    // MESSAGING - UNREAD COUNT HELPERS
    // =========================================================

    context(TmsScope)
    private fun incrementUnreadForOtherMembers(
        conversationId: Long,
        senderId: Long
    ) {
        val otherMembers = ConversationMember.tms.all().filter {
            it.conversation_._id_ == conversationId &&
            it.user_._id_ != senderId &&
            it.status_ == MembershipStatus.ACTIVE
        }

        otherMembers.forEach { member ->
            member.unreadCount_ =
                (member.unreadCount_ + 1L).coerceAtLeast(0L)

            ConversationMember.tms.save(member)
        }
    }

    context(TmsScope)
    private fun resetUnreadCount(
        conversationId: Long,
        userId: Long
    ): Boolean {
        val membership = ConversationMember.tms.all().firstOrNull {
            it.conversation_._id_ == conversationId &&
            it.user_._id_ == userId &&
            it.status_ == MembershipStatus.ACTIVE
        } ?: return false

        if (membership.unreadCount_ != 0L) {
            membership.unreadCount_ = 0L
            ConversationMember.tms.save(membership)
        }

        return true
    }

    // =========================================================
    // MESSAGING - REACTION HELPERS
    // =========================================================

    private fun reactionObject(message: Message): JsonObject {
        return message.reactions_ as? JsonObject
            ?: buildJsonObject {}
    }

    private fun reactionCountsJson(message: Message): String {
        val reactions = reactionObject(message)

        val entries = reactions.entries.mapNotNull { (emoji, value) ->
            val users = value as? JsonArray ?: return@mapNotNull null

            if (users.isEmpty()) {
                null
            } else {
                "\"${escapeJson(emoji)}\": ${users.size}"
            }
        }

        return entries.joinToString(
            prefix = "{",
            postfix = "}",
            separator = ","
        )
    }

    // =========================================================
    // MESSAGING - JSON HELPERS
    // =========================================================

    context(TmsScope)
    private fun conversationJson(
        conversation: Conversation,
        currentUserId: Long
    ): String {
        val members = ConversationMember.tms.all().filter {
            it.conversation_._id_ == conversation._id_ &&
            it.status_ == MembershipStatus.ACTIVE
        }

        val currentMembership = members.firstOrNull {
            it.user_._id_ == currentUserId
        }

        val unreadCount = currentMembership?.unreadCount_ ?: 0L

        val isPinned = currentMembership?.isPinned_ ?: false
        val isMuted = currentMembership?.isMuted_ ?: false
        val isArchived = currentMembership?.isArchived_ ?: false

        val currentUser = User.tms.all().firstOrNull {
            it._id_ == currentUserId
        }

        val personalDirectKey = "${currentUserId}_${currentUserId}"

        val isPersonalConversation =
            conversation.type_ == ConversationType.DIRECT &&
            (
                conversation.directKey_ == personalDirectKey ||
                (
                    members.isNotEmpty() &&
                    members.all {
                        it.user_._id_ == currentUserId
                    }
                )
            )

        val displayTitle = when {
            isPersonalConversation -> {
                val name = currentUser?.name_
                    ?: members.firstOrNull()?.user_?.name_
                    ?: conversation.title_

                "$name (vous)"
            }

            conversation.type_ == ConversationType.DIRECT -> {
                members.firstOrNull {
                    it.user_._id_ != currentUserId
                }?.user_?.name_ ?: conversation.title_
            }

            else -> conversation.title_
        }

        val membersJson = members.joinToString(
            prefix = "[",
            postfix = "]",
            separator = ","
        ) { member ->
            val user = member.user_

            """
            {
                "id": ${user._id_},
                "name": "${escapeJson(user.name_)}",
                "identifier": "${escapeJson(user.identifier_)}",
                "role": "${member.role_}"
            }
            """.trimIndent()
        }

        return """
            {
                "id": ${conversation._id_},
                "title": "${escapeJson(displayTitle)}",
                "type": "${conversation.type_}",
                "createdAt": "${conversation.createdAt_}",
                "createdBy": ${conversation.createdBy_._id_},
                "unread": $unreadCount,
                "pinned": $isPinned,
                "muted": $isMuted,
                "archived": $isArchived,
                "members": $membersJson
            }
        """.trimIndent()
    }

    context(TmsScope)
    private fun messageJson(message: Message): String {
        val timestamp = message.time_
            .toInstant(TimeZone.currentSystemDefault())
            .toEpochMilliseconds()

        val reactionsJson = reactionCountsJson(message)

        val replyToId = try {
            message.replyTo_._id_.toString()
        } catch (_: Throwable) {
            "null"
        }

        return """
            {
                "id": ${message._id_},
                "conversationId": ${message.conversation_._id_},
                "authorId": ${message.author_._id_},
                "text": "${escapeJson(message.text_)}",
                "time": $timestamp,
                "replyToId": $replyToId,
                "edited": ${message.edited_},
                "deleted": ${message.deleted_},
                "reactions": $reactionsJson
            }
        """.trimIndent()
    }

    // =========================================================
    // MESSAGING - CONVERSATION PREFERENCES
    // =========================================================

    fun setConversationPreference(
        currentUserId: Double,
        conversationId: Double,
        preference: String,
        value: Boolean,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !conversationId.isFinite() ||
                    currentUserId <= 0.0 ||
                    conversationId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    conversationId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_CONVERSATION_OR_USER_ID"))
                    return@data
                }

                val userId = currentUserId.toLong()
                val targetConversationId = conversationId.toLong()

                val userExists = User.tms.all().any {
                    it._id_ == userId
                }

                if (!userExists) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val conversation = Conversation.tms.all().firstOrNull {
                    it._id_ == targetConversationId
                }

                if (conversation == null) {
                    callback(errorJson("CONVERSATION_NOT_FOUND"))
                    return@data
                }

                val membership = ConversationMember.tms.all().firstOrNull {
                    it.conversation_._id_ == targetConversationId &&
                    it.user_._id_ == userId &&
                    it.status_ == MembershipStatus.ACTIVE
                }

                if (membership == null) {
                    callback(errorJson("NOT_CONVERSATION_MEMBER"))
                    return@data
                }

                when (preference.trim().uppercase()) {
                    "PINNED" -> membership.isPinned_ = value
                    "MUTED" -> membership.isMuted_ = value
                    "ARCHIVED" -> membership.isArchived_ = value
                    else -> {
                        callback(errorJson("INVALID_CONVERSATION_PREFERENCE"))
                        return@data
                    }
                }

                ConversationMember.tms.save(membership)

                callback(conversationJson(conversation, userId))
            } catch (_: Throwable) {
                callback(errorJson("CONVERSATION_PREFERENCE_UPDATE_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - CREATE DIRECT CONVERSATION
    // =========================================================

    fun createDirectConversation(
        currentUserId: Double,
        targetUserId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !targetUserId.isFinite() ||
                    currentUserId <= 0.0 ||
                    targetUserId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    targetUserId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_USER_ID"))
                    return@data
                }

                val currentId = currentUserId.toLong()
                val targetId = targetUserId.toLong()

                val users = User.tms.all()

                val currentUser = users.firstOrNull {
                    it._id_ == currentId
                }

                val targetUser = users.firstOrNull {
                    it._id_ == targetId
                }

                if (currentUser == null) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                if (targetUser == null) {
                    callback(errorJson("TARGET_USER_NOT_FOUND"))
                    return@data
                }

                val directKey = listOf(currentId, targetId)
                    .sorted()
                    .joinToString("_")

                val existingConversation = Conversation.tms.all()
                    .firstOrNull {
                        it.type_ == ConversationType.DIRECT &&
                        it.directKey_ == directKey
                    }

                val conversationTitle = if (currentId == targetId) {
                    currentUser.name_
                } else {
                    targetUser.name_
                }

                val conversation = existingConversation ?: Conversation().also {
                    it.title_ = conversationTitle
                    it.type_ = ConversationType.DIRECT
                    it.createdAt_ = now()
                    it.createdBy_ = currentUser
                    it.directKey_ = directKey

                    Conversation.tms.save(it)
                }

                if (
                    currentId == targetId &&
                    conversation.title_ != currentUser.name_
                ) {
                    conversation.title_ = currentUser.name_
                    Conversation.tms.save(conversation)
                }

                ensureMembership(conversation, currentUser)
                ensureMembership(conversation, targetUser)

                callback(conversationJson(conversation, currentId))
            } catch (_: Throwable) {
                callback(errorJson("DIRECT_CONVERSATION_CREATE_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - CREATE GROUP CONVERSATION
    // =========================================================

    fun createGroupConversation(
        currentUserId: Double,
        title: String,
        memberIdsCsv: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    currentUserId <= 0.0 ||
                    currentUserId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_USER_ID"))
                    return@data
                }

                val currentId = currentUserId.toLong()
                val cleanTitle = title.trim()

                if (cleanTitle.isBlank()) {
                    callback(errorJson("INVALID_GROUP_TITLE"))
                    return@data
                }

                if (cleanTitle.length > 80) {
                    callback(errorJson("GROUP_TITLE_TOO_LONG"))
                    return@data
                }

                val currentUser = User.tms.all().firstOrNull {
                    it._id_ == currentId
                }

                if (currentUser == null) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val rawIds = memberIdsCsv
                    .split(",")
                    .map { it.trim() }
                    .filter { it.isNotBlank() }

                if (rawIds.any { it.toLongOrNull() == null }) {
                    callback(errorJson("INVALID_GROUP_MEMBER_IDS"))
                    return@data
                }

                val memberIds = rawIds
                    .map { it.toLong() }
                    .filter { it != currentId }
                    .distinct()

                if (memberIds.isEmpty()) {
                    callback(errorJson("GROUP_REQUIRES_OTHER_MEMBERS"))
                    return@data
                }

                val allUsers = User.tms.all()

                val invitedUsers = memberIds.mapNotNull { id ->
                    allUsers.firstOrNull { it._id_ == id }
                }

                if (invitedUsers.size != memberIds.size) {
                    callback(errorJson("GROUP_MEMBER_NOT_FOUND"))
                    return@data
                }

                val conversation = Conversation()
                conversation.title_ = cleanTitle
                conversation.type_ = ConversationType.GROUP
                conversation.createdAt_ = now()
                conversation.createdBy_ = currentUser

                Conversation.tms.save(conversation)

                val creatorMembership = ConversationMember()
                creatorMembership.conversation_ = conversation
                creatorMembership.user_ = currentUser
                creatorMembership.joinedAt_ = now()
                creatorMembership.role_ = MemberRole.ADMIN
                creatorMembership.status_ = MembershipStatus.ACTIVE

                ConversationMember.tms.save(creatorMembership)

                invitedUsers.forEach { invitedUser ->
                    addGroupMembership(conversation, invitedUser)
                }

                callback(conversationJson(conversation, currentId))
            } catch (_: Throwable) {
                callback(errorJson("GROUP_CREATION_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - ADD GROUP MEMBER
    // =========================================================

    fun addGroupMember(
        currentUserId: Double,
        conversationId: Double,
        targetUserId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !conversationId.isFinite() ||
                    !targetUserId.isFinite() ||
                    currentUserId <= 0.0 ||
                    conversationId <= 0.0 ||
                    targetUserId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    conversationId % 1.0 != 0.0 ||
                    targetUserId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_GROUP_MEMBER_DATA"))
                    return@data
                }

                val currentId = currentUserId.toLong()
                val groupId = conversationId.toLong()
                val targetId = targetUserId.toLong()

                val conversation = Conversation.tms.all().firstOrNull {
                    it._id_ == groupId
                }

                if (conversation == null) {
                    callback(errorJson("CONVERSATION_NOT_FOUND"))
                    return@data
                }

                if (conversation.type_ != ConversationType.GROUP) {
                    callback(errorJson("NOT_A_GROUP_CONVERSATION"))
                    return@data
                }

                if (!isGroupAdmin(groupId, currentId)) {
                    callback(errorJson("GROUP_ADMIN_REQUIRED"))
                    return@data
                }

                val targetUser = User.tms.all().firstOrNull {
                    it._id_ == targetId
                }

                if (targetUser == null) {
                    callback(errorJson("TARGET_USER_NOT_FOUND"))
                    return@data
                }

                if (findActiveMembership(groupId, targetId) != null) {
                    callback(errorJson("USER_ALREADY_GROUP_MEMBER"))
                    return@data
                }

                addGroupMembership(conversation, targetUser)

                callback(conversationJson(conversation, currentId))
            } catch (_: Throwable) {
                callback(errorJson("GROUP_MEMBER_ADD_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - REMOVE GROUP MEMBER
    // =========================================================

    fun removeGroupMember(
        currentUserId: Double,
        conversationId: Double,
        targetUserId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !conversationId.isFinite() ||
                    !targetUserId.isFinite() ||
                    currentUserId <= 0.0 ||
                    conversationId <= 0.0 ||
                    targetUserId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    conversationId % 1.0 != 0.0 ||
                    targetUserId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_GROUP_MEMBER_DATA"))
                    return@data
                }

                val currentId = currentUserId.toLong()
                val groupId = conversationId.toLong()
                val targetId = targetUserId.toLong()

                val conversation = Conversation.tms.all().firstOrNull {
                    it._id_ == groupId
                }

                if (conversation == null) {
                    callback(errorJson("CONVERSATION_NOT_FOUND"))
                    return@data
                }

                if (conversation.type_ != ConversationType.GROUP) {
                    callback(errorJson("NOT_A_GROUP_CONVERSATION"))
                    return@data
                }

                if (!isGroupAdmin(groupId, currentId)) {
                    callback(errorJson("GROUP_ADMIN_REQUIRED"))
                    return@data
                }

                val targetMembership = findActiveMembership(groupId, targetId)

                if (targetMembership == null) {
                    callback(errorJson("TARGET_NOT_ACTIVE_GROUP_MEMBER"))
                    return@data
                }

                if (
                    targetMembership.role_ == MemberRole.ADMIN &&
                    countActiveGroupAdmins(groupId) <= 1
                ) {
                    callback(errorJson("CANNOT_REMOVE_LAST_GROUP_ADMIN"))
                    return@data
                }

                targetMembership.status_ = MembershipStatus.REMOVED
                targetMembership.leftAt_ = now()

                ConversationMember.tms.save(targetMembership)

                callback(conversationJson(conversation, currentId))
            } catch (_: Throwable) {
                callback(errorJson("GROUP_MEMBER_REMOVE_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - UPDATE GROUP MEMBER ROLE
    // =========================================================

    fun updateGroupMemberRole(
        currentUserId: Double,
        conversationId: Double,
        targetUserId: Double,
        newRole: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !conversationId.isFinite() ||
                    !targetUserId.isFinite() ||
                    currentUserId <= 0.0 ||
                    conversationId <= 0.0 ||
                    targetUserId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    conversationId % 1.0 != 0.0 ||
                    targetUserId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_GROUP_MEMBER_DATA"))
                    return@data
                }

                val currentId = currentUserId.toLong()
                val groupId = conversationId.toLong()
                val targetId = targetUserId.toLong()

                val role = when (newRole.trim().uppercase()) {
                    "ADMIN" -> MemberRole.ADMIN
                    "MEMBER" -> MemberRole.MEMBER
                    else -> {
                        callback(errorJson("INVALID_GROUP_MEMBER_ROLE"))
                        return@data
                    }
                }

                val conversation = Conversation.tms.all().firstOrNull {
                    it._id_ == groupId
                }

                if (conversation == null) {
                    callback(errorJson("CONVERSATION_NOT_FOUND"))
                    return@data
                }

                if (conversation.type_ != ConversationType.GROUP) {
                    callback(errorJson("NOT_A_GROUP_CONVERSATION"))
                    return@data
                }

                if (!isGroupAdmin(groupId, currentId)) {
                    callback(errorJson("GROUP_ADMIN_REQUIRED"))
                    return@data
                }

                val targetMembership = findActiveMembership(groupId, targetId)

                if (targetMembership == null) {
                    callback(errorJson("TARGET_NOT_ACTIVE_GROUP_MEMBER"))
                    return@data
                }

                if (
                    targetMembership.role_ == MemberRole.ADMIN &&
                    role == MemberRole.MEMBER &&
                    countActiveGroupAdmins(groupId) <= 1
                ) {
                    callback(errorJson("CANNOT_DEMOTE_LAST_GROUP_ADMIN"))
                    return@data
                }

                targetMembership.role_ = role
                ConversationMember.tms.save(targetMembership)

                callback(conversationJson(conversation, currentId))
            } catch (_: Throwable) {
                callback(errorJson("GROUP_MEMBER_ROLE_UPDATE_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - GET USER CONVERSATIONS
    // =========================================================

    fun getConversations(
        userId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !userId.isFinite() ||
                    userId <= 0.0 ||
                    userId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_USER_ID"))
                    return@data
                }

                val currentId = userId.toLong()

                val user = User.tms.all().firstOrNull {
                    it._id_ == currentId
                }

                if (user == null) {
                    callback(errorJson("USER_NOT_FOUND"))
                    return@data
                }

                val memberships = ConversationMember.tms.all().filter {
                    it.user_._id_ == currentId &&
                    it.status_ == MembershipStatus.ACTIVE
                }

                val conversations = memberships
                    .map { it.conversation_ }
                    .distinctBy { it._id_ }

                callback(
                    conversations.joinToString(
                        prefix = "[",
                        postfix = "]",
                        separator = ","
                    ) {
                        conversationJson(it, currentId)
                    }
                )
            } catch (_: Throwable) {
                callback(errorJson("CONVERSATIONS_LOAD_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - SEND MESSAGE
    // =========================================================

    fun sendMessage(
        currentUserId: Double,
        conversationId: Double,
        text: String,
        replyToId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !conversationId.isFinite() ||
                    currentUserId <= 0.0 ||
                    conversationId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    conversationId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_CONVERSATION_OR_USER_ID"))
                    return@data
                }

                val userId = currentUserId.toLong()
                val targetConversationId = conversationId.toLong()
                val cleanText = text.trim()

                if (cleanText.isBlank()) {
                    callback(errorJson("EMPTY_MESSAGE"))
                    return@data
                }

                val user = User.tms.all().firstOrNull {
                    it._id_ == userId
                }

                if (user == null) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val conversation = Conversation.tms.all().firstOrNull {
                    it._id_ == targetConversationId
                }

                if (conversation == null) {
                    callback(errorJson("CONVERSATION_NOT_FOUND"))
                    return@data
                }

                if (!isActiveMember(targetConversationId, userId)) {
                    callback(errorJson("NOT_CONVERSATION_MEMBER"))
                    return@data
                }

                if (!replyToId.isFinite()) {
                    callback(errorJson("INVALID_REPLY_MESSAGE_ID"))
                    return@data
                }

                if (replyToId < 0.0 || replyToId % 1.0 != 0.0) {
                    callback(errorJson("INVALID_REPLY_MESSAGE_ID"))
                    return@data
                }

                val replyTarget = if (replyToId > 0.0) {
                    val targetMessageId = replyToId.toLong()

                    val parentMessage = Message.tms.all().firstOrNull {
                        it._id_ == targetMessageId
                    }

                    if (parentMessage == null) {
                        callback(errorJson("REPLY_MESSAGE_NOT_FOUND"))
                        return@data
                    }

                    if (parentMessage.conversation_._id_ != targetConversationId) {
                        callback(errorJson("REPLY_MESSAGE_CONVERSATION_MISMATCH"))
                        return@data
                    }

                    parentMessage
                } else {
                    null
                }

                val message = Message()
                message.conversation_ = conversation
                message.author_ = user
                message.text_ = cleanText
                message.time_ = now()
                message.edited_ = false
                message.deleted_ = false
                message.reactions_ = buildJsonObject {}

                if (replyTarget != null) {
                    message.replyTo_ = replyTarget
                }

                Message.tms.save(message)

                incrementUnreadForOtherMembers(
                    conversationId = targetConversationId,
                    senderId = userId
                )

                callback(messageJson(message))
            } catch (_: Throwable) {
                callback(errorJson("MESSAGE_SEND_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - MARK CONVERSATION AS READ
    // =========================================================

    fun markConversationRead(
        currentUserId: Double,
        conversationId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !conversationId.isFinite() ||
                    currentUserId <= 0.0 ||
                    conversationId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    conversationId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_CONVERSATION_OR_USER_ID"))
                    return@data
                }

                val userId = currentUserId.toLong()
                val targetConversationId = conversationId.toLong()

                val userExists = User.tms.all().any {
                    it._id_ == userId
                }

                if (!userExists) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val conversationExists = Conversation.tms.all().any {
                    it._id_ == targetConversationId
                }

                if (!conversationExists) {
                    callback(errorJson("CONVERSATION_NOT_FOUND"))
                    return@data
                }

                val wasMember = resetUnreadCount(
                    conversationId = targetConversationId,
                    userId = userId
                )

                if (!wasMember) {
                    callback(errorJson("NOT_CONVERSATION_MEMBER"))
                    return@data
                }

                callback(
                    """{"success":true,"conversationId":$targetConversationId,"unread":0}"""
                )
            } catch (_: Throwable) {
                callback(errorJson("MARK_CONVERSATION_READ_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - GET MESSAGES
    // =========================================================

    fun getMessages(
        currentUserId: Double,
        conversationId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !conversationId.isFinite() ||
                    currentUserId <= 0.0 ||
                    conversationId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    conversationId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_CONVERSATION_OR_USER_ID"))
                    return@data
                }

                val userId = currentUserId.toLong()
                val targetConversationId = conversationId.toLong()

                val userExists = User.tms.all().any {
                    it._id_ == userId
                }

                if (!userExists) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val conversationExists = Conversation.tms.all().any {
                    it._id_ == targetConversationId
                }

                if (!conversationExists) {
                    callback(errorJson("CONVERSATION_NOT_FOUND"))
                    return@data
                }

                if (!isActiveMember(targetConversationId, userId)) {
                    callback(errorJson("NOT_CONVERSATION_MEMBER"))
                    return@data
                }

                val messages = Message.tms.all()
                    .filter {
                        it.conversation_._id_ == targetConversationId
                    }
                    .sortedBy { it._id_ }

                callback(
                    messages.joinToString(
                        prefix = "[",
                        postfix = "]",
                        separator = ","
                    ) {
                        messageJson(it)
                    }
                )
            } catch (_: Throwable) {
                callback(errorJson("MESSAGES_LOAD_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - TOGGLE REACTION
    // =========================================================

    fun toggleReaction(
        currentUserId: Double,
        messageId: Double,
        emoji: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !messageId.isFinite() ||
                    currentUserId <= 0.0 ||
                    messageId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    messageId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_USER_OR_MESSAGE_ID"))
                    return@data
                }

                val userId = currentUserId.toLong()
                val targetMessageId = messageId.toLong()
                val cleanEmoji = emoji.trim()

                if (cleanEmoji.isBlank() || cleanEmoji.length > 16) {
                    callback(errorJson("INVALID_REACTION"))
                    return@data
                }

                val user = User.tms.all().firstOrNull {
                    it._id_ == userId
                }

                if (user == null) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val message = Message.tms.all().firstOrNull {
                    it._id_ == targetMessageId
                }

                if (message == null) {
                    callback(errorJson("MESSAGE_NOT_FOUND"))
                    return@data
                }

                val conversationId = message.conversation_._id_

                if (!isActiveMember(conversationId, userId)) {
                    callback(errorJson("NOT_CONVERSATION_MEMBER"))
                    return@data
                }

                if (message.deleted_) {
                    callback(errorJson("MESSAGE_ALREADY_DELETED"))
                    return@data
                }

                val currentReactions = reactionObject(message)

                val existingUserIds = (
                    currentReactions[cleanEmoji] as? JsonArray
                )?.mapNotNull { element ->
                    (element as? JsonPrimitive)?.longOrNull
                } ?: emptyList()

                val isRemoving = userId in existingUserIds

                val updatedUserIds = if (isRemoving) {
                    existingUserIds.filterNot { it == userId }
                } else {
                    existingUserIds + userId
                }.distinct()

                val updatedReactions = buildJsonObject {
                    currentReactions.forEach { (key, value) ->
                        if (key != cleanEmoji) {
                            put(key, value)
                        }
                    }

                    if (updatedUserIds.isNotEmpty()) {
                        put(
                            cleanEmoji,
                            buildJsonArray {
                                updatedUserIds.forEach { id ->
                                    add(JsonPrimitive(id))
                                }
                            }
                        )
                    }
                }

                message.reactions_ = updatedReactions

                Message.tms.save(message)

                callback(messageJson(message))
            } catch (_: Throwable) {
                callback(errorJson("REACTION_UPDATE_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - EDIT MESSAGE
    // =========================================================

    fun editMessage(
        currentUserId: Double,
        messageId: Double,
        newText: String,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !messageId.isFinite() ||
                    currentUserId <= 0.0 ||
                    messageId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    messageId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_USER_OR_MESSAGE_ID"))
                    return@data
                }

                val userId = currentUserId.toLong()
                val targetMessageId = messageId.toLong()
                val cleanText = newText.trim()

                if (cleanText.isBlank()) {
                    callback(errorJson("EMPTY_MESSAGE"))
                    return@data
                }

                val user = User.tms.all().firstOrNull {
                    it._id_ == userId
                }

                if (user == null) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val message = Message.tms.all().firstOrNull {
                    it._id_ == targetMessageId
                }

                if (message == null) {
                    callback(errorJson("MESSAGE_NOT_FOUND"))
                    return@data
                }

                if (!isActiveMember(message.conversation_._id_, userId)) {
                    callback(errorJson("NOT_CONVERSATION_MEMBER"))
                    return@data
                }

                if (message.author_._id_ != userId) {
                    callback(errorJson("MESSAGE_EDIT_FORBIDDEN"))
                    return@data
                }

                if (message.deleted_) {
                    callback(errorJson("MESSAGE_ALREADY_DELETED"))
                    return@data
                }

                message.text_ = cleanText
                message.edited_ = true

                Message.tms.save(message)

                callback(messageJson(message))
            } catch (_: Throwable) {
                callback(errorJson("MESSAGE_EDIT_FAILED"))
            }
        }
    }

    // =========================================================
    // MESSAGING - DELETE MESSAGE
    // =========================================================

    fun deleteMessage(
        currentUserId: Double,
        messageId: Double,
        callback: (String) -> Unit
    ) {
        TGate.data {
            try {
                if (
                    !currentUserId.isFinite() ||
                    !messageId.isFinite() ||
                    currentUserId <= 0.0 ||
                    messageId <= 0.0 ||
                    currentUserId % 1.0 != 0.0 ||
                    messageId % 1.0 != 0.0
                ) {
                    callback(errorJson("INVALID_USER_OR_MESSAGE_ID"))
                    return@data
                }

                val userId = currentUserId.toLong()
                val targetMessageId = messageId.toLong()

                val user = User.tms.all().firstOrNull {
                    it._id_ == userId
                }

                if (user == null) {
                    callback(errorJson("CURRENT_USER_NOT_FOUND"))
                    return@data
                }

                val message = Message.tms.all().firstOrNull {
                    it._id_ == targetMessageId
                }

                if (message == null) {
                    callback(errorJson("MESSAGE_NOT_FOUND"))
                    return@data
                }

                if (!isActiveMember(message.conversation_._id_, userId)) {
                    callback(errorJson("NOT_CONVERSATION_MEMBER"))
                    return@data
                }

                if (message.author_._id_ != userId) {
                    callback(errorJson("MESSAGE_DELETE_FORBIDDEN"))
                    return@data
                }

                if (message.deleted_) {
                    callback(errorJson("MESSAGE_ALREADY_DELETED"))
                    return@data
                }

                message.deleted_ = true
                message.text_ = ""

                Message.tms.save(message)

                callback(messageJson(message))
            } catch (_: Throwable) {
                callback(errorJson("MESSAGE_DELETE_FAILED"))
            }
        }
    }
}

// =============================================================
// JAVASCRIPT EXPORTS
// =============================================================

@JsExport
@JsName("ngomaInit")
fun ngomaInit(dbName: String): Boolean = try {
    NGomaCore.init(dbName)
} catch (_: Throwable) {
    false
}

@JsExport
@JsName("ngomaRestoreSession")
fun ngomaRestoreSession(callback: (String) -> Unit) {
    NGomaCore.restoreSession(callback)
}

@JsExport
@JsName("ngomaRegister")
fun ngomaRegister(
    name: String,
    identifier: String,
    password: String,
    callback: (String) -> Unit
) {
    NGomaCore.register(name, identifier, callback)
}

@JsExport
@JsName("ngomaLogin")
fun ngomaLogin(
    identifier: String,
    password: String,
    callback: (String) -> Unit
) {
    NGomaCore.login(identifier, callback)
}

@JsExport
@JsName("ngomaGetUsers")
fun ngomaGetUsers(query: String, callback: (String) -> Unit) {
    NGomaCore.getUsers(query, callback)
}

@JsExport
@JsName("ngomaGetUser")
fun ngomaGetUser(id: Double, callback: (String) -> Unit) {
    NGomaCore.getUser(id, callback)
}

@JsExport
@JsName("ngomaUpdateUser")
fun ngomaUpdateUser(
    id: Double,
    name: String,
    bio: String,
    callback: (String) -> Unit
) {
    NGomaCore.updateUser(id, name, bio, callback)
}

@JsExport
@JsName("ngomaDeleteUser")
fun ngomaDeleteUser(id: Double, callback: (String) -> Unit) {
    NGomaCore.deleteUser(id, callback)
}

@JsExport
@JsName("ngomaLogout")
fun ngomaLogout(callback: (String) -> Unit) {
    NGomaCore.logout(callback)
}

@JsExport
@JsName("ngomaCreateDirectConversation")
fun ngomaCreateDirectConversation(
    currentUserId: Double,
    targetUserId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.createDirectConversation(
        currentUserId,
        targetUserId,
        callback
    )
}

@JsExport
@JsName("ngomaCreateGroupConversation")
fun ngomaCreateGroupConversation(
    currentUserId: Double,
    title: String,
    memberIdsCsv: String,
    callback: (String) -> Unit
) {
    NGomaCore.createGroupConversation(
        currentUserId,
        title,
        memberIdsCsv,
        callback
    )
}

@JsExport
@JsName("ngomaAddGroupMember")
fun ngomaAddGroupMember(
    currentUserId: Double,
    conversationId: Double,
    targetUserId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.addGroupMember(
        currentUserId,
        conversationId,
        targetUserId,
        callback
    )
}

@JsExport
@JsName("ngomaRemoveGroupMember")
fun ngomaRemoveGroupMember(
    currentUserId: Double,
    conversationId: Double,
    targetUserId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.removeGroupMember(
        currentUserId,
        conversationId,
        targetUserId,
        callback
    )
}

@JsExport
@JsName("ngomaUpdateGroupMemberRole")
fun ngomaUpdateGroupMemberRole(
    currentUserId: Double,
    conversationId: Double,
    targetUserId: Double,
    newRole: String,
    callback: (String) -> Unit
) {
    NGomaCore.updateGroupMemberRole(
        currentUserId,
        conversationId,
        targetUserId,
        newRole,
        callback
    )
}

@JsExport
@JsName("ngomaGetConversations")
fun ngomaGetConversations(
    userId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.getConversations(userId, callback)
}

@JsExport
@JsName("ngomaSetConversationPreference")
fun ngomaSetConversationPreference(
    currentUserId: Double,
    conversationId: Double,
    preference: String,
    value: Boolean,
    callback: (String) -> Unit
) {
    NGomaCore.setConversationPreference(
        currentUserId,
        conversationId,
        preference,
        value,
        callback
    )
}

@JsExport
@JsName("ngomaSendMessage")
fun ngomaSendMessage(
    currentUserId: Double,
    conversationId: Double,
    text: String,
    replyToId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.sendMessage(
        currentUserId,
        conversationId,
        text,
        replyToId,
        callback
    )
}

@JsExport
@JsName("ngomaMarkConversationRead")
fun ngomaMarkConversationRead(
    currentUserId: Double,
    conversationId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.markConversationRead(
        currentUserId,
        conversationId,
        callback
    )
}

@JsExport
@JsName("ngomaGetMessages")
fun ngomaGetMessages(
    currentUserId: Double,
    conversationId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.getMessages(
        currentUserId,
        conversationId,
        callback
    )
}

@JsExport
@JsName("ngomaToggleReaction")
fun ngomaToggleReaction(
    currentUserId: Double,
    messageId: Double,
    emoji: String,
    callback: (String) -> Unit
) {
    NGomaCore.toggleReaction(
        currentUserId,
        messageId,
        emoji,
        callback
    )
}

@JsExport
@JsName("ngomaEditMessage")
fun ngomaEditMessage(
    currentUserId: Double,
    messageId: Double,
    newText: String,
    callback: (String) -> Unit
) {
    NGomaCore.editMessage(
        currentUserId,
        messageId,
        newText,
        callback
    )
}

@JsExport
@JsName("ngomaDeleteMessage")
fun ngomaDeleteMessage(
    currentUserId: Double,
    messageId: Double,
    callback: (String) -> Unit
) {
    NGomaCore.deleteMessage(
        currentUserId,
        messageId,
        callback
    )
}



// =============================================================
// POSTS AND COMMENTS - JAVASCRIPT EXPORTS
// =============================================================

@JsExport
@JsName("ngomaGetPosts")
fun ngomaGetPosts(callback: (String) -> Unit) {
    PostController.listPosts(callback)
}

@JsExport
@JsName("ngomaPublishPost")
fun ngomaPublishPost(
    authorId: Double,
    caption: String,
    mediaUrl: String,
    mediaType: String,
    callback: (String) -> Unit
) {
    PostController.publishPost(
        authorId,
        caption,
        mediaUrl,
        mediaType,
        callback
    )
}

@JsExport
@JsName("ngomaEditPost")
fun ngomaEditPost(
    postId: Double,
    authorId: Double,
    caption: String,
    callback: (String) -> Unit
) {
    PostController.editPost(postId, authorId, caption, callback)
}

@JsExport
@JsName("ngomaDeletePost")
fun ngomaDeletePost(
    postId: Double,
    authorId: Double,
    callback: (String) -> Unit
) {
    PostController.removePost(postId, authorId, callback)
}

@JsExport
@JsName("ngomaTogglePostLike")
fun ngomaTogglePostLike(
    postId: Double,
    userId: Double,
    callback: (String) -> Unit
) {
    PostController.toggleLike(postId, userId, callback)
}

@JsExport
@JsName("ngomaGetComments")
fun ngomaGetComments(
    postId: Double,
    callback: (String) -> Unit
) {
    CommentCore.list(postId, callback)
}

@JsExport
@JsName("ngomaAddComment")
fun ngomaAddComment(
    postId: Double,
    authorId: Double,
    text: String,
    parentId: Double,
    callback: (String) -> Unit
) {
    CommentCore.add(postId, authorId, text, parentId, callback)
}

@JsExport
@JsName("ngomaEditComment")
fun ngomaEditComment(
    commentId: Double,
    userId: Double,
    text: String,
    callback: (String) -> Unit
) {
    CommentCore.edit(commentId, userId, text, callback)
}

@JsExport
@JsName("ngomaDeleteComment")
fun ngomaDeleteComment(
    commentId: Double,
    userId: Double,
    callback: (String) -> Unit
) {
    CommentCore.delete(commentId, userId, callback)
}

@JsExport
@JsName("ngomaToggleCommentLike")
fun ngomaToggleCommentLike(
    commentId: Double,
    userId: Double,
    callback: (String) -> Unit
) {
    CommentCore.toggleLike(commentId, userId, callback)
}
