@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.ms.ext.*
import ai.tambo.tmodeler.field.operation.*
import ai.tambo.tmodeler.scheduler.TGate
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * Modification et suppression des utilisateurs (groupe 1 : Users / Accounts).
 */
@JsExport
@JsName("ngomaUpdateUserName")
fun ngomaUpdateUserName(id: Double, name: String): Boolean {
    var ok = false
    TGate.data {
        val u = User.tms.getById(id.toLong())
        if (u != null) {
            u.name_ = name
            u.update()
            ok = true
        }
    }
    return ok
}

@JsExport
@JsName("ngomaDeleteUser")
fun ngomaDeleteUser(id: Double): Boolean {
    var ok = false
    TGate.data {
        val u = User.tms.getById(id.toLong())
        if (u != null) {
            User.tms.delete(u)
            ok = true
        }
    }
    return ok
}