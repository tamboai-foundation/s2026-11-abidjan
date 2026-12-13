package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class Session : TModel<Session>() {

    var userLocalId = TextField().default("")

    @TMignore var userLocalId_ by userLocalId

    companion object {
        val tms by lazy { Tms(Session::class) }
    }
}
