
package ai.tambo.foundation.ngoma.models

import ai.tambo.tmodeler.field.common.IntField
import ai.tambo.tmodeler.field.advanced.BoolField
import ai.tambo.tmodeler.field.advanced.EnumField
import ai.tambo.tmodeler.field.advanced.ModelField
import ai.tambo.tmodeler.field.advanced.TimeField
import ai.tambo.tmodeler.model.TModel
import ai.tambo.tmodeler.model.TMignore
import ai.tambo.tmodeler.ms.Tms

enum class MemberRole {
    MEMBER,
    ADMIN
}

/**
 * ACTIVE : la personne lit et écrit dans la conversation.
 * LEFT : elle est partie d'elle-même. REMOVED : un administrateur l'a retirée.
 */
enum class MembershipStatus {
    ACTIVE,
    LEFT,
    REMOVED
}

/** Un passage dans une conversation. Quelqu'un qui part puis revient a deux lignes : l'historique reste. */
class ConversationMember : TModel<ConversationMember>() {

    var conversation = ModelField(Conversation::class)
    var user = ModelField(User::class)

    var joinedAt = TimeField()
    var leftAt = TimeField().nullable()

    var role = EnumField(MemberRole.values())
        .default(MemberRole.MEMBER)

    var status = EnumField(MembershipStatus.values())
        .default(MembershipStatus.ACTIVE)

    var unreadCount = IntField().default(0)

    var isPinned = BoolField().default(false)
    var isMuted = BoolField().default(false)
    var isArchived = BoolField().default(false)

    @TMignore var conversation_ by conversation
    @TMignore var user_ by user
    @TMignore var joinedAt_ by joinedAt
    @TMignore var leftAt_ by leftAt
    @TMignore var role_ by role
    @TMignore var status_ by status
    @TMignore var unreadCount_ by unreadCount
    @TMignore var isPinned_ by isPinned
    @TMignore var isMuted_ by isMuted
    @TMignore var isArchived_ by isArchived

    companion object {
        val tms by lazy { Tms(ConversationMember::class) }
    }
}
