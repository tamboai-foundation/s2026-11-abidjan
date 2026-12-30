package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

enum class PostMediaType {
    IMAGE,
    VIDEO
}

class Post : TModel<Post>() {

    var author = ModelField(User::class)
    var caption = TextField().default("")
    // Référence du fichier (« media:… »), jamais son contenu : voir MediaRef.
    var mediaUrl = TextField().nullable()
    var mediaType = EnumField(PostMediaType.values()).nullable()
    var time = TimeField()
    var edited = BoolField().default(false)

    @TMignore var author_ by author
    @TMignore var caption_ by caption
    @TMignore var mediaUrl_ by mediaUrl
    @TMignore var mediaType_ by mediaType
    @TMignore var time_ by time
    @TMignore var edited_ by edited

    companion object {
        val tms by lazy { Tms(Post::class) }
    }
}