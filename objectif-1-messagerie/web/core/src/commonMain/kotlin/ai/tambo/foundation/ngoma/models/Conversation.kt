
package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

enum class ConversationType {
    DIRECT,
    GROUP
}

class Conversation : TModel<Conversation>() {

    var title = TextField().default("")
    var type = EnumField(ConversationType.values())
        .default(ConversationType.DIRECT)
    var createdAt = TimeField()
    var createdBy = ModelField(User::class)
    var directKey = TextField().nullable().unique()

    @TMignore var title_ by title
    @TMignore var type_ by type
    @TMignore var createdAt_ by createdAt
    @TMignore var createdBy_ by createdBy
    @TMignore var directKey_ by directKey

    companion object {
        val tms by lazy { Tms(Conversation::class) }
    }
}
