@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.account.AccountCore
import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.tmodeler.tmodelerInit
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * Point d'entrée Kotlin/Wasm pour les contrôleurs TModeler de l'application.
 * Les ids transitent en nombres JS ; les données sont renvoyées en JSON (String).
 */
object NGomaCore {
    // Incrémenter pour repartir d'une base vide dans tous les navigateurs.
    const val DB_VERSION = 6

    private var ready = false

    fun init(dbName: String): Boolean {
        if (ready) return true
        registerAllTModels()
        if (!tmodelerInit("$dbName-$DB_VERSION")) return false
        ready = true
        return true
    }

}

/** Version de la base : l'interface s'en sert pour effacer les bases des versions précédentes. */
@JsExport
@JsName("ngomaDbVersion")
fun ngomaDbVersion(): Int = NGomaCore.DB_VERSION

@JsExport
@JsName("ngomaInit")
fun ngomaInit(dbName: String): Boolean = try {
    NGomaCore.init(dbName)
} catch (_: Throwable) {
    false
}

// =============================================================
// ACCOUNT EXPORTS
// =============================================================

@JsExport
@JsName("ngomaRestoreSession")
fun ngomaRestoreSession(callback: (String) -> Unit) = AccountCore.restoreSession(callback)

// passwordHash : l'empreinte calculée par accountBridge.ts, jamais le mot de passe saisi.
@JsExport
@JsName("ngomaRegister")
fun ngomaRegister(
    name: String,
    identifier: String,
    passwordSalt: String,
    passwordHash: String,
    callback: (String) -> Unit,
) = AccountCore.register(name, identifier, passwordSalt, passwordHash, callback)

@JsExport
@JsName("ngomaPasswordSalt")
fun ngomaPasswordSalt(identifier: String, callback: (String) -> Unit) =
    AccountCore.passwordSalt(identifier, callback)

@JsExport
@JsName("ngomaLogin")
fun ngomaLogin(identifier: String, passwordHash: String, callback: (String) -> Unit) =
    AccountCore.login(identifier, passwordHash, callback)

@JsExport
@JsName("ngomaGetUsers")
fun ngomaGetUsers(query: String, callback: (String) -> Unit) = AccountCore.getUsers(query, callback)

@JsExport
@JsName("ngomaGetUser")
fun ngomaGetUser(id: Double, callback: (String) -> Unit) = AccountCore.getUser(id, callback)

@JsExport
@JsName("ngomaUpdateUser")
fun ngomaUpdateUser(id: Double, name: String, bio: String, callback: (String) -> Unit) =
    AccountCore.updateUser(id, name, bio, callback)

@JsExport
@JsName("ngomaDeleteUser")
fun ngomaDeleteUser(id: Double, callback: (String) -> Unit) = AccountCore.deleteUser(id, callback)

@JsExport
@JsName("ngomaLogout")
fun ngomaLogout(callback: (String) -> Unit) = AccountCore.logout(callback)

@JsExport
@JsName("ngomaListPosts")
fun ngomaListPosts(cb: (String) -> Unit) = PostController.listPosts(cb)

@JsExport
@JsName("ngomaPublishPost")
fun ngomaPublishPost(
    caption: String,
    mediaUrl: String,
    mediaType: String,
    cb: (String) -> Unit,
) = PostController.publishPost(caption, mediaUrl, mediaType, cb)

@JsExport
@JsName("ngomaEditPost")
fun ngomaEditPost(postId: Double, caption: String, cb: (String) -> Unit) =
    PostController.editPost(postId, caption, cb)

@JsExport
@JsName("ngomaRemovePost")
fun ngomaRemovePost(postId: Double, cb: (String) -> Unit) =
    PostController.removePost(postId, cb)

@JsExport
@JsName("ngomaTogglePostLike")
fun ngomaTogglePostLike(postId: Double, cb: (String) -> Unit) =
    PostController.toggleLike(postId, cb)

// =============================================================
// MEDIA EXPORTS
// =============================================================

@JsExport
@JsName("ngomaMediaIsUsed")
fun ngomaMediaIsUsed(path: String, cb: (String) -> Unit) = MediaCore.isUsed(path, cb)

// =============================================================
// COMMENT EXPORTS
// =============================================================

