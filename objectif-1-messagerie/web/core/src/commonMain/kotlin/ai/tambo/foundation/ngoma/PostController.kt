package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.Comment
import ai.tambo.foundation.ngoma.models.CommentLike
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.PostLike
import ai.tambo.foundation.ngoma.models.PostMediaType
import ai.tambo.foundation.ngoma.models.User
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

object PostController {

    private val json = Json { encodeDefaults = true }

            fun listPosts(cb: (String) -> Unit) {
        TGate.data {
            val payload = try {
                encodePosts()
            } catch (e: Exception) {
                errorJson("POST_LIST_FAILED")
            }
            cb(payload)
        }
    }

    fun publishPost(
        authorId: Double,
        caption: String,
        mediaUrl: String,
        mediaType: String,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                if (!isValidId(authorId)) {
                    errorJson("INVALID_AUTHOR_ID")
                } else {
                    val author = User.tms.get(authorId.toLong())

                    if (author == null) {
                        errorJson("AUTHOR_NOT_FOUND")
                    } else {
                        val post = Post()
                        post.author_ = author
                        post.caption_ = caption.trim()

                        val trimmedUrl = mediaUrl.trim()
                        if (trimmedUrl.isNotEmpty()) {
                            post.mediaUrl_ = trimmedUrl

                            when (mediaType.lowercase()) {
                                "image" -> post.mediaType_ = PostMediaType.IMAGE
                                "video" -> post.mediaType_ = PostMediaType.VIDEO
                            }
                        }

                        post.time_ =
                            Clock.System.now().toLocalDateTime(TimeZone.UTC)
                        post.edited_ = false

                        Post.tms.save(post)
                        encodePosts()
                    }
                }
            } catch (e: Exception) {
                errorJson("POST_PUBLISH_FAILED")
            }

            cb(payload)
        }
    }

    fun editPost(
        postId: Double,
        authorId: Double,
        caption: String,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                if (!isValidId(postId) || !isValidId(authorId)) {
                    errorJson("INVALID_ID")
                } else {
                    val post = Post.tms.get(postId.toLong())

                    if (post != null && post.author_._id_ == authorId.toLong()) {
                        post.caption_ = caption.trim()
                        post.edited_ = true
                        Post.tms.save(post)
                    }

                    encodePosts()
                }
            } catch (e: Exception) {
                errorJson("POST_EDIT_FAILED")
            }

            cb(payload)
        }
    }

    fun removePost(
        postId: Double,
        authorId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                if (!isValidId(postId) || !isValidId(authorId)) {
                    errorJson("INVALID_ID")
                } else {
                    val id = postId.toLong()
                    val post = Post.tms.get(id)

                    if (post != null && post.author_._id_ == authorId.toLong()) {
                        val postLikes = PostLike.tms.all()
                            .filter { it.post_._id_ == id }

                        if (postLikes.isNotEmpty()) {
                            PostLike.tms.delete(true, postLikes)
                        }

                        val comments = Comment.tms.all()
                            .filter { it.post_._id_ == id }

                        if (comments.isNotEmpty()) {
                            val commentIds = comments.map { it._id_ }.toSet()

                            val commentLikes = CommentLike.tms.all()
                                .filter { it.comment_._id_ in commentIds }

                            if (commentLikes.isNotEmpty()) {
                                CommentLike.tms.delete(true, commentLikes)
                            }

                            Comment.tms.delete(true, comments)
                        }

                        Post.tms.delete(true, post)
                    }

                    encodePosts()
                }
            } catch (e: Exception) {
                errorJson("POST_DELETE_FAILED")
            }

            cb(payload)
        }
    }

    fun toggleLike(
        postId: Double,
        userId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                if (!isValidId(postId) || !isValidId(userId)) {
                    errorJson("INVALID_ID")
                } else {
                    val pid = postId.toLong()
                    val uid = userId.toLong()

                    val post = Post.tms.get(pid)
                    val user = User.tms.get(uid)

                    if (post != null && user != null) {
                        val existingLikes = PostLike.tms.all()
                            .filter {
                                it.post_._id_ == pid &&
                                    it.user_._id_ == uid
                            }

                        if (existingLikes.isNotEmpty()) {
                            PostLike.tms.delete(true, existingLikes)
                        } else {
                            val like = PostLike()
                            like.post_ = post
                            like.user_ = user
                            like.time_ =
                                Clock.System.now().toLocalDateTime(TimeZone.UTC)

                            PostLike.tms.save(like)
                        }
                    }

                    encodePosts()
                }
            } catch (e: Exception) {
                errorJson("POST_LIKE_FAILED")
            }

            cb(payload)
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
                val timeMs = post.time_
                    .toInstant(TimeZone.UTC)
                    .toEpochMilliseconds()
                    .toDouble()

                val url = runCatching {
                    post.mediaUrl_
                }.getOrNull().orEmpty()

                val type = if (url.isNotEmpty()) {
                    runCatching {
                        post.mediaType_?.name?.lowercase()
                    }.getOrNull()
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

    private fun isValidId(value: Double): Boolean {
        return value.isFinite() &&
            value > 0 &&
            value % 1.0 == 0.0 &&
            value <= Long.MAX_VALUE.toDouble()
    }

    private fun errorJson(code: String): String {
        return """{"error":"$code"}"""
    }
}
