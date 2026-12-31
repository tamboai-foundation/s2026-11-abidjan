package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.ConversationMember
import ai.tambo.foundation.ngoma.models.ConversationType
import ai.tambo.foundation.ngoma.models.MemberRole
import ai.tambo.foundation.ngoma.models.MembershipStatus
import ai.tambo.foundation.ngoma.models.Message
import ai.tambo.foundation.ngoma.models.MessageAttachment
import ai.tambo.foundation.ngoma.models.MessageReaction
import ai.tambo.foundation.ngoma.models.Session
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

/** TModeler operations for conversations, messages and their attachments. */
object MessagingCore {
    private class OperationFailure(val code: String) : RuntimeException()

    context(TmsScope)
    private fun currentUser(): User? {
        val localId = Session.tms.all().firstOrNull()?.userLocalId_?.toLongOrNull()
            ?: return null

        return User.tms.get(localId)
    }

    private fun localId(value: Double): Long? {
        if (!value.isFinite() || value <= 0.0 || value % 1.0 != 0.0) return null
        return value.toLong()
    }

    context(TmsScope)
    private fun activeMember(conversationId: Long, userId: Long): ConversationMember? =
        ConversationMember.tms.all().firstOrNull {
            it.conversation_._id_ == conversationId &&
                it.user_._id_ == userId &&
                it.status_ == MembershipStatus.ACTIVE
        }

    context(TmsScope)
    private fun ensureMember(
        conversation: Conversation,
        user: User,
        role: MemberRole = MemberRole.MEMBER,
    ): ConversationMember {
        val existing = ConversationMember.tms.all().firstOrNull {
            it.conversation_._id_ == conversation._id_ &&
                it.user_._id_ == user._id_ &&
                it.status_ == MembershipStatus.ACTIVE
        }

        if (existing != null) return existing

        val member = ConversationMember()
        member.conversation_ = conversation
        member.user_ = user
        member.joinedAt_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
        member.role_ = role
        member.status_ = MembershipStatus.ACTIVE
        ConversationMember.tms.save(member)
        return member
    }

    context(TmsScope)
    private fun activeMembers(conversationId: Long): List<ConversationMember> =
        ConversationMember.tms.all().filter {
            it.conversation_._id_ == conversationId && it.status_ == MembershipStatus.ACTIVE
        }

    /** Le groupe, s'il existe et si la personne connectée en est membre active. */
    context(TmsScope)
    private fun requireGroup(conversationId: Long, user: User): Pair<Conversation, ConversationMember> {
        val member = activeMember(conversationId, user._id_) ?: throw OperationFailure("FORBIDDEN")
        val conversation = Conversation.tms.get(conversationId)
            ?: throw OperationFailure("CONVERSATION_NOT_FOUND")
        if (conversation.type_ != ConversationType.GROUP) throw OperationFailure("NOT_A_GROUP")
        return conversation to member
    }

    /** Termine un passage : l'état dit comment (LEFT ou REMOVED), leftAt dit quand. */
    context(TmsScope)
    private fun closeMembership(member: ConversationMember, status: MembershipStatus) {
        member.status_ = status
        member.leftAt_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
        member.unreadCount_ = 0
        ConversationMember.tms.save(member)
    }

    context(TmsScope)
    private fun encodeMembers(conversationId: Long): String {
        // Une seule ligne par personne : son dernier passage.
        val latest = ConversationMember.tms.all()
            .filter { it.conversation_._id_ == conversationId }
            .groupBy { it.user_._id_ }
            .map { (_, passages) -> passages.maxBy { it._id_ } }
            .sortedBy { it._id_ }

        return buildJsonArray {
            latest.forEach { member ->
                add(
                    buildJsonObject {
                        put("userId", JsonPrimitive(member.user_._id_.toDouble()))
                        put("name", JsonPrimitive(member.user_.name_))
                        put("admin", JsonPrimitive(member.role_ == MemberRole.ADMIN))
                        put("status", JsonPrimitive(member.status_.name.lowercase()))
                        if (member.status_ != MembershipStatus.ACTIVE) {
                            put(
                                "leftAt",
                                JsonPrimitive(
                                    member.leftAt_.toInstant(TimeZone.UTC).toEpochMilliseconds().toDouble(),
                                ),
                            )
                        }
                    },
                )
            }
        }.toString()
    }

