package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

/** Une ligne = un émoji posé par une personne sur un message. Le total affiché se calcule en comptant les lignes. */
class MessageReaction : TModel<MessageReaction>() {

    var message = ModelField(Message::class)
    var user = ModelField(User::class)
    var emoji = TextField().default("")
    var time = TimeField()

    // « message:personne:émoji ». unique() : la base refuse deux fois le même émoji de la même personne
    // sur le même message. Une personne peut en revanche garder plusieurs émojis différents
    // (même idée que directKey dans Conversation).
    var reactionKey = TextField().default("").unique()

    @TMignore var message_ by message
    @TMignore var user_ by user
    @TMignore var emoji_ by emoji
    @TMignore var time_ by time
    @TMignore var reactionKey_ by reactionKey

    companion object {
        val tms by lazy { Tms(MessageReaction::class) }

        fun keyOf(messageId: Long, userId: Long, emoji: String): String = "$messageId:$userId:$emoji"
    }
}
