
package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.JsonField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class Message : TModel<Message>() {

    var conversation = ModelField(Conversation::class)
    var author = ModelField(User::class)
    var text = TextField().default("")
    var time = TimeField()
    var replyTo = ModelField(Message::class).nullable()
    var reactions = JsonField()
    var edited = BoolField().default(false)
    var deleted = BoolField().default(false)

    @TMignore var conversation_ by conversation
    @TMignore var author_ by author
    @TMignore var text_ by text
    @TMignore var time_ by time
    @TMignore var replyTo_ by replyTo
    @TMignore var reactions_ by reactions
    @TMignore var edited_ by edited
    @TMignore var deleted_ by deleted

    companion object {
        val tms by lazy { Tms(Message::class) }
    }
}
