@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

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
    const val DB_VERSION = 1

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
