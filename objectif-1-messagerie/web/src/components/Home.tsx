
import { useEffect, useMemo, useState } from 'react'

import type {
  AccountBridge,
  Conversation,
  Message,
  MessagingBridge,
  User,
} from '../lib/bridge'

import ConversationView from './ConversationView'

const FILTERS = [
  'Toutes',
  'Non lues',
  'Épinglées',
  'Archivées',
] as const

type Filter = (typeof FILTERS)[number]

/**
 * Hook permettant de lire les données d'un Bridge
 * et de mettre à jour le composant lorsqu'il émet un changement.
 */
export function useBridge<T>(
  bridge: {
    subscribe(listener: () => void): () => void
  },
  read: () => T
): T {
  const [, setVersion] = useState(0)

  useEffect(() => {
    return bridge.subscribe(() => {
      setVersion((version) => version + 1)
    })
  }, [bridge])

  return read()
}

/**
 * Formate une heure au format français.
 */
export const hour = (time: number) =>
  new Date(time).toLocaleTimeString('fr-FR', {
    hour: '2-digit',
    minute: '2-digit',
  })

/**
 * Avatar réutilisable.
 */
export function Avatar({
  name,
  size = 44,
}: {
  name: string
  size?: number
}) {
  return (
    <div
      className="rounded-full bg-brand-100 text-brand-dark font-bold flex items-center justify-center shrink-0"
      style={{
        width: size,
        height: size,
        fontSize: size / 2.4,
      }}
    >
      {name.trim().slice(0, 1).toUpperCase() || '?'}
    </div>
  )
}

/**
 * Page principale de messagerie.
 */
