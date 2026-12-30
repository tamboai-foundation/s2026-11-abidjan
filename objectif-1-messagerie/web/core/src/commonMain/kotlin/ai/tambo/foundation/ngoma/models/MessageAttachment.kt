package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class MessageAttachment : TModel<MessageAttachment>() {

    var message = ModelField(Message::class)
    var fileName = TextField().default("")
    // Référence du fichier (« media:… »), jamais son contenu : voir MediaRef.
    var fileUrl = TextField().default("")
    var fileType = TextField().default("")
    var fileSize = IntField().default(0)
    var uploadedAt = TimeField()

    @TMignore var message_ by message
    @TMignore var fileName_ by fileName
    @TMignore var fileUrl_ by fileUrl
    @TMignore var fileType_ by fileType
    @TMignore var fileSize_ by fileSize
    @TMignore var uploadedAt_ by uploadedAt

    companion object {
        val tms by lazy { Tms(MessageAttachment::class) }
    }
}