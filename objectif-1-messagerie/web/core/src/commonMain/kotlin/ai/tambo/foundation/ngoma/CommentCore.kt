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

object CommentCore {

    private val json = Json { encodeDefaults = true }

    fun list(postId: Double, cb: (String) -> Unit) {
        TGate.data {
            val payload = try {
                if (!isValidId(postId)) {
                    errorJson("INVALID_POST_ID")
                } else {
                    encodeComments(postId.toLong())
                }
            } catch (e: Exception) {
                errorJson("COMMENT_LIST_FAILED")
            }

            cb(payload)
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
            val payload = try {
                if (!isValidId(postId) || !isValidId(authorId)) {
                    errorJson("INVALID_ID")
                } else if (parentId != 0.0 && !isValidId(parentId)) {
                    errorJson("INVALID_PARENT_ID")
                } else {
                    val pid = postId.toLong()
                    val post = Post.tms.get(pid)
                    val author = User.tms.get(authorId.toLong())
                    val cleanText = text.trim()

                    if (post == null) {
                        errorJson("POST_NOT_FOUND")
                    } else if (author == null) {
                        errorJson("AUTHOR_NOT_FOUND")
                    } else if (cleanText.isEmpty()) {
                        errorJson("EMPTY_COMMENT")
                    } else {
                        val parent = if (parentId > 0.0) {
                            Comment.tms.get(parentId.toLong())
                        } else {
                            null
                        }

                        if (parentId > 0.0 &&
                            (parent == null || parent.post_._id_ != pid)
                        ) {
                            errorJson("INVALID_COMMENT_PARENT")
                        } else {
                            val comment = Comment()
                            comment.post_ = post
                            comment.author_ = author
                            comment.content_ = cleanText

                            if (parent != null) {
                                comment.parent_ = parent
                            }

                            comment.time_ =
                                Clock.System.now().toLocalDateTime(TimeZone.UTC)
                            comment.edited_ = false
                            comment.deleted_ = false

                            Comment.tms.save(comment)
                            encodeComments(pid)
                        }
                    }
                }
            } catch (e: Exception) {
                errorJson("COMMENT_ADD_FAILED")
            }

            cb(payload)
        }
    }

    fun edit(
        commentId: Double,
        userId: Double,
        text: String,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                if (!isValidId(commentId) || !isValidId(userId)) {
                    errorJson("INVALID_ID")
                } else {
                    val comment = Comment.tms.get(commentId.toLong())
                    val cleanText = text.trim()

                    if (comment == null) {
                        errorJson("COMMENT_NOT_FOUND")
                    } else {
                        val pid = comment.post_._id_

                        if (comment.author_._id_ == userId.toLong() &&
                            !comment.deleted_ &&
                            cleanText.isNotEmpty()
                        ) {
                            comment.content_ = cleanText
                            comment.edited_ = true
                            Comment.tms.save(comment)
                        }

                        encodeComments(pid)
                    }
                }
            } catch (e: Exception) {
                errorJson("COMMENT_EDIT_FAILED")
            }

            cb(payload)
        }
    }

    fun delete(
        commentId: Double,
        userId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                if (!isValidId(commentId) || !isValidId(userId)) {
                    errorJson("INVALID_ID")
                } else {
                    val comment = Comment.tms.get(commentId.toLong())

                    if (comment == null) {
                        errorJson("COMMENT_NOT_FOUND")
                    } else {
                        val pid = comment.post_._id_

                        if (comment.author_._id_ == userId.toLong() &&
                            !comment.deleted_
                        ) {
                            comment.deleted_ = true
                            comment.content_ = ""
                            Comment.tms.save(comment)
                        }

                        encodeComments(pid)
                    }
                }
            } catch (e: Exception) {
                errorJson("COMMENT_DELETE_FAILED")
            }

            cb(payload)
        }
    }

    fun toggleLike(
        commentId: Double,
        userId: Double,
        cb: (String) -> Unit,
    ) {
        TGate.data {
            val payload = try {
                if (!isValidId(commentId) || !isValidId(userId)) {
                    errorJson("INVALID_ID")
                } else {
                    val cid = commentId.toLong()
                    val uid = userId.toLong()

                    val comment = Comment.tms.get(cid)
                    val user = User.tms.get(uid)

                    if (comment == null) {
                        errorJson("COMMENT_NOT_FOUND")
                    } else if (user == null) {
                        errorJson("USER_NOT_FOUND")
                    } else if (comment.deleted_) {
                        errorJson("COMMENT_DELETED")
                    } else {
                        val pid = comment.post_._id_

                        val existing = CommentLike.tms.all().filter {
                            it.comment_._id_ == cid &&
                                it.user_._id_ == uid
                        }

                        if (existing.isNotEmpty()) {
                            CommentLike.tms.delete(true, existing)
                        } else {
                            val like = CommentLike()
                            like.comment_ = comment
                            like.user_ = user
                            like.time_ =
                                Clock.System.now().toLocalDateTime(TimeZone.UTC)

                            CommentLike.tms.save(like)
                        }

                        encodeComments(pid)
                    }
                }
            } catch (e: Exception) {
                errorJson("COMMENT_LIKE_FAILED")
            }

            cb(payload)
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
                val timeMs = comment.time_
                    .toInstant(TimeZone.UTC)
                    .toEpochMilliseconds()
                    .toDouble()

                val parentId = runCatching {
                    comment.parent_._id_
                }.getOrNull()
                    ?.takeIf { it > 0L }
                    ?.toDouble()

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
