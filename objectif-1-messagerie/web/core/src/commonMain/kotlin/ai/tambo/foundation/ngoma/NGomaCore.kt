@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.generated.registerAllTModels
import ai.tambo.foundation.ngoma.models.Note
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.tmodelerInit
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * Point d'entrée Kotlin/Wasm de NGoma.
 *
 * Initialise TModeler et expose les opérations
 * nécessaires à l'interface React.
 */
object NGomaCore {
    const val DB_VERSION = 1

    private var ready = false

    /**
     * Initialise TModeler et enregistre les modèles.
     */
    fun init(dbName: String): Boolean {
        if (ready) return true

        registerAllTModels()

        if (!tmodelerInit("$dbName-$DB_VERSION")) {
            return false
        }

        ready = true
        return true
    }

    /**
     * Crée une note avec les opérations publiques TModeler.
     */
    fun createNote(title: String, content: String): Double {
        TGate.data {
            val note = Note()
            note.title_ = title
            note.content_ = content
            Note.tms.save(note)
        }
        return 1.0
    }
}

/**
 * Initialise le core depuis JavaScript.
 */
@JsExport
@JsName("ngomaInit")
fun ngomaInit(dbName: String): Boolean = try {
    NGomaCore.init(dbName)
} catch (_: Throwable) {
    false
}

/**
 * Crée une note depuis JavaScript.
 */
@JsExport
@JsName("ngomaCreateNote")
fun ngomaCreateNote(title: String, content: String): Double =
    NGomaCore.createNote(title, content)