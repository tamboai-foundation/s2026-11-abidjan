package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class User : TModel<User>() {

    var name = TextField().default("")
    var identifier = TextField().default("")
    var bio = TextField().nullable()
    var joinedAt = TimeField().nullable()

    @TMignore var name_ by name
    @TMignore var identifier_ by identifier
    @TMignore var bio_ by bio
    @TMignore var joinedAt_ by joinedAt

    companion object {
        val tms by lazy { Tms(User::class) }
    }
}
