
import { useState } from 'react'
import {
  accountBridge,
  videoBridge,
  type User,
} from '../lib/bridge'
import { Avatar, useBridge } from './Home'
import { PostMiniature } from './VideoFeed'

/**
 * Gestion des utilisateurs :
 * - Afficher les utilisateurs
 * - Rechercher un utilisateur
 * - Consulter un profil
 * - Ouvrir une conversation directe ou personnelle
 */
export default function People({
  currentUser,
  onWrite,
}: {
  currentUser: User
  onWrite: (user: User) => void
}) {
  const [query, setQuery] = useState('')
  const [selected, setSelected] = useState<number | null>(null)

  // Liste des utilisateurs correspondant à la recherche.
  const users = useBridge(accountBridge, () =>
    accountBridge.users(query)
  )

  // Utilisateur sélectionné.
  const current =
    selected !== null
      ? accountBridge.user(selected)
      : undefined

  return (
    <div className="h-full flex">
      {/* Liste des utilisateurs */}
      <aside
        className={`${
          current ? 'hidden md:flex' : 'flex'
        } w-full md:w-[360px] shrink-0 bg-white border-r border-hairline flex-col`}
      >
        <div className="p-4">
          <h2 className="font-extrabold text-xl mb-3">
            Personnes
          </h2>

          <input
            className="w-full rounded-xl bg-muted px-4 py-2.5 text-sm outline-none"
            placeholder="Rechercher un utilisateur"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
          />

          <p className="text-xs text-secondary mt-2">
            {users.length} utilisateur
            {users.length > 1 ? 's' : ''}
          </p>
        </div>

        <div className="flex-1 overflow-y-auto border-t border-hairline">
          {users.length === 0 && (
            <p className="p-4 text-sm text-secondary">
              Aucun utilisateur ne correspond.
            </p>
          )}

          {users.map((person) => (
            <button
              key={person.id}
              onClick={() => setSelected(person.id)}
              className={`w-full flex items-center gap-3 px-4 py-3 text-left border-b border-hairline ${
                person.id === selected
                  ? 'bg-brand-50'
                  : 'hover:bg-page'
              }`}
            >
              <Avatar name={person.name} />

              <div className="min-w-0">
                <p className="font-semibold truncate">
                  {person.name}
                  {person.id === currentUser.id
                    ? ' (vous)'
                    : ''}
                </p>

                <p className="text-[13px] text-secondary truncate">
                  {person.bio || 'Pas de description'}
                </p>
              </div>
            </button>
          ))}
        </div>
      </aside>

      {/* Détails du profil sélectionné */}
      <main
        className={`${
          current ? 'flex' : 'hidden md:flex'
        } flex-1 min-w-0 flex-col`}
      >
        {current ? (
          <UserDetail
            user={current}
            onBack={() => setSelected(null)}
            onWrite={onWrite}
          />
        ) : (
          <div className="h-full flex items-center justify-center text-secondary">
            Sélectionnez une personne
          </div>
        )}
      </main>
    </div>
  )
}

/**
 * Détails du profil d'un utilisateur.
 */
function UserDetail({
  user,
  onBack,
  onWrite,
}: {
  user: User
  onBack: () => void
  onWrite: (user: User) => void
}) {
  // Publications de l'utilisateur sélectionné.
  const posts = useBridge(videoBridge, () =>
    videoBridge.userPosts(user.id)
  )

  return (
    <div className="h-full overflow-y-auto">
      {/* Informations du profil */}
      <div className="bg-white border-b border-hairline p-6 flex flex-col items-center gap-2 relative">
        <button
          className="md:hidden absolute left-4 top-4 text-sm text-brand font-semibold"
          onClick={onBack}
        >
          ← Retour
        </button>

        <Avatar name={user.name} size={84} />

        <h2 className="text-2xl font-extrabold">
          {user.name}
        </h2>

        <p className="text-secondary text-sm text-center max-w-md">
          {user.bio || 'Pas de description'}
        </p>

        {user.joinedAt && (
          <p className="text-xs text-secondary/70">
            Membre depuis le{' '}
            {new Date(user.joinedAt).toLocaleDateString('fr-FR')}
          </p>
        )}

        {/* Conversation personnelle ou conversation directe */}
        <button
          className="mt-2 rounded-xl bg-brand hover:bg-brand-dark text-white font-semibold px-5 py-2.5"
          onClick={() => onWrite(user)}
        >
          Écrire un message
        </button>
      </div>

      {/* Publications vidéo */}
      <div className="p-4">
        <h3 className="font-bold mb-3">
          Vidéos ({posts.length})
        </h3>

        {posts.length === 0 ? (
          <p className="text-sm text-secondary">
            Aucune vidéo publiée.
          </p>
        ) : (
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-3">
            {posts.map((post) => (
              <PostMiniature
                key={post.id}
                post={post}
              />
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
