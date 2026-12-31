package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class User : TModel<User>() {

    var name = TextField().default("")

    // Identifiant de connexion (téléphone ou e-mail), toujours écrit sous sa forme normalisée.
    // unique() : la base elle-même refuse deux comptes avec le même identifiant.
    var identifier = TextField().default("").unique()

    // Empreinte du mot de passe, jamais le mot de passe lui-même.
    // Ce champ ne part jamais vers React : userJson() ne le lit pas.
    var passwordHash = TextField().default("")

    // Sel : un texte tiré au hasard à l'inscription, différent pour chaque compte.
    // Il sert à recalculer l'empreinte à la connexion. Le connaître ne donne pas le mot de passe.
    var passwordSalt = TextField().default("")

    var bio = TextField().nullable()
    var joinedAt = TimeField().nullable()

    @TMignore var name_ by name
    @TMignore var identifier_ by identifier
    @TMignore var passwordHash_ by passwordHash
    @TMignore var passwordSalt_ by passwordSalt
    @TMignore var bio_ by bio
    @TMignore var joinedAt_ by joinedAt

    companion object {
        val tms by lazy { Tms(User::class) }
    }
}
