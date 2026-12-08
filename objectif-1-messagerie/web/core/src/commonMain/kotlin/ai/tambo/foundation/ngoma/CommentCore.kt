
package ai.tambo.foundation.ngoma

import ai.tambo.foundation.ngoma.models.Comment
import ai.tambo.foundation.ngoma.models.CommentLike
import ai.tambo.tmodeler.ms.ext.filter
import ai.tambo.tmodeler.ms.ext.lazy
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.absoluteValue
import ai.tambo.foundation.ngoma.models.Post
import ai.tambo.foundation.ngoma.models.User
import ai.tambo.tmodeler.field.advanced.TimeField
object CommentCore {

    /**
     * Récupère les commentaires d'une publication au format JSON.
     */
    fun list(postId: Double): String {
        val targetPostId = postId.toLong()

        val allComments = Comment.tms
            .with(Comment())
            .lazy()
            .filter()
            .coreBuild()

        val allLikes = CommentLike.tms
            .with(CommentLike())
            .lazy()
            .filter()
            .coreBuild()

        val comments = allComments
            .filter {
                it.post.dep.get()?.absoluteValue == targetPostId
            }
            .sortedBy {
                it.time.get()
                    ?.toInstant(TimeZone.currentSystemDefault())
                    ?.toEpochMilliseconds() ?: 0L
            }

        return buildJsonArray {
            comments.forEach { comment ->

                val commentId = comment._id_

                val parentId = comment.parent.dep
                    .get()
                    ?.absoluteValue

                val likes = allLikes.filter {
                    it.comment.dep.get()?.absoluteValue == commentId
                }

                add(buildJsonObject {

                    put("id", JsonPrimitive(commentId.toDouble()))

                    put(
                        "postId",
                        JsonPrimitive(targetPostId.toDouble())
                    )

                    put(
                        "authorId",
                        JsonPrimitive(
                            comment.author.dep.get()
                                ?.absoluteValue
                                ?.toDouble() ?: 0.0
                        )
                    )

                    put("text", JsonPrimitive(comment.content_))

                    put(
                        "time",
                        JsonPrimitive(
                            comment.time.get()
                                ?.toInstant(TimeZone.currentSystemDefault())
                                ?.toEpochMilliseconds()
                                ?.toDouble() ?: 0.0
                        )
                    )

                    if (parentId != null && parentId > 0L) {
                        put("parentId", JsonPrimitive(parentId.toDouble()))
                    }

                    put("edited", JsonPrimitive(comment.edited_))
                    put("deleted", JsonPrimitive(comment.deleted_))

                    put("likes", buildJsonArray {
                        likes.forEach { like ->
                            val userId = like.user.dep.get()?.absoluteValue

                            if (userId != null) {
                                add(JsonPrimitive(userId.toDouble()))
                            }
                        }
                    })
                })
            }
        }.toString()
    }
    fun add(
    postId: Double,
    authorId: Double,
    text: String,
    parentId: Double
): Double {

    val targetPostId = postId.toLong()
    val targetAuthorId = authorId.toLong()
    val targetParentId = parentId.toLong()

    if (targetPostId <= 0L || targetAuthorId <= 0L) {
        return 0.0
    }

    val post = Post.tms
        .with(Post())
        .lazy()
        .filter()
        .coreBuild()
        .firstOrNull { it._id_ == targetPostId }
        ?: return 0.0

    val author = User.tms
        .with(User())
        .lazy()
        .filter()
        .coreBuild()
        .firstOrNull { it._id_ == targetAuthorId }
        ?: return 0.0

    val content = text.trim()

    if (content.isEmpty()) {
        return 0.0
    }

    val comment = Comment()

    comment.post_ = post
    comment.author_ = author
    comment.content_ = content
    comment.time_ = TimeField.now()

    if (targetParentId > 0L) {
        val parent = Comment.tms
            .with(Comment())
            .lazy()
            .filter()
            .coreBuild()
            .firstOrNull {
                it._id_ == targetParentId &&
                it.post.dep.get()?.absoluteValue == targetPostId
            } ?: return 0.0

        comment.parent_ = parent
    }

    comment.isave()

    return comment._id_.toDouble()
}
fun edit(
    commentId: Double,
    userId: Double,
    text: String
): Boolean {

    val targetCommentId = commentId.toLong()
    val targetUserId = userId.toLong()
    val content = text.trim()

    if (targetCommentId <= 0L || targetUserId <= 0L || content.isEmpty()) {
        return false
    }

    val comment = Comment.tms
        .with(Comment())
        .lazy()
        .filter()
        .coreBuild()
        .firstOrNull {
            it._id_ == targetCommentId &&
            it.author.dep.get()?.absoluteValue == targetUserId
        } ?: return false

    if (comment.deleted_) {
        return false
    }

    comment.content_ = content
    comment.edited_ = true
    comment.isave()

    return true
}
fun delete(
    commentId: Double,
    userId: Double
): Boolean {

    val targetCommentId = commentId.toLong()
    val targetUserId = userId.toLong()

    if (targetCommentId <= 0L || targetUserId <= 0L) {
        return false
    }

    val comment = Comment.tms
        .with(Comment())
        .lazy()
        .filter()
        .coreBuild()
        .firstOrNull {
            it._id_ == targetCommentId &&
            it.author.dep.get()?.absoluteValue == targetUserId
        } ?: return false

    if (comment.deleted_) {
        return false
    }

    comment.content_ = ""
    comment.deleted_ = true
    comment.isave()

    return true
}

fun toggleLike(
    commentId: Double,
    userId: Double
): Boolean {

    val targetCommentId = commentId.toLong()
    val targetUserId = userId.toLong()

    if (targetCommentId <= 0L || targetUserId <= 0L) {
        return false
    }

    val comment = Comment.tms
        .with(Comment())
        .lazy()
        .filter()
        .coreBuild()
        .firstOrNull { it._id_ == targetCommentId }
        ?: return false

    if (comment.deleted_) {
        return false
    }

    val user = User.tms
        .with(User())
        .lazy()
        .filter()
        .coreBuild()
        .firstOrNull { it._id_ == targetUserId }
        ?: return false

    val existingLike = CommentLike.tms
        .with(CommentLike())
        .lazy()
        .filter()
        .coreBuild()
        .firstOrNull {
            it.comment.dep.get()?.absoluteValue == targetCommentId &&
            it.user.dep.get()?.absoluteValue == targetUserId
        }

    if (existingLike != null) {
        existingLike.idelete()
        return true
    }

    val like = CommentLike()
    like.comment_ = comment
    like.user_ = user
    like.time_ = TimeField.now()
    like.isave()

    return true
}

fun deleteByPost(postId: Double): Boolean {

    val targetPostId = postId.toLong()

    if (targetPostId <= 0L) {
        return false
    }

    val comments = Comment.tms
        .with(Comment())
        .lazy()
        .filter()
        .coreBuild()
        .filter {
            it.post.dep.get()?.absoluteValue == targetPostId
        }

    val commentIds = comments.map { it._id_ }.toSet()

    val likes = CommentLike.tms
        .with(CommentLike())
        .lazy()
        .filter()
        .coreBuild()
        .filter {
            it.comment.dep.get()?.absoluteValue in commentIds
        }

    // Supprimer d'abord les J'aime.
    likes.forEach { it.idelete() }

    // Supprimer ensuite tous les commentaires et réponses.
    comments.forEach { it.idelete() }

    return true
}


}