export default function Home({
  user,
  bridge,
  accountBridge,
  onLogout,
  openChatWith,
  onChatOpened,
}: {
  user: User
  bridge: MessagingBridge
  accountBridge: AccountBridge
  onLogout: () => void
  openChatWith?: User | null
  onChatOpened?: () => void
}) {
  // Liste des conversations de l'utilisateur connecté.
  const convs = useBridge(bridge, () =>
    bridge.conversations()
  )

  // Aucune conversation n'est sélectionnée au démarrage.
  const [selected, setSelected] = useState<number | null>(null)

  const [query, setQuery] = useState('')
  const [filter, setFilter] = useState<Filter>('Toutes')

  // État de la fenêtre de création de groupe.
  const [showCreateGroup, setShowCreateGroup] = useState(false)
  const [groupName, setGroupName] = useState('')
  const [memberSearch, setMemberSearch] = useState('')
  const [selectedMembers, setSelectedMembers] = useState<number[]>([])
  const [creatingGroup, setCreatingGroup] = useState(false)

  /**
   * Recherche des utilisateurs disponibles.
   * L'utilisateur connecté est exclu des résultats.
   */
  const availableUsers = useMemo(() => {
    const search = memberSearch.trim().toLowerCase()

    return accountBridge
      .users(search)
      .filter((candidate) => candidate.id !== user.id)
      .filter((candidate) => {
        if (!search) {
          return true
        }

        return (
          candidate.name.toLowerCase().includes(search) ||
          candidate.id.toString().includes(search)
        )
      })
  }, [accountBridge, memberSearch, user.id])

  /**
   * Filtrage des conversations.
   */
  const shown = convs
    .filter((conversation) => {
      if (filter === 'Archivées') {
        return conversation.archived
      }

      if (conversation.archived) {
        return false
      }

      if (filter === 'Non lues') {
        return conversation.unread > 0
      }

      if (filter === 'Épinglées') {
        return conversation.pinned
      }

      return true
    })
    .filter((conversation) =>
      conversation.title
        .toLowerCase()
        .includes(query.toLowerCase())
    )
    .sort(
      (a, b) =>
        Number(b.pinned) - Number(a.pinned)
    )

  // Conversation actuellement sélectionnée.
  const current = convs.find(
    (conversation) => conversation.id === selected
  )

  /**
   * Ouvre une conversation directe depuis la page People.
   *
   * La conversation existante est réutilisée.
   * Sinon, TModeler en crée une nouvelle.
   */
  useEffect(() => {
    if (!openChatWith) {
      return
    }

    let cancelled = false

    const openConversation = async () => {
      try {
        if (!bridge.openDirectConversation) {
          throw new Error(
            'DIRECT_CONVERSATION_NOT_SUPPORTED'
          )
        }

        const conversationId =
          await bridge.openDirectConversation(openChatWith.id)

        if (cancelled) {
          return
        }

        setSelected(conversationId)
        onChatOpened?.()
      } catch (error) {
        if (cancelled) {
          return
        }

        console.error(
          'Unable to open direct conversation:',
          error
        )

        window.alert(
          "Impossible d'ouvrir cette conversation. Vérifiez votre connexion et réessayez."
        )

        onChatOpened?.()
      }
    }

    void openConversation()

    return () => {
      cancelled = true
    }
  }, [openChatWith, bridge, onChatOpened])

  /**
   * Ajoute ou retire un utilisateur de la sélection.
   */
  const toggleMember = (memberId: number) => {
    setSelectedMembers((previous) =>
      previous.includes(memberId)
        ? previous.filter((id) => id !== memberId)
        : [...previous, memberId]
    )
  }

  /**
   * Réinitialise la fenêtre de création de groupe.
   */
  const closeCreateGroup = () => {
    if (creatingGroup) {
      return
    }

    setShowCreateGroup(false)
    setGroupName('')
    setMemberSearch('')
    setSelectedMembers([])
  }

  /**
   * Crée une nouvelle conversation de groupe.
   *
   * Le bridge Kotlin attribue le rôle ADMIN au créateur
   * et MEMBER aux utilisateurs invités.
   */
  const handleCreateGroup = async () => {
    const title = groupName.trim()

    if (!title) {
      window.alert('Veuillez saisir le nom du groupe.')
      return
    }

    if (title.length > 80) {
      window.alert(
        'Le nom du groupe ne doit pas dépasser 80 caractères.'
      )
      return
    }

    if (selectedMembers.length === 0) {
      window.alert(
        'Veuillez sélectionner au moins un membre pour créer le groupe.'
      )
      return
    }

    if (!bridge.createGroupConversation) {
      window.alert(
        "La création de groupes n'est pas encore disponible dans le bridge."
      )
      return
    }

    setCreatingGroup(true)

    try {
      const conversationId =
        await bridge.createGroupConversation(
          title,
          selectedMembers
        )

      setSelected(conversationId)

      setShowCreateGroup(false)
      setGroupName('')
      setMemberSearch('')
      setSelectedMembers([])
    } catch (error) {
      console.error(
        'Group creation failed:',
        error
      )

      window.alert(
        error instanceof Error
          ? `Impossible de créer le groupe : ${error.message}`
          : 'Une erreur est survenue pendant la création du groupe.'
      )
    } finally {
      setCreatingGroup(false)
    }
  }

  return (
    <div className="h-full flex bg-page">

      {/* Liste des conversations */}
      <aside className="w-[360px] shrink-0 bg-white border-r border-hairline flex flex-col">

        {/* En-tête */}
        <div className="flex items-center gap-3 p-4">
          <Avatar name={user.name} size={36} />

          <h2 className="font-extrabold text-xl flex-1">
            Messages
          </h2>

          <button
            type="button"
            onClick={() => setShowCreateGroup(true)}
            className="bg-transparent border-0 shadow-none text-red-600 text-sm font-semibold hover:text-red-700 transition"
            title="Créer un groupe"
          >
            + Nouveau
          </button>

          <button
            type="button"
            className="text-sm text-secondary"
            onClick={onLogout}
          >
            Quitter
          </button>
        </div>

        {/* Recherche */}
        <div className="px-3">
          <input
            className="w-full rounded-xl bg-muted px-4 py-2.5 text-sm outline-none"
            placeholder="Rechercher une conversation"
            value={query}
            onChange={(event) =>
              setQuery(event.target.value)
            }
          />
        </div>

        {/* Filtres */}
        <div className="flex gap-2 p-3 overflow-x-auto">
          {FILTERS.map((item) => (
            <button
              key={item}
              onClick={() => setFilter(item)}
              className={`whitespace-nowrap rounded-full px-3 py-1.5 text-[13px] font-medium ${
                item === filter
                  ? 'bg-brand text-white'
                  : 'bg-muted text-secondary'
              }`}
            >
              {item}
            </button>
          ))}
        </div>

        {/* Liste des résultats */}
        <div className="flex-1 overflow-y-auto border-t border-hairline">

          {shown.length === 0 ? (
            <div className="p-5 text-center">
              <p className="text-sm text-secondary">
                {query
                  ? 'Aucune conversation trouvée.'
                  : 'Aucune conversation pour le moment.'}
              </p>

              <p className="text-xs text-secondary mt-2">
                Rendez-vous dans l'onglet Personnes pour
                commencer une nouvelle discussion ou utilisez
                le bouton + Nouveau pour créer un groupe.
              </p>
            </div>
          ) : (
            shown.map((conversation) => (
              <Row
                key={conversation.id}
                c={conversation}
                last={bridge.lastMessage(conversation.id)}
                active={conversation.id === selected}
                onClick={() => setSelected(conversation.id)}
              />
            ))
          )}
        </div>
      </aside>

      {/* Zone de conversation */}
      <main className="flex-1 min-w-0">
        {current ? (
          <ConversationView
            key={current.id}
            conv={current}
            bridge={bridge}
            accountBridge={accountBridge}
            currentUserId={user.id}
          />
        ) : (
          <div className="h-full flex flex-col items-center justify-center text-secondary">
            <p className="text-3xl font-extrabold text-brand">
              NGoma
            </p>

            <p className="mt-2">
              Sélectionnez une conversation
            </p>

            <p className="text-sm mt-1">
              Ou choisissez une personne pour lui écrire.
            </p>
          </div>
        )}
      </main>

      {/* Fenêtre de création de groupe */}
      {showCreateGroup && (
        <div
          className="fixed inset-0 z-50 bg-black/40 flex items-center justify-center p-4"
          onMouseDown={(event) => {
            if (event.target === event.currentTarget) {
              closeCreateGroup()
            }
          }}
        >
          <section
            role="dialog"
            aria-modal="true"
            aria-labelledby="create-group-title"
            className="w-full max-w-lg max-h-[90vh] overflow-hidden rounded-2xl bg-white shadow-xl flex flex-col"
          >
            {/* En-tête de la fenêtre */}
            <div className="flex items-center justify-between p-5 border-b border-hairline">
              <div>
                <h3
                  id="create-group-title"
                  className="font-extrabold text-lg"
                >
                  Créer un groupe
                </h3>

                <p className="text-sm text-secondary mt-1">
                  Donnez un nom au groupe et ajoutez des membres.
                </p>
              </div>

              <button
                type="button"
                onClick={closeCreateGroup}
                disabled={creatingGroup}
                className="text-secondary text-xl px-2 disabled:opacity-50"
                aria-label="Fermer"
              >
                ×
              </button>
            </div>

            {/* Contenu */}
            <div className="p-5 space-y-4 overflow-y-auto">

              {/* Nom du groupe */}
              <div>
                <label
                  htmlFor="group-name"
                  className="block text-sm font-semibold mb-2"
                >
                  Nom du groupe
                </label>

                <input
                  id="group-name"
                  type="text"
                  maxLength={80}
                  autoFocus
                  placeholder="Ex. Équipe de projet"
                  value={groupName}
                  onChange={(event) =>
                    setGroupName(event.target.value)
                  }
                  className="w-full rounded-xl border border-hairline bg-muted px-4 py-3 text-sm outline-none focus:ring-2 focus:ring-brand"
                />

                <p className="text-xs text-secondary mt-1 text-right">
                  {groupName.length}/80
                </p>
              </div>

              {/* Recherche des membres */}
              <div>
                <label
                  htmlFor="member-search"
                  className="block text-sm font-semibold mb-2"
                >
                  Ajouter des membres
                </label>

                <input
                  id="member-search"
                  type="search"
                  placeholder="Rechercher un utilisateur..."
                  value={memberSearch}
                  onChange={(event) =>
                    setMemberSearch(event.target.value)
                  }
                  className="w-full rounded-xl border border-hairline bg-muted px-4 py-3 text-sm outline-none focus:ring-2 focus:ring-brand"
                />
              </div>

              {/* Nombre de membres sélectionnés */}
              <div className="flex items-center justify-between">
                <span className="text-sm font-semibold">
                  Utilisateurs disponibles
                </span>

                <span className="text-xs text-brand font-semibold">
                  {selectedMembers.length} sélectionné(s)
                </span>
              </div>

              {/* Résultats */}
              <div className="border border-hairline rounded-xl overflow-y-auto max-h-64">

                {availableUsers.length === 0 ? (
                  <p className="p-4 text-sm text-secondary text-center">
                    Aucun utilisateur trouvé.
                  </p>
                ) : (
                  availableUsers.map((candidate) => {
                    const checked =
                      selectedMembers.includes(candidate.id)

                    return (
                      <label
                        key={candidate.id}
                        className="flex items-center gap-3 p-3 border-b last:border-b-0 border-hairline hover:bg-page cursor-pointer"
                      >
                        <input
                          type="checkbox"
                          checked={checked}
                          onChange={() =>
                            toggleMember(candidate.id)
                          }
                          className="h-4 w-4 accent-brand"
                        />

                        <Avatar
                          name={candidate.name}
                          size={36}
                        />

                        <div className="flex-1 min-w-0">
                          <p className="font-semibold text-sm truncate">
                            {candidate.name}
                          </p>

                          <p className="text-xs text-secondary truncate">
                            Utilisateur #{candidate.id}
                          </p>
                        </div>

                        {checked && (
                          <span className="text-brand font-bold">
                            ✓
                          </span>
                        )}
                      </label>
                    )
                  })
                )}
              </div>

              <p className="text-xs text-secondary">
                Vous serez automatiquement administrateur du groupe.
                Les utilisateurs invités auront le rôle de membre.
              </p>
            </div>

            {/* Actions */}
            <div className="flex justify-end gap-3 p-5 border-t border-hairline">
              <button
                type="button"
                onClick={closeCreateGroup}
                disabled={creatingGroup}
                className="rounded-xl px-4 py-2.5 text-sm font-semibold bg-muted text-secondary disabled:opacity-50"
              >
                Annuler
              </button>

              <button
                type="button"
                onClick={() => void handleCreateGroup()}
                disabled={
                  creatingGroup ||
                  !groupName.trim() ||
                  selectedMembers.length === 0
                }
                className="rounded-xl px-5 py-2.5 text-sm font-semibold bg-brand text-white disabled:opacity-50 disabled:cursor-not-allowed"
              >
                {creatingGroup
                  ? 'Création...'
                  : 'Créer le groupe'}
              </button>
            </div>
          </section>
        </div>
      )}
    </div>
  )
}