@JsExport
@JsName("ngomaCommentList")
fun ngomaCommentList(postId: Double, cb: (String) -> Unit) =
    CommentCore.list(postId, cb)

@JsExport
@JsName("ngomaCommentAdd")
fun ngomaCommentAdd(postId: Double, text: String, parentId: Double, cb: (String) -> Unit) =
    CommentCore.add(postId, text, parentId, cb)

@JsExport
@JsName("ngomaCommentEdit")
fun ngomaCommentEdit(commentId: Double, text: String, cb: (String) -> Unit) =
    CommentCore.edit(commentId, text, cb)

@JsExport
@JsName("ngomaCommentDelete")
fun ngomaCommentDelete(commentId: Double, cb: (String) -> Unit) =
    CommentCore.delete(commentId, cb)

@JsExport
@JsName("ngomaCommentToggleLike")
fun ngomaCommentToggleLike(commentId: Double, cb: (String) -> Unit) =
    CommentCore.toggleLike(commentId, cb)

@JsExport
@JsName("ngomaMessagingListConversations")
fun ngomaMessagingListConversations(callback: (String) -> Unit) =
    MessagingCore.listConversations(callback)

@JsExport
@JsName("ngomaMessagingListMessages")
fun ngomaMessagingListMessages(conversationId: Double, callback: (String) -> Unit) =
    MessagingCore.listMessages(conversationId, callback)

@JsExport
@JsName("ngomaMessagingCreateConversation")
fun ngomaMessagingCreateConversation(
    title: String,
    participantId: Double,
    callback: (String) -> Unit,
) = MessagingCore.createConversation(title, participantId, callback)

@JsExport
@JsName("ngomaMessagingSendMessage")
fun ngomaMessagingSendMessage(
    conversationId: Double,
    text: String,
    replyToId: Double,
    attachmentName: String,
    attachmentUrl: String,
    attachmentType: String,
    attachmentSize: Double,
    callback: (String) -> Unit,
) = MessagingCore.sendMessage(
    conversationId,
    text,
    replyToId,
    attachmentName,
    attachmentUrl,
    attachmentType,
    attachmentSize,
    callback,
)

@JsExport
@JsName("ngomaMessagingEditMessage")
fun ngomaMessagingEditMessage(messageId: Double, text: String, callback: (String) -> Unit) =
    MessagingCore.editMessage(messageId, text, callback)

@JsExport
@JsName("ngomaMessagingDeleteMessage")
fun ngomaMessagingDeleteMessage(messageId: Double, callback: (String) -> Unit) =
    MessagingCore.deleteMessage(messageId, callback)

@JsExport
@JsName("ngomaMessagingReact")
fun ngomaMessagingReact(messageId: Double, emoji: String, callback: (String) -> Unit) =
    MessagingCore.react(messageId, emoji, callback)

@JsExport
@JsName("ngomaMessagingMarkRead")
fun ngomaMessagingMarkRead(conversationId: Double, callback: (String) -> Unit) =
    MessagingCore.markRead(conversationId, callback)

@JsExport
@JsName("ngomaMessagingUpdatePreference")
fun ngomaMessagingUpdatePreference(
    conversationId: Double,
    preference: String,
    value: Boolean,
    callback: (String) -> Unit,
) = MessagingCore.updatePreference(conversationId, preference, value, callback)

@JsExport
@JsName("ngomaMessagingListMembers")
fun ngomaMessagingListMembers(conversationId: Double, callback: (String) -> Unit) =
    MessagingCore.listMembers(conversationId, callback)

@JsExport
@JsName("ngomaMessagingAddMember")
fun ngomaMessagingAddMember(conversationId: Double, userId: Double, callback: (String) -> Unit) =
    MessagingCore.addMember(conversationId, userId, callback)

@JsExport
@JsName("ngomaMessagingRemoveMember")
fun ngomaMessagingRemoveMember(conversationId: Double, userId: Double, callback: (String) -> Unit) =
    MessagingCore.removeMember(conversationId, userId, callback)

@JsExport
@JsName("ngomaMessagingLeaveConversation")
fun ngomaMessagingLeaveConversation(conversationId: Double, callback: (String) -> Unit) =
    MessagingCore.leaveConversation(conversationId, callback)
