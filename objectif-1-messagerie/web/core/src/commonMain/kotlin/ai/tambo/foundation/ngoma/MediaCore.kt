package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.Media
import ai.tambo.foundation.ngoma.models.MediaType
import ai.tambo.foundation.ngoma.models.MessageAttachment
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope

/**
 * Les fichiers des publications et des messages.
 * Media.file garde le chemin du fichier : « media: » suivi d'un identifiant unique.
 * Les octets sont dans IndexedDB (voir src/lib/files.ts) : sur le web, le système de fichiers
 * de TModeler vit en mémoire et se vide au rechargement de la page.
 */
internal object MediaCore {
    private val format = Regex("media:[0-9a-f-]{36}")

    fun isValid(path: String): Boolean = format.matches(path)

    fun typeOf(mimeType: String): MediaType = when {
        mimeType.startsWith("image/") -> MediaType.IMAGE
        mimeType.startsWith("video/") -> MediaType.VIDEO
        mimeType.startsWith("audio/") -> MediaType.AUDIO
        mimeType == "application/pdf" || mimeType.startsWith("text/") -> MediaType.DOCUMENT
        else -> MediaType.FILE
    }

    /** Le Media de ce fichier : celui qui existe déjà, sinon un nouveau. Un fichier n'a qu'une ligne. */
    context(TmsScope)
    fun findOrCreate(path: String, type: MediaType): Media {
        val existing = Media.tms.all().firstOrNull { it.file_.path() == path }
        if (existing != null) return existing

        val media = Media()
        // Le chemin en texte : file_ = TFile(path) exige un fichier déjà présent en mémoire.
        media.file.setValue(path)
        media.type_ = type
        Media.tms.save(media)
        return media
    }

    /** Efface le Media quand plus aucune publication ni aucune pièce jointe ne le montre. */
    context(TmsScope)
    fun deleteIfUnused(media: Media) {
        val used = Post.tms.all().any { runCatching { it.media_ }.getOrNull()?._id_ == media._id_ } ||
            MessageAttachment.tms.all().any { runCatching { it.media_ }.getOrNull()?._id_ == media._id_ }
        if (!used) Media.tms.delete(true, media)
    }

    /** Répond « true » tant que le fichier sert : l'interface ne l'efface d'IndexedDB qu'après « false ». */
    fun isUsed(path: String, cb: (String) -> Unit) {
        TGate.data {
            val used = Media.tms.all().any { it.file_.path() == path }
            TGate.main { cb(used.toString()) }
        }
    }
}
