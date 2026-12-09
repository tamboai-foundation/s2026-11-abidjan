@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.account.AccountCore
import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.tmodelerInit
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * Point d'entrée Kotlin/Wasm : seulement l'initialisation de TModeler et un exemple de modèle (Note).
 * Les ids transitent en nombres JS ; le contenu est renvoyé en JSON (String).
 */
object NGomaCore {
    // Incrémenter pour repartir d'une base vide dans tous les navigateurs.
    const val DB_VERSION = 2

    private var ready = false

    fun init(dbName: String): Boolean {
        if (ready) return true
        registerAllTModels()
        if (!tmodelerInit("$dbName-$DB_VERSION")) return false
        ready = true
        return true
    }

    fun createNote(title: String, content: String): Double {
        TGate.data {
            val note = Note()
            note.title_ = title
            note.content_ = content
            Note.tms.save(note)
        }
        return 1.0
    }

    fun noteCount(cb: (Double) -> Unit) {
        TGate.data {
            val count = Note.tms.all().size.toDouble()
            TGate.main {
                cb(count)
            }
        }
    }
}

@JsExport
@JsName("ngomaInit")
fun ngomaInit(dbName: String): Boolean = try {
    NGomaCore.init(dbName)
} catch (_: Throwable) {
    false
}

@JsExport
@JsName("ngomaCreateNote")
fun ngomaCreateNote(title: String, content: String): Double = NGomaCore.createNote(title, content)

@JsExport
@JsName("ngomaNoteCount")
fun ngomaNoteCount(cb: (Double) -> Unit) = NGomaCore.noteCount(cb)

// =============================================================
// ACCOUNT EXPORTS
// =============================================================

@JsExport
@JsName("ngomaRestoreSession")
fun ngomaRestoreSession(callback: (String) -> Unit) = AccountCore.restoreSession(callback)

@JsExport
@JsName("ngomaRegister")
fun ngomaRegister(name: String, identifier: String, password: String, callback: (String) -> Unit) =
    AccountCore.register(name, identifier, callback)

@JsExport
@JsName("ngomaLogin")
fun ngomaLogin(identifier: String, password: String, callback: (String) -> Unit) =
    AccountCore.login(identifier, callback)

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
    authorId: Double,
    authorName: String,
    caption: String,
    mediaUrl: String,
    mediaType: String,
    cb: (String) -> Unit,
) = PostController.publishPost(authorId, authorName, caption, mediaUrl, mediaType, cb)

@JsExport
@JsName("ngomaEditPost")
fun ngomaEditPost(postId: Double, authorId: Double, caption: String, cb: (String) -> Unit) =
    PostController.editPost(postId, authorId, caption, cb)

@JsExport
@JsName("ngomaRemovePost")
fun ngomaRemovePost(postId: Double, authorId: Double, cb: (String) -> Unit) =
    PostController.removePost(postId, authorId, cb)

@JsExport
@JsName("ngomaTogglePostLike")
fun ngomaTogglePostLike(postId: Double, userId: Double, userName: String, cb: (String) -> Unit) =
    PostController.toggleLike(postId, userId, userName, cb)

// =============================================================
// COMMENT EXPORTS
// =============================================================

@JsExport
@JsName("ngomaCommentList")
fun ngomaCommentList(postId: Double, cb: (String) -> Unit) =
    CommentCore.list(postId, cb)

@JsExport
@JsName("ngomaCommentAdd")
fun ngomaCommentAdd(postId: Double, authorId: Double, text: String, parentId: Double, cb: (String) -> Unit) =
    CommentCore.add(postId, authorId, text, parentId, cb)

@JsExport
@JsName("ngomaCommentEdit")
fun ngomaCommentEdit(commentId: Double, userId: Double, text: String, cb: (String) -> Unit) =
    CommentCore.edit(commentId, userId, text, cb)

@JsExport
@JsName("ngomaCommentDelete")
fun ngomaCommentDelete(commentId: Double, userId: Double, cb: (String) -> Unit) =
    CommentCore.delete(commentId, userId, cb)

@JsExport
@JsName("ngomaCommentToggleLike")
fun ngomaCommentToggleLike(commentId: Double, userId: Double, cb: (String) -> Unit) =
    CommentCore.toggleLike(commentId, userId, cb)

@JsExport
@JsName("ngomaCommentDeleteByPost")
fun ngomaCommentDeleteByPost(postId: Double, cb: (String) -> Unit) =
    CommentCore.deleteByPost(postId, cb)