    context(TmsScope)
    private fun encodeConversations(user: User): String {
        val latestMessageTimeByConversation = Message.tms.all()
            .groupBy { it.conversation_._id_ }
            .mapValues { (_, messages) ->
                messages.maxOfOrNull {
                    it.time_.toInstant(TimeZone.UTC).toEpochMilliseconds()
                } ?: 0L
            }
        val allMembers = ConversationMember.tms.all()
        val memberships = ConversationMember.tms.all()
            .filter {
                it.user_._id_ == user._id_ && it.status_ == MembershipStatus.ACTIVE
            }
            .distinctBy { it.conversation_._id_ }
            .sortedByDescending {
                latestMessageTimeByConversation[it.conversation_._id_] ?: 0L
            }

        return buildJsonArray {
            memberships.forEach { member ->
                val conversation = member.conversation_
                val members = allMembers.filter {
                    it.conversation_._id_ == conversation._id_ &&
                        it.status_ == MembershipStatus.ACTIVE
                }
                val title = if (conversation.type_ == ConversationType.DIRECT) {
                    members.firstOrNull { it.user_._id_ != user._id_ }?.user_?.name_
                        ?: conversation.title_
                } else {
                    conversation.title_
                }

                add(
                    buildJsonObject {
                        put("id", JsonPrimitive(conversation._id_.toDouble()))
                        put("title", JsonPrimitive(title))
                        put("unread", JsonPrimitive(member.unreadCount_))
                        put("pinned", JsonPrimitive(member.isPinned_))
                        put("muted", JsonPrimitive(member.isMuted_))
                        put("archived", JsonPrimitive(member.isArchived_))
                        put("group", JsonPrimitive(conversation.type_ == ConversationType.GROUP))
                        put("admin", JsonPrimitive(member.role_ == MemberRole.ADMIN))
                    },
                )
            }
        }.toString()
    }

    context(TmsScope)
    private fun encodeMessages(conversationId: Long, user: User): String {
        val messages = Message.tms.all()
            .filter { it.conversation_._id_ == conversationId }
            .sortedBy { it.time_.toInstant(TimeZone.UTC).toEpochMilliseconds() }
        val attachments = MessageAttachment.tms.all()
        val reactionsByMessage = MessageReaction.tms.all().groupBy { it.message_._id_ }

        return buildJsonArray {
            messages.forEach { message ->
                val attachment = attachments.firstOrNull {
                    it.message_._id_ == message._id_
                }
                val replyTo = runCatching { message.replyTo_ }.getOrNull()
                val reactions = reactionsByMessage[message._id_].orEmpty()
                val myReactions = reactions.filter { it.user_._id_ == user._id_ }

                add(
                    buildJsonObject {
                        put("id", JsonPrimitive(message._id_.toDouble()))
                        put("conversationId", JsonPrimitive(conversationId.toDouble()))
                        put("authorId", JsonPrimitive(message.author_._id_.toDouble()))
                        put("text", JsonPrimitive(message.text_))
                        put(
                            "time",
                            JsonPrimitive(
                                message.time_.toInstant(TimeZone.UTC).toEpochMilliseconds().toDouble(),
                            ),
                        )
                        if (replyTo != null) {
                            put("replyToId", JsonPrimitive(replyTo._id_.toDouble()))
                        }
                        put("edited", JsonPrimitive(message.edited_))
                        put("deleted", JsonPrimitive(message.deleted_))
                        if (attachment != null) {
                            put(
                                "attachment",
                                buildJsonObject {
                                    val path = runCatching { attachment.media_.file_.path() }.getOrDefault("")
                                    put("name", JsonPrimitive(attachment.fileName_))
                                    put("url", JsonPrimitive(path))
                                    put("type", JsonPrimitive(attachment.fileType_))
                                    put("size", JsonPrimitive(attachment.fileSize_))
                                },
                            )
                        }
                        put(
                            "reactions",
                            buildJsonObject {
                                reactions.groupBy { it.emoji_ }.forEach { (emoji, rows) ->
                                    put(emoji, JsonPrimitive(rows.size))
                                }
                            },
                        )
                        put(
                            "myReactions",
                            buildJsonArray { myReactions.forEach { add(JsonPrimitive(it.emoji_)) } },
                        )
                    },
                )
            }
        }.toString()
    }

    private fun deliver(callback: (String) -> Unit, payload: String) {
        TGate.main { callback(payload) }
    }

    private fun errorPayload(code: String): String =
        buildJsonObject { put("error", JsonPrimitive(code)) }.toString()

    private fun failurePayload(failure: Throwable, fallbackCode: String): String =
        errorPayload((failure as? OperationFailure)?.code ?: fallbackCode)

