
import { useEffect, useMemo, useRef, useState } from 'react'
import type { ReactNode } from 'react'

import type {
  AccountBridge,
  Conversation,
  Message,
  MessagingBridge,
} from '../lib/bridge'

import { Avatar, hour, useBridge } from './Home'

const EMOJIS = ['👍', '❤️', '😂', '😮']

type ConversationViewProps = {
  conv: Conversation
  bridge: MessagingBridge
  accountBridge: AccountBridge
  currentUserId: number
}

type MessagingBridgeWithLoader = MessagingBridge & {
  ensureMessagesLoaded?: (conversationId: number) => Promise<void>
}

export default function ConversationView({
  conv,
  bridge,
  accountBridge,
  currentUserId,
}: ConversationViewProps) {
  const messages = useBridge(bridge, () =>
    bridge.messages(conv.id)
  )

  // Build an O(n) index for fast quoted-message lookup.
  const messagesById = new Map(
    messages.map((message) => [message.id, message] as const)
  )

  const [input, setInput] = useState('')
  const [replyTo, setReplyTo] = useState<Message | null>(null)
  const [editing, setEditing] = useState<Message | null>(null)
  const [menuFor, setMenuFor] = useState<number | null>(null)
  const [headerMenu, setHeaderMenu] = useState(false)

  // Gestion des membres du groupe.
  const [showMembers, setShowMembers] = useState(false)
  const [memberSearch, setMemberSearch] = useState('')
  const [memberActionLoading, setMemberActionLoading] =
    useState(false)

  const endRef = useRef<HTMLDivElement>(null)
  const fileRef = useRef<HTMLInputElement>(null)

  const isGroup = conv.type === 'GROUP'
  const members = conv.members ?? []

  // Récupère le rôle de l'utilisateur connecté.
  const currentMember = members.find(
    (member) => member.id === currentUserId
  )

  const isAdmin = currentMember?.role === 'ADMIN'

  /**
   * Recherche les utilisateurs qui ne sont pas encore
   * membres de cette conversation.
   */
  const availableUsers = useMemo(() => {
    const search = memberSearch.trim().toLowerCase()
    const existingMemberIds = new Set(
      members.map((member) => member.id)
    )

    return accountBridge
      .users(search)
      .filter((candidate) => candidate.id !== currentUserId)
      .filter((candidate) => !existingMemberIds.has(candidate.id))
      .filter((candidate) => {
        if (!search) return true

        return (
          candidate.name.toLowerCase().includes(search) ||
          candidate.id.toString().includes(search)
        )
      })
  }, [
    accountBridge,
    memberSearch,
    members,
    currentUserId,
  ])

  /**
   * Charge les messages persistés dans TModeler.
   */
  useEffect(() => {
    let active = true

    const messageBridge = bridge as MessagingBridgeWithLoader

    if (typeof messageBridge.ensureMessagesLoaded !== 'function') {
      return
    }

    messageBridge.ensureMessagesLoaded(conv.id).catch((error) => {
      if (active) {
        console.error(
          'Erreur lors du chargement des messages :',
          error
        )
      }
    })

    return () => {
      active = false
    }
  }, [bridge, conv.id])

  /**
   * Défilement automatique vers le dernier message.
   * Marque également la conversation comme lue.
   */
  useEffect(() => {
    endRef.current?.scrollIntoView({
      behavior: 'smooth',
    })
  }, [messages.length, conv.id])

  useEffect(() => {
    bridge.markRead(conv.id)
  }, [conv.id, bridge])

  /**
   * Envoi ou modification d'un message.
   */
  function submit() {
    const text = input.trim()

    if (!text) return

    if (editing) {
      if (editing.authorId !== currentUserId) {
        console.error(
          'Modification refusée : ce message ne vous appartient pas.'
        )
        return
      }

      bridge.edit(editing.id, text)
    } else {
      bridge.send(conv.id, text, {
        replyToId: replyTo?.id,
      })
    }

    setInput('')
    setReplyTo(null)
    setEditing(null)
  }

  /**
   * Annule une réponse ou une modification.
   */
  function cancelAction() {
    setEditing(null)
    setReplyTo(null)
    setInput('')
  }

  /**
   * Ajoute un membre au groupe.
   */
  async function handleAddMember(targetUserId: number) {
    if (!isGroup || !isAdmin) return

    if (!bridge.addGroupMember) {
      window.alert(
        "L'ajout de membres n'est pas disponible dans le bridge."
      )
      return
    }

    setMemberActionLoading(true)

    try {
      await bridge.addGroupMember(conv.id, targetUserId)
      setMemberSearch('')
    } catch (error) {
      console.error('Group member addition failed:', error)

      window.alert(
        error instanceof Error
          ? `Impossible d'ajouter ce membre : ${error.message}`
          : "Une erreur est survenue lors de l'ajout du membre."
      )
    } finally {
      setMemberActionLoading(false)
    }
  }

  /**
   * Retire un membre du groupe.
   */
  async function handleRemoveMember(targetUserId: number) {
    if (!isGroup || !isAdmin) return

    if (targetUserId === currentUserId) {
      window.alert(
        'Vous ne pouvez pas vous retirer vous-même de cette interface.'
      )
      return
    }

    if (!bridge.removeGroupMember) {
      window.alert(
        'Le retrait de membres n’est pas disponible dans le bridge.'
      )
      return
    }

    const targetMember = members.find(
      (member) => member.id === targetUserId
    )

    if (!targetMember) return

    const confirmed = window.confirm(
      `Voulez-vous vraiment retirer ${targetMember.name} du groupe ?`
    )

    if (!confirmed) return

    setMemberActionLoading(true)

    try {
      await bridge.removeGroupMember(conv.id, targetUserId)
    } catch (error) {
      console.error('Group member removal failed:', error)

      window.alert(
        error instanceof Error
          ? `Impossible de retirer ce membre : ${error.message}`
          : 'Une erreur est survenue lors du retrait du membre.'
      )
    } finally {
      setMemberActionLoading(false)
    }
  }

  /**
   * Modifie le rôle d'un membre.
   */
  async function handleChangeRole(
    targetUserId: number,
    newRole: 'ADMIN' | 'MEMBER'
  ) {
    if (!isGroup || !isAdmin) return

    if (targetUserId === currentUserId) {
      window.alert(
        'Vous ne pouvez pas modifier votre propre rôle depuis cette interface.'
      )
      return
    }

    if (!bridge.updateGroupMemberRole) {
      window.alert(
        'La modification des rôles n’est pas disponible dans le bridge.'
      )
      return
    }

    const targetMember = members.find(
      (member) => member.id === targetUserId
    )

    if (!targetMember) return

    const confirmed = window.confirm(
      `Changer le rôle de ${targetMember.name} en ${newRole} ?`
    )

    if (!confirmed) return

    setMemberActionLoading(true)

    try {
      await bridge.updateGroupMemberRole(
        conv.id,
        targetUserId,
        newRole
      )
    } catch (error) {
      console.error('Group role update failed:', error)

      window.alert(
        error instanceof Error
          ? `Impossible de modifier le rôle : ${error.message}`
          : 'Une erreur est survenue lors de la modification du rôle.'
      )
    } finally {
      setMemberActionLoading(false)
    }
  }

  const banner = editing
    ? 'Modification du message'
    : replyTo
      ? `Réponse à : ${replyTo.text}`
      : null

  return (
    <div className="h-full flex flex-col">

      {/* En-tête de la conversation */}
      <header className="flex items-center gap-3 bg-white border-b border-hairline px-4 py-2.5 relative">
        <Avatar name={conv.title} size={40} />

        <div className="flex-1 min-w-0">
          <h2 className="font-bold text-[17px] truncate">
            {conv.title}
          </h2>

          {isGroup && (
            <p className="text-xs text-secondary">
              {members.length} membre(s)
            </p>
          )}
        </div>

        {isGroup && (
          <button
            type="button"
            onClick={() => setShowMembers(true)}
            className="rounded-xl bg-muted px-3 py-2 text-sm font-semibold hover:bg-brand-50"
          >
            👥 Membres
          </button>
        )}

        <button
          className="text-xl px-2"
          onClick={() => setHeaderMenu(!headerMenu)}
          aria-label="Options de conversation"
        >
          ⋮
        </button>

        {headerMenu && (
          <div className="absolute right-3 top-14 z-10 bg-white rounded-xl shadow-lg border border-hairline py-1 w-56 text-sm">

            <MenuItem
              onClick={() => {
                bridge.setPinned(conv.id, !conv.pinned)
                setHeaderMenu(false)
              }}
            >
              {conv.pinned ? 'Désépingler' : 'Épingler'}
            </MenuItem>

            <MenuItem
              onClick={() => {
                bridge.setMuted(conv.id, !conv.muted)
                setHeaderMenu(false)
              }}
            >
              {conv.muted
                ? 'Réactiver les notifications'
                : 'Mettre en sourdine'}
            </MenuItem>

            <MenuItem
              onClick={() => {
                bridge.setArchived(conv.id, !conv.archived)
                setHeaderMenu(false)
              }}
            >
              {conv.archived ? 'Désarchiver' : 'Archiver'}
            </MenuItem>
          </div>
        )}
      </header>

      {/* Historique des messages */}
      <div className="flex-1 overflow-y-auto px-4 py-3 flex flex-col gap-1.5">

        {messages.map((message) => {
          const mine = message.authorId === currentUserId

          const quoted = message.replyToId
            ? messagesById.get(message.replyToId)
            : undefined

          return (
            <div
              key={message.id}
              className={`flex ${
                mine ? 'justify-end' : 'justify-start'
              }`}
            >
              <div
                className={`relative flex flex-col ${
                  mine ? 'items-end' : 'items-start'
                }`}
              >
                <button
                  disabled={message.deleted}
                  onClick={() =>
                    setMenuFor(
                      menuFor === message.id
                        ? null
                        : message.id
                    )
                  }
                  className={`max-w-[460px] text-left rounded-2xl px-3 py-2 ${
                    mine
                      ? 'bg-brand text-white'
                      : 'bg-white text-ink'
                  }`}
                >
                  {/* Message auquel on répond */}
                  {quoted && (
                    <p className="text-xs opacity-75 truncate mb-1">
                      {quoted.text || 'Message supprimé'}
                    </p>
                  )}

                  {/* Contenu du message */}
                  {message.deleted ? (
                    <span className="italic opacity-60 text-sm">
                      Message supprimé
                    </span>
                  ) : (
                    <>
                      {message.attachment && (
                        <p className="text-sm font-semibold">
                          📎 {message.attachment}
                        </p>
                      )}

                      {message.text && (
                        <p className="whitespace-pre-wrap break-words">
                          {message.text}
                        </p>
                      )}
                    </>
                  )}

                  {/* Heure et statut */}
                  <p className="text-[11px] opacity-65 text-right">
                    {hour(message.time)}
                    {message.edited ? ' · modifié' : ''}
                  </p>
                </button>

                {/* Réactions */}
                {Object.keys(message.reactions).length > 0 && (
                  <span className="mt-0.5 bg-muted rounded-full px-2 py-0.5 text-xs">
                    {Object.entries(message.reactions)
                      .map(([emoji, count]) =>
                        `${emoji} ${count}`
                      )
                      .join('  ')}
                  </span>
                )}

                {/* Menu des actions */}
                {menuFor === message.id && (
                  <div
                    className={`absolute z-10 top-full mt-1 ${
                      mine ? 'right-0' : 'left-0'
                    } bg-white rounded-xl shadow-lg border border-hairline py-1 w-48 text-sm`}
                  >
                    <div className="flex px-2">
                      {EMOJIS.map((emoji) => (
                        <button
                          key={emoji}
                          className="flex-1 py-1"
                          onClick={() => {
                            bridge.react(message.id, emoji)
                            setMenuFor(null)
                          }}
                        >
                          {emoji}
                        </button>
                      ))}
                    </div>

                    <MenuItem
                      onClick={() => {
                        setReplyTo(message)
                        setEditing(null)
                        setInput('')
                        setMenuFor(null)
                      }}
                    >
                      Répondre
                    </MenuItem>

                    {/* Modifier et supprimer uniquement ses propres messages */}
                    {mine && !message.deleted && (
                      <>
                        <MenuItem
                          onClick={() => {
                            setEditing(message)
                            setReplyTo(null)
                            setInput(message.text)
                            setMenuFor(null)
                          }}
                        >
                          Modifier
                        </MenuItem>

                        <MenuItem
                          onClick={() => {
                            bridge.remove(message.id)
                            setMenuFor(null)
                          }}
                        >
                          Supprimer
                        </MenuItem>
                      </>
                    )}
                  </div>
                )}
              </div>
            </div>
          )
        })}

        <div ref={endRef} />
      </div>

      {/* Indicateur de réponse ou de modification */}
      {banner && (
        <div className="flex items-center bg-brand-50 text-brand-dark text-[13px] px-4 py-1.5">
          <span className="flex-1 truncate">
            {banner}
          </span>

          <button
            onClick={cancelAction}
            aria-label="Annuler"
          >
            ✕
          </button>
        </div>
      )}

      {/* Zone de saisie */}
      <footer className="flex items-center gap-2 bg-white border-t border-hairline p-3">

        <input
          ref={fileRef}
          type="file"
          className="hidden"
          onChange={(event) => {
            const file = event.target.files?.[0]

            if (file) {
              bridge.send(conv.id, '', {
                attachment: file.name,
              })
            }

            event.target.value = ''
          }}
        />

        <button
          className="text-xl px-2"
          title="Joindre un fichier"
          onClick={() => fileRef.current?.click()}
        >
          📎
        </button>

        <input
          className="flex-1 rounded-full bg-muted px-4 py-2.5 text-sm outline-none"
          placeholder={
            editing
              ? 'Modifier votre message'
              : 'Message'
          }
          value={input}
          onChange={(event) => setInput(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'Enter' && !event.shiftKey) {
              event.preventDefault()
              submit()
            }
          }}
        />

        <button
          onClick={submit}
          disabled={!input.trim()}
          className="w-11 h-11 rounded-full bg-brand hover:bg-brand-dark disabled:opacity-50 text-white"
          aria-label={
            editing ? 'Enregistrer la modification' : 'Envoyer'
          }
        >
          {editing ? '✓' : '➤'}
        </button>
      </footer>

      {/* Fenêtre de gestion des membres */}
      {showMembers && isGroup && (
        <div
          className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) {
              setShowMembers(false)
            }
          }}
        >
          <section
            role="dialog"
            aria-modal="true"
            aria-labelledby="group-members-title"
            className="w-full max-w-lg max-h-[90vh] bg-white rounded-2xl shadow-xl flex flex-col overflow-hidden"
          >
            {/* En-tête */}
            <div className="flex items-center justify-between p-5 border-b border-hairline">
              <div>
                <h3
                  id="group-members-title"
                  className="font-extrabold text-lg"
                >
                  Membres du groupe
                </h3>

                <p className="text-sm text-secondary mt-1">
                  {conv.title} · {members.length} membre(s)
                </p>
              </div>

              <button
                type="button"
                onClick={() => setShowMembers(false)}
                className="text-secondary text-xl px-2"
                aria-label="Fermer"
              >
                ×
              </button>
            </div>

            {/* Liste des membres */}
            <div className="p-5 overflow-y-auto space-y-3">

              {members.length === 0 ? (
                <p className="text-sm text-secondary text-center">
                  Aucun membre disponible.
                </p>
              ) : (
                members.map((member) => {
                  const isCurrentUser =
                    member.id === currentUserId

                  return (
                    <div
                      key={member.id}
                      className="flex items-center gap-3 p-3 rounded-xl bg-page"
                    >
                      <Avatar
                        name={member.name}
                        size={40}
                      />

                      <div className="flex-1 min-w-0">
                        <p className="font-semibold text-sm truncate">
                          {member.name}
                          {isCurrentUser ? ' (Vous)' : ''}
                        </p>

                        <p className="text-xs text-secondary truncate">
                          {member.identifier}
                        </p>
                      </div>

                      <span
                        className={`text-xs font-bold rounded-full px-2 py-1 ${
                          member.role === 'ADMIN'
                            ? 'bg-brand-50 text-brand-dark'
                            : 'bg-muted text-secondary'
                        }`}
                      >
                        {member.role}
                      </span>

                      {/* Actions réservées aux administrateurs */}
                      {isAdmin && !isCurrentUser && (
                        <div className="flex items-center gap-1">
                          <select
                            aria-label={`Rôle de ${member.name}`}
                            value={member.role}
                            disabled={memberActionLoading}
                            onChange={(event) => {
                              const newRole = event.target.value

                              if (
                                newRole === 'ADMIN' ||
                                newRole === 'MEMBER'
                              ) {
                                void handleChangeRole(
                                  member.id,
                                  newRole
                                )
                              }
                            }}
                            className="max-w-[100px] rounded-lg border border-hairline bg-white px-2 py-1 text-xs"
                          >
                            <option value="ADMIN">ADMIN</option>
                            <option value="MEMBER">MEMBER</option>
                          </select>

                          <button
                            type="button"
                            title={`Retirer ${member.name}`}
                            disabled={memberActionLoading}
                            onClick={() =>
                              void handleRemoveMember(member.id)
                            }
                            className="text-red-600 hover:bg-red-50 rounded-lg px-2 py-1 disabled:opacity-50"
                          >
                            ✕
                          </button>
                        </div>
                      )}
                    </div>
                  )
                })
              )}

              {/* Ajout de membres réservé aux administrateurs */}
              {isAdmin && (
                <div className="pt-4 border-t border-hairline space-y-3">
                  <h4 className="font-bold text-sm">
                    Ajouter des membres
                  </h4>

                  <input
                    type="search"
                    value={memberSearch}
                    onChange={(event) =>
                      setMemberSearch(event.target.value)
                    }
                    placeholder="Rechercher un utilisateur..."
                    className="w-full rounded-xl border border-hairline bg-muted px-4 py-3 text-sm outline-none focus:ring-2 focus:ring-brand"
                  />

                  <div className="border border-hairline rounded-xl overflow-y-auto max-h-48">
                    {availableUsers.length === 0 ? (
                      <p className="p-4 text-sm text-secondary text-center">
                        Aucun utilisateur disponible.
                      </p>
                    ) : (
                      availableUsers.map((candidate) => (
                        <div
                          key={candidate.id}
                          className="flex items-center gap-3 p-3 border-b last:border-b-0 border-hairline"
                        >
                          <Avatar
                            name={candidate.name}
                            size={36}
                          />

                          <div className="flex-1 min-w-0">
                            <p className="font-semibold text-sm truncate">
                              {candidate.name}
                            </p>

                            <p className="text-xs text-secondary">
                              Utilisateur #{candidate.id}
                            </p>
                          </div>

                          <button
                            type="button"
                            disabled={memberActionLoading}
                            onClick={() =>
                              void handleAddMember(candidate.id)
                            }
                            className="rounded-lg bg-brand text-white px-3 py-2 text-xs font-semibold disabled:opacity-50"
                          >
                            Ajouter
                          </button>
                        </div>
                      ))
                    )}
                  </div>
                </div>
              )}

              {!isAdmin && (
                <p className="text-xs text-secondary text-center pt-3">
                  Seuls les administrateurs peuvent gérer les membres du groupe.
                </p>
              )}
            </div>

            {/* Pied de fenêtre */}
            <div className="flex justify-end p-4 border-t border-hairline">
              <button
                type="button"
                onClick={() => setShowMembers(false)}
                className="rounded-xl bg-brand text-white px-5 py-2.5 text-sm font-semibold"
              >
                Fermer
              </button>
            </div>
          </section>
        </div>
      )}
    </div>
  )
}

/**
 * Élément réutilisable des menus.
 */
function MenuItem({
  onClick,
  children,
}: {
  onClick: () => void
  children: ReactNode
}) {
  return (
    <button
      type="button"
      className="w-full text-left px-4 py-2 hover:bg-page"
      onClick={onClick}
    >
      {children}
    </button>
  )
}
