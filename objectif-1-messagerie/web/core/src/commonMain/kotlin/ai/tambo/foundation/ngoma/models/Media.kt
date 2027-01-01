package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.media.FileField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

enum class MediaType {
    IMAGE,
    VIDEO,
    AUDIO,
    DOCUMENT,
    FILE
}

/**
 * Un fichier de l'application : photo, vidéo, son ou document.
 * Une publication et une pièce jointe peuvent montrer le même Media.
 */
class Media : TModel<Media>() {

    // Le chemin du fichier (« media:… »), jamais ses octets : voir MediaCore.
    var file = FileField()
    var type = EnumField(MediaType.values()).default(MediaType.FILE)

    @TMignore var file_ by file
    @TMignore var type_ by type

    companion object {
        val tms by lazy { Tms(Media::class) }
    }
}