    fun listConversations(callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val user = currentUser()
                if (user == null) "[]" else encodeConversations(user)
            } catch (failure: Throwable) {
                failurePayload(failure, "CONVERSATIONS_LOAD_FAILED")
            }
            deliver(callback, payload)
        }
    }

    fun listMessages(conversationId: Double, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(conversationId) ?: throw OperationFailure("INVALID_CONVERSATION_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                if (activeMember(id, user._id_) == null) {
                    throw OperationFailure("FORBIDDEN")
                }
                encodeMessages(id, user)
            } catch (failure: Throwable) {
                failurePayload(failure, "MESSAGES_LOAD_FAILED")
            }
            deliver(callback, payload)
        }
    }

    fun createConversation(
        title: String,
        participantId: Double,
        callback: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val cleanTitle = title.trim()
                if (cleanTitle.isEmpty()) throw OperationFailure("INVALID_TITLE")

                if (participantId != 0.0 && localId(participantId) == null) {
                    throw OperationFailure("INVALID_USER_ID")
                }
                val participantLocalId = localId(participantId)
                val participant = if (participantLocalId == null) {
                    null
                } else {
                    User.tms.get(participantLocalId)
                }
                if (participantLocalId != null && participant == null) {
                    throw OperationFailure("USER_NOT_FOUND")
                }
                if (participant?._id_ == user._id_) {
                    throw OperationFailure("CANNOT_MESSAGE_SELF")
                }

                val directKey = participant?.let {
                    listOf(user._id_, it._id_).sorted().joinToString(":")
                }
                val existing = if (directKey == null) {
                    null
                } else {
                    Conversation.tms.all().firstOrNull { conversation ->
                        runCatching { conversation.directKey_ }.getOrNull() == directKey
                    }
                }
                val conversation = if (existing != null) {
                    existing
                } else {
                    val created = Conversation()
                    created.title_ = participant?.name_ ?: cleanTitle
                    created.type_ = if (participant == null) {
                        ConversationType.GROUP
                    } else {
                        ConversationType.DIRECT
                    }
                    created.createdAt_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                    created.createdBy_ = user
                    if (directKey != null) created.directKey_ = directKey
                    Conversation.tms.save(created)
                    created
                }

                // La personne qui crée un groupe l'administre ; un tête-à-tête n'a pas d'administrateur.
                ensureMember(
                    conversation,
                    user,
                    if (participant == null) MemberRole.ADMIN else MemberRole.MEMBER,
                )
                if (participant != null) ensureMember(conversation, participant)
                conversation._id_.toDouble().toString()
            } catch (failure: Throwable) {
                failurePayload(failure, "CONVERSATION_CREATE_FAILED")
            }
            deliver(callback, payload)
        }
    }

    fun sendMessage(
        conversationId: Double,
        text: String,
        replyToId: Double,
        attachmentName: String,
        attachmentUrl: String,
        attachmentType: String,
        attachmentSize: Double,
        callback: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                val id = localId(conversationId) ?: throw OperationFailure("INVALID_CONVERSATION_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                if (activeMember(id, user._id_) == null) throw OperationFailure("FORBIDDEN")

                val cleanText = text.trim()
                val cleanAttachment = attachmentName.trim()
                if (cleanText.isEmpty() && cleanAttachment.isEmpty()) {
                    throw OperationFailure("EMPTY_MESSAGE")
                }
                if (cleanAttachment.isNotEmpty() && !MediaCore.isValid(attachmentUrl)) {
                    throw OperationFailure("INVALID_ATTACHMENT")
                }

                if (replyToId != 0.0 && localId(replyToId) == null) {
                    throw OperationFailure("INVALID_REPLY")
                }
                val replyId = localId(replyToId)
                val reply = if (replyId == null) null else Message.tms.get(replyId)
                if (replyId != null && (reply == null || reply.conversation_._id_ != id)) {
                    throw OperationFailure("INVALID_REPLY")
                }

                val conversation = Conversation.tms.get(id)
                    ?: throw OperationFailure("CONVERSATION_NOT_FOUND")
                val now = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                val message = Message()
                message.conversation_ = conversation
                message.author_ = user
                message.text_ = cleanText
                message.time_ = now
                if (reply != null) message.replyTo_ = reply
                message.edited_ = false
                message.deleted_ = false
                Message.tms.save(message)

                if (cleanAttachment.isNotEmpty()) {
                    // Le Media est enregistré avant la pièce jointe qui le montre.
                    val media = MediaCore.findOrCreate(attachmentUrl, MediaCore.typeOf(attachmentType))
                    val attachment = MessageAttachment()
                    attachment.message_ = message
                    attachment.fileName_ = cleanAttachment
                    attachment.media_ = media
                    attachment.fileType_ = attachmentType
                    attachment.fileSize_ = attachmentSize
                        .takeIf { it.isFinite() && it >= 0.0 && it <= Int.MAX_VALUE.toDouble() }
                        ?.toLong() ?: 0L
                    attachment.uploadedAt_ = now
                    MessageAttachment.tms.save(attachment)
                }

                for (member in ConversationMember.tms.all()) {
                    if (
                        member.conversation_._id_ == id &&
                        member.user_._id_ != user._id_ &&
                        member.status_ == MembershipStatus.ACTIVE
                    ) {
                        member.unreadCount_ += 1
                        ConversationMember.tms.save(member)
                    }
                }

                encodeMessages(id, user)
            } catch (failure: Throwable) {
                failurePayload(failure, "MESSAGE_SEND_FAILED")
            }
            deliver(callback, payload)
        }
    }

    fun editMessage(messageId: Double, text: String, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(messageId) ?: throw OperationFailure("INVALID_MESSAGE_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val message = Message.tms.get(id) ?: throw OperationFailure("MESSAGE_NOT_FOUND")
                if (activeMember(message.conversation_._id_, user._id_) == null) {
                    throw OperationFailure("FORBIDDEN")
                }
                val cleanText = text.trim()
                if (!message.deleted_ && message.author_._id_ == user._id_ && cleanText.isNotEmpty()) {
                    message.text_ = cleanText
                    message.edited_ = true
                    Message.tms.save(message)
                }
                encodeMessages(message.conversation_._id_, user)
            } catch (failure: Throwable) {
                failurePayload(failure, "MESSAGE_EDIT_FAILED")
            }
            deliver(callback, payload)
        }
    }

    fun deleteMessage(messageId: Double, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(messageId) ?: throw OperationFailure("INVALID_MESSAGE_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val message = Message.tms.get(id) ?: throw OperationFailure("MESSAGE_NOT_FOUND")
                if (activeMember(message.conversation_._id_, user._id_) == null) {
                    throw OperationFailure("FORBIDDEN")
                }
                if (!message.deleted_ && message.author_._id_ == user._id_) {
                    val attachments = MessageAttachment.tms.all().filter {
                        it.message_._id_ == message._id_
                    }
                    if (attachments.isNotEmpty()) {
                        val medias = attachments.mapNotNull { runCatching { it.media_ }.getOrNull() }
                        MessageAttachment.tms.delete(true, attachments)
                        medias.forEach { MediaCore.deleteIfUnused(it) }
                    }
                    val reactions = MessageReaction.tms.all().filter {
                        it.message_._id_ == message._id_
                    }
                    if (reactions.isNotEmpty()) MessageReaction.tms.delete(true, reactions)
                    message.text_ = ""
                    message.deleted_ = true
                    Message.tms.save(message)
                }
                encodeMessages(message.conversation_._id_, user)
            } catch (failure: Throwable) {
                failurePayload(failure, "MESSAGE_DELETE_FAILED")
            }
            deliver(callback, payload)
        }
    }

    /**
     * Le même émoji cliqué de nouveau supprime sa ligne ; un autre émoji ajoute une ligne et garde les précédentes.
     * Le message lui-même n'est jamais réécrit.
     */
    fun react(messageId: Double, emoji: String, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(messageId) ?: throw OperationFailure("INVALID_MESSAGE_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val message = Message.tms.get(id) ?: throw OperationFailure("MESSAGE_NOT_FOUND")
                if (activeMember(message.conversation_._id_, user._id_) == null) {
                    throw OperationFailure("FORBIDDEN")
                }

                val cleanEmoji = emoji.trim()
                if (!message.deleted_ && cleanEmoji.isNotEmpty()) {
                    val key = MessageReaction.keyOf(message._id_, user._id_, cleanEmoji)
                    val existing = MessageReaction.tms.all().firstOrNull { it.reactionKey_ == key }
                    if (existing != null) {
                        MessageReaction.tms.delete(true, listOf(existing))
                    } else {
                        val reaction = MessageReaction()
                        reaction.message_ = message
                        reaction.user_ = user
                        reaction.reactionKey_ = key
                        reaction.emoji_ = cleanEmoji
                        reaction.time_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                        MessageReaction.tms.save(reaction)
                    }
                }
                encodeMessages(message.conversation_._id_, user)
            } catch (failure: Throwable) {
                failurePayload(failure, "MESSAGE_REACTION_FAILED")
            }
            deliver(callback, payload)
        }
    }

    fun listMembers(conversationId: Double, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(conversationId) ?: throw OperationFailure("INVALID_CONVERSATION_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                requireGroup(id, user)
                encodeMembers(id)
            } catch (failure: Throwable) {
                failurePayload(failure, "MEMBERS_LOAD_FAILED")
            }
            deliver(callback, payload)
        }
    }

    /** Un administrateur ajoute quelqu'un. S'il était parti ou retiré, un nouveau passage commence. */
    fun addMember(conversationId: Double, userId: Double, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(conversationId) ?: throw OperationFailure("INVALID_CONVERSATION_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val (conversation, me) = requireGroup(id, user)
                if (me.role_ != MemberRole.ADMIN) throw OperationFailure("FORBIDDEN")
                val newUserId = localId(userId) ?: throw OperationFailure("INVALID_USER_ID")
                val newUser = User.tms.get(newUserId) ?: throw OperationFailure("USER_NOT_FOUND")
                ensureMember(conversation, newUser)
                encodeMembers(id)
            } catch (failure: Throwable) {
                failurePayload(failure, "MEMBER_ADD_FAILED")
            }
            deliver(callback, payload)
        }
    }

    /** ACTIVE vers REMOVED : un administrateur retire quelqu'un d'autre que lui-même. */
    fun removeMember(conversationId: Double, userId: Double, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(conversationId) ?: throw OperationFailure("INVALID_CONVERSATION_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val (_, me) = requireGroup(id, user)
                if (me.role_ != MemberRole.ADMIN) throw OperationFailure("FORBIDDEN")
                val targetId = localId(userId) ?: throw OperationFailure("INVALID_USER_ID")
                if (targetId == user._id_) throw OperationFailure("USE_LEAVE_INSTEAD")
                val target = activeMember(id, targetId) ?: throw OperationFailure("NOT_A_MEMBER")
                closeMembership(target, MembershipStatus.REMOVED)
                encodeMembers(id)
            } catch (failure: Throwable) {
                failurePayload(failure, "MEMBER_REMOVE_FAILED")
            }
            deliver(callback, payload)
        }
    }

    /** ACTIVE vers LEFT. Si le dernier administrateur part, le membre le plus ancien prend le relais. */
    fun leaveConversation(conversationId: Double, callback: (String) -> Unit) {
        TGate.data {
            val payload = try {
                val id = localId(conversationId) ?: throw OperationFailure("INVALID_CONVERSATION_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val (_, me) = requireGroup(id, user)
                closeMembership(me, MembershipStatus.LEFT)

                val remaining = activeMembers(id)
                if (remaining.isNotEmpty() && remaining.none { it.role_ == MemberRole.ADMIN }) {
                    val next = remaining.minBy { it._id_ }
                    next.role_ = MemberRole.ADMIN
                    ConversationMember.tms.save(next)
                }
                encodeConversations(user)
            } catch (failure: Throwable) {
                failurePayload(failure, "CONVERSATION_LEAVE_FAILED")
            }
            deliver(callback, payload)
        }
    }

    fun markRead(conversationId: Double, callback: (String) -> Unit) {
        updateMember(conversationId, callback) { member ->
            member.unreadCount_ = 0
        }
    }

    fun updatePreference(
        conversationId: Double,
        preference: String,
        value: Boolean,
        callback: (String) -> Unit,
    ) {
        updateMember(conversationId, callback) { member ->
            when (preference) {
                "pinned" -> member.isPinned_ = value
                "muted" -> member.isMuted_ = value
                "archived" -> member.isArchived_ = value
                else -> throw OperationFailure("INVALID_PREFERENCE")
            }
        }
    }

    private fun updateMember(
        conversationId: Double,
        callback: (String) -> Unit,
        update: (ConversationMember) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                val id = localId(conversationId) ?: throw OperationFailure("INVALID_CONVERSATION_ID")
                val user = currentUser() ?: throw OperationFailure("UNAUTHENTICATED")
                val member = activeMember(id, user._id_) ?: throw OperationFailure("FORBIDDEN")
                update(member)
                ConversationMember.tms.save(member)
                encodeConversations(user)
            } catch (failure: Throwable) {
                failurePayload(failure, "CONVERSATION_UPDATE_FAILED")
            }
            deliver(callback, payload)
        }
    }
}
