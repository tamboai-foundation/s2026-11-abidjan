package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.TextField
import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

class Post : TModel<Post>() {

    var author = ModelField(User::class)
    var caption = TextField().default("")
    // Vide pour une publication sans photo ni vidéo.
    var media = ModelField(Media::class).nullable()
    var time = TimeField()
    var edited = BoolField().default(false)

    @TMignore var author_ by author
    @TMignore var caption_ by caption
    @TMignore var media_ by media
    @TMignore var time_ by time
    @TMignore var edited_ by edited

    companion object {
        val tms by lazy { Tms(Post::class) }
    }
}