import { useEffect, useState } from 'react'
import { accountBridge, type Conversation, type ConversationMember, type MessagingBridge } from '../lib/bridge'
import { Avatar, useBridge } from './Home'

const day = (t: number) => new Date(t).toLocaleDateString('fr-FR')

function describe(member: ConversationMember): string {
  const when = member.leftAt ? ` le ${day(member.leftAt)}` : ''
  if (member.status === 'left') return `A quitté le groupe${when}`
  if (member.status === 'removed') return `Retiré du groupe${when}`
  return member.admin ? 'Administrateur' : 'Membre'
}

/** Membres d'un groupe : tout le monde les voit, un administrateur en ajoute et en retire. */
export default function MembersDialog({ conv, bridge, currentUserId, onClose }: {
  conv: Conversation
  bridge: MessagingBridge
  currentUserId: number
  onClose: () => void
}) {
  const users = useBridge(accountBridge, () => accountBridge.users())
  const [members, setMembers] = useState<ConversationMember[]>([])
  const [error, setError] = useState('')

  useEffect(() => {
    let active = true
    bridge.members(conv.id).then(
      (list) => { if (active) setMembers(list) },
      () => { if (active) setError('Impossible de charger les membres.') },
    )
    return () => {
      active = false
    }
  }, [bridge, conv.id])

  const activeIds = new Set(members.filter((m) => m.status === 'active').map((m) => m.userId))
  const candidates = users.filter((u) => !activeIds.has(u.id))

  function apply(change: Promise<ConversationMember[]>) {
    setError('')
    change.then(setMembers, () => setError('Cette action n’a pas pu se faire.'))
  }

  return (
    <div className="absolute inset-0 z-30 flex items-center justify-center bg-black/40 p-4" onClick={onClose}>
      <div className="bg-white rounded-3xl w-full max-w-md max-h-full overflow-y-auto p-6 flex flex-col gap-3" onClick={(e) => e.stopPropagation()}>
        <div className="flex items-center">
          <h3 className="text-xl font-extrabold flex-1">Membres</h3>
          <button className="text-xl px-2" onClick={onClose} aria-label="Fermer">✕</button>
        </div>
        {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
        {members.map((m) => (
          <div key={m.userId} className={`flex items-center gap-3 ${m.status === 'active' ? '' : 'opacity-60'}`}>
            <Avatar name={m.name} size={36} />
            <div className="flex-1 min-w-0">
              <p className="font-semibold truncate">{m.name}{m.userId === currentUserId ? ' (vous)' : ''}</p>
              <p className="text-xs text-secondary">{describe(m)}</p>
            </div>
            {conv.admin && m.status === 'active' && m.userId !== currentUserId && (
              <button className="text-sm text-negative font-semibold" onClick={() => apply(bridge.removeMember(conv.id, m.userId))}>Retirer</button>
            )}
          </div>
        ))}
        {conv.admin && candidates.length > 0 && (
          <>
            <h4 className="font-bold mt-2">Ajouter</h4>
            {candidates.map((u) => (
              <div key={u.id} className="flex items-center gap-3">
                <Avatar name={u.name} size={36} />
                <p className="flex-1 min-w-0 truncate">{u.name}</p>
                <button className="text-sm text-brand font-semibold" onClick={() => apply(bridge.addMember(conv.id, u.id))}>Ajouter</button>
              </div>
            ))}
          </>
        )}
      </div>
    </div>
  )
}