/**
 * Élément individuel de la liste des conversations.
 */
function Row({
  c,
  last,
  active,
  onClick,
}: {
  c: Conversation
  last?: Message
  active: boolean
  onClick: () => void
}) {
  /**
   * Prévisualisation du dernier message.
   *
   * Un message supprimé doit afficher "Message supprimé"
   * et non "Pièce jointe".
   */
  const preview = !last
    ? 'Aucun message'
    : last.deleted
      ? 'Message supprimé'
      : last.text || 'Pièce jointe'

  const isGroup = c.type === 'GROUP'

  return (
    <button
      onClick={onClick}
      className={`w-full flex items-center gap-3 px-4 py-3 text-left border-b border-hairline ${
        active ? 'bg-brand-50' : 'hover:bg-page'
      }`}
    >
      <div className="relative">
        <Avatar name={c.title} />

        {isGroup && (
          <span
            className="absolute -bottom-1 -right-1 bg-white rounded-full text-xs"
            title="Groupe"
          >
            👥
          </span>
        )}
      </div>

      <div className="flex-1 min-w-0">
        <div className="flex items-center">
          <span className="font-semibold truncate flex-1">
            {c.pinned ? '📌 ' : ''}
            {c.title}
          </span>

          {last && (
            <span className="text-xs text-secondary/70">
              {hour(last.time)}
            </span>
          )}
        </div>

        <p
          className={`text-[13px] text-secondary truncate ${
            last?.deleted ? 'italic opacity-70' : ''
          }`}
        >
          {preview}
        </p>
      </div>

      {c.muted && (
        <span title="Conversation en sourdine">
          🔕
        </span>
      )}

      {c.unread > 0 && (
        <span className="bg-brand text-white text-xs font-bold rounded-full px-2 py-0.5">
          {c.unread}
        </span>
      )}
    </button>
  )
}
