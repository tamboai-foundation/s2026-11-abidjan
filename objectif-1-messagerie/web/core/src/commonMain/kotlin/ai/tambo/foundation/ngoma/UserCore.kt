@file:OptIn(ExperimentalJsExport::class)

package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import kotlin.js.ExperimentalJsExport
import kotlin.js.JsExport
import kotlin.js.JsName

/**
 * Création des utilisateurs (groupe 1 : Users / Accounts).
 */
@JsExport
@JsName("ngomaCreateUser")
fun ngomaCreateUser(name: String, bio: String): Double {
    TGate.data {
        val u = User()
        u.name_ = name
        u.bio_ = bio
        User.tms.save(u)
    }
    return 1.0
}