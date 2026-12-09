package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.Comment
import ai.tambo.foundation.ngoma.models.CommentLike
import ai.tambo.foundation.ngoma.models.Post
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
data class CommentDto(
    val id: Double,
    val postId: Double,
    val authorId: Double,
    val text: String,
    val time: Double,
    val parentId: Double? = null,
    val edited: Boolean = false,
    val deleted: Boolean = false,
    val likes: List<Double> = emptyList(),
)

/**
 * Logique métier TModeler pour les commentaires (Comment) et leurs likes (CommentLike).
 * Toutes les lectures et écritures s'exécutent dans TGate.data ; les résultats JSON
 * sont renvoyés à JavaScript sur le thread principal via TGate.main.
 */
object CommentCore {
    private val json = Json { encodeDefaults = true }

    fun list(postId: Double, cb: (String) -> Unit) {
        TGate.data {
            val payload = encodeComments(postId.toLong())
            TGate.main { cb(payload) }
        }
    }

    fun add(
        postId: Double,
        authorId: Double,
        text: String,
        parentId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val pid = postId.toLong()
            val post = Post.tms.get(pid)
            val author = User.tms.get(authorId.toLong())
            val cleanText = text.trim()
            if (post != null && author != null && cleanText.isNotEmpty()) {
                val comment = Comment()
                comment.post_ = post
                comment.author_ = author
                comment.content_ = cleanText
                if (parentId > 0.0) {
                    val parent = Comment.tms.get(parentId.toLong())
                    if (parent != null && parent.post_._id_ == pid) {
                        comment.parent_ = parent
                    }
                }
                comment.time_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                comment.edited_ = false
                comment.deleted_ = false
                Comment.tms.save(comment)
            }
            val payload = encodeComments(pid)
            TGate.main { cb(payload) }
        }
    }

    fun edit(
        commentId: Double,
        userId: Double,
        text: String,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val comment = Comment.tms.get(commentId.toLong())
            val pid = comment?.post_?._id_ ?: 0L
            val cleanText = text.trim()
            if (comment != null && !comment.deleted_ && comment.author_._id_ == userId.toLong() && cleanText.isNotEmpty()) {
                comment.content_ = cleanText
                comment.edited_ = true
                Comment.tms.save(comment)
            }
            val payload = encodeComments(pid)
            TGate.main { cb(payload) }
        }
    }

    fun delete(
        commentId: Double,
        userId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val comment = Comment.tms.get(commentId.toLong())
            val pid = comment?.post_?._id_ ?: 0L
            if (comment != null && comment.author_._id_ == userId.toLong()) {
                comment.deleted_ = true
                comment.content_ = ""
                Comment.tms.save(comment)
            }
            val payload = encodeComments(pid)
            TGate.main { cb(payload) }
        }
    }

    fun toggleLike(
        commentId: Double,
        userId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val cid = commentId.toLong()
            val uid = userId.toLong()
            val comment = Comment.tms.get(cid)
            val user = User.tms.get(uid)
            val pid = comment?.post_?._id_ ?: 0L
            if (comment != null && user != null) {
                val existing = CommentLike.tms.all().filter {
                    it.comment_._id_ == cid && it.user_._id_ == uid
                }
                if (existing.isNotEmpty()) {
                    CommentLike.tms.delete(true, existing)
                } else {
                    val like = CommentLike()
                    like.comment_ = comment
                    like.user_ = user
                    like.time_ = Clock.System.now().toLocalDateTime(TimeZone.UTC)
                    CommentLike.tms.save(like)
                }
            }
            val payload = encodeComments(pid)
            TGate.main { cb(payload) }
        }
    }

    fun deleteByPost(postId: Double, cb: (String) -> Unit) {
        TGate.data {
            val pid = postId.toLong()
            val comments = Comment.tms.all().filter { it.post_._id_ == pid }
            if (comments.isNotEmpty()) {
                val commentIds = comments.map { it._id_ }.toSet()
                val likes = CommentLike.tms.all().filter { it.comment_._id_ in commentIds }
                if (likes.isNotEmpty()) {
                    CommentLike.tms.delete(true, likes)
                }
                Comment.tms.delete(true, comments)
            }
            TGate.main { cb("[]") }
        }
    }

    context(TmsScope)
    private fun encodeComments(postId: Long): String {
        if (postId <= 0L) return "[]"
        val likesByCommentId = CommentLike.tms.all()
            .groupBy { it.comment_._id_ }
            .mapValues { (_, likes) ->
                likes.map { it.user_._id_.toDouble() }.distinct()
            }

        val dtos = Comment.tms.all()
            .filter { it.post_._id_ == postId }
            .map { comment ->
                val timeMs = comment.time_.toInstant(TimeZone.UTC).toEpochMilliseconds().toDouble()
                val parentId = runCatching { comment.parent_._id_ }.getOrNull()?.takeIf { it > 0L }?.toDouble()
                CommentDto(
                    id = comment._id_.toDouble(),
                    postId = comment.post_._id_.toDouble(),
                    authorId = comment.author_._id_.toDouble(),
                    text = comment.content_,
                    time = timeMs,
                    parentId = parentId,
                    edited = comment.edited_,
                    deleted = comment.deleted_,
                    likes = likesByCommentId[comment._id_].orEmpty(),
                )
            }
            .sortedBy { it.time }

        return json.encodeToString(dtos)
    }
}
