package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.Conversation
import ai.tambo.foundation.ngoma.models.ConversationMember
import ai.tambo.foundation.ngoma.models.ConversationType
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
    private fun ensureMember(conversation: Conversation, user: User): ConversationMember {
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
        member.status_ = MembershipStatus.ACTIVE
        ConversationMember.tms.save(member)
        return member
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
                val myKey = MessageReaction.keyOf(message._id_, user._id_)
                val myReaction = reactions.firstOrNull { it.reactionKey_ == myKey }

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
                                    put("name", JsonPrimitive(attachment.fileName_))
                                    put("url", JsonPrimitive(attachment.fileUrl_))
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
                        if (myReaction != null) {
                            put("myReaction", JsonPrimitive(myReaction.emoji_))
                        }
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

                ensureMember(conversation, user)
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
                if (cleanAttachment.isNotEmpty() && !MediaRef.isValid(attachmentUrl)) {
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
                    val attachment = MessageAttachment()
                    attachment.message_ = message
                    attachment.fileName_ = cleanAttachment
                    attachment.fileUrl_ = attachmentUrl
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
                if (!message.deleted_ && message.author_._id_ == user._id_) {
                    val attachments = MessageAttachment.tms.all().filter {
                        it.message_._id_ == message._id_
                    }
                    if (attachments.isNotEmpty()) MessageAttachment.tms.delete(true, attachments)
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
     * Une personne a au plus une réaction par message : le même émoji la retire, un autre la remplace.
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
                    val key = MessageReaction.keyOf(message._id_, user._id_)
                    val existing = MessageReaction.tms.all().firstOrNull { it.reactionKey_ == key }
                    if (existing != null && existing.emoji_ == cleanEmoji) {
                        MessageReaction.tms.delete(true, listOf(existing))
                    } else {
                        val reaction = existing ?: MessageReaction().also {
                            it.message_ = message
                            it.user_ = user
                            it.reactionKey_ = key
                        }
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
