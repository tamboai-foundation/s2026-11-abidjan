package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.Comment
import ai.tambo.foundation.ngoma.models.CommentLike
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.PostLike
import ai.tambo.foundation.ngoma.models.PostMediaType
import ai.tambo.foundation.ngoma.account.AccountCore
import ai.tambo.tmodeler.ms.ext.all
import ai.tambo.tmodeler.ms.ext.delete
import ai.tambo.tmodeler.ms.ext.get
import ai.tambo.tmodeler.ms.ext.save
import ai.tambo.tmodeler.scheduler.TGate
import ai.tambo.tmodeler.scheduler.TmsScope
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PostDto(
    val id: Double,
    val authorId: Double,
    val caption: String,
    val mediaUrl: String,
    val mediaType: String? = null,
    val time: Double,
    val edited: Boolean = false,
    val likes: List<Double> = emptyList(),
)

/**
 * Logique métier TModeler pour les publications (Post) et les mentions J'aime (PostLike).
 * Toutes les lectures et écritures s'exécutent dans TGate.data ; les résultats JSON
 * sont renvoyés à JavaScript sur le thread principal via TGate.main.
 */
object PostController {
    private val json = Json { encodeDefaults = true }

    fun listPosts(cb: (String) -> Unit) {
        TGate.data {
            val payload = encodePosts()
            TGate.main { cb(payload) }
        }
    }

    fun publishPost(
        caption: String,
        mediaUrl: String,
        mediaType: String,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val trimmedUrl = mediaUrl.trim()
            val cleanCaption = caption.trim()
            val author = AccountCore.currentUser()
            val mediaAccepted = trimmedUrl.isEmpty() || MediaRef.isValid(trimmedUrl)

            if (author != null && mediaAccepted && (cleanCaption.isNotEmpty() || trimmedUrl.isNotEmpty())) {
                val post = Post()
                post.author_ = author
                post.caption_ = cleanCaption
                if (trimmedUrl.isNotEmpty()) {
                    post.mediaUrl_ = trimmedUrl
                }
                when (mediaType.lowercase()) {
                    "image" -> post.mediaType_ = PostMediaType.IMAGE
                    "video" -> post.mediaType_ = PostMediaType.VIDEO
                }
                post.time_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                post.edited_ = false
                Post.tms.save(post)
            }

            val payload = encodePosts()
            TGate.main { cb(payload) }
        }
    }

    fun editPost(
        postId: Double,
        caption: String,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val post = Post.tms.get(postId.toLong())
            val author = AccountCore.currentUser()
            val cleanCaption = caption.trim()
            if (post != null && author != null && post.author_._id_ == author._id_ && cleanCaption.isNotEmpty()) {
                post.caption_ = cleanCaption
                post.edited_ = true
                Post.tms.save(post)
            }
            val payload = encodePosts()
            TGate.main { cb(payload) }
        }
    }

    fun removePost(
        postId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val id = postId.toLong()
            val post = Post.tms.get(id)
            val author = AccountCore.currentUser()
            if (post != null && author != null && post.author_._id_ == author._id_) {
                val postLikes = PostLike.tms.all().filter { it.post_._id_ == id }
                if (postLikes.isNotEmpty()) {
                    PostLike.tms.delete(true, postLikes)
                }

                val comments = Comment.tms.all().filter { it.post_._id_ == id }
                if (comments.isNotEmpty()) {
                    val commentIds = comments.map { it._id_ }.toSet()
                    val commentLikes = CommentLike.tms.all().filter { it.comment_._id_ in commentIds }
                    if (commentLikes.isNotEmpty()) {
                        CommentLike.tms.delete(true, commentLikes)
                    }
                    Comment.tms.delete(true, comments)
                }

                Post.tms.delete(true, post)
            }
            val payload = encodePosts()
            TGate.main { cb(payload) }
        }
    }

    fun toggleLike(
        postId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val pid = postId.toLong()
            val post = Post.tms.get(pid)
            val user = AccountCore.currentUser()
            if (post != null && user != null) {
                val existing = PostLike.tms.all().filter {
                    it.post_._id_ == pid && it.user_._id_ == user._id_
                }
                if (existing.isNotEmpty()) {
                    PostLike.tms.delete(true, existing)
                } else {
                    val like = PostLike()
                    like.post_ = post
                    like.user_ = user
                    like.time_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                    PostLike.tms.save(like)
                }
            }
            val payload = encodePosts()
            TGate.main { cb(payload) }
        }
    }

    context(TmsScope)
    private fun encodePosts(): String {
        val likesByPostId = PostLike.tms.all()
            .groupBy { it.post_._id_ }
            .mapValues { (_, likes) ->
                likes.map { it.user_._id_.toDouble() }.distinct()
            }

        val dtos = Post.tms.all()
            .map { post ->
                val timeMs = post.time_.toInstant(TimeZone.UTC).toEpochMilliseconds().toDouble()
                val url = runCatching { post.mediaUrl_ }.getOrNull().orEmpty()
                val type = if (url.isNotEmpty()) {
                    runCatching { post.mediaType_ }.getOrNull()?.name?.lowercase()
                } else {
                    null
                }
                PostDto(
                    id = post._id_.toDouble(),
                    authorId = post.author_._id_.toDouble(),
                    caption = post.caption_,
                    mediaUrl = url,
                    mediaType = type,
                    time = timeMs,
                    edited = post.edited_,
                    likes = likesByPostId[post._id_].orEmpty(),
                )
            }
            .sortedByDescending { it.time }

        return json.encodeToString(dtos)
    }
}
