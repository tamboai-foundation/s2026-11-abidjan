
import { useCallback, useEffect, useState } from 'react'

import {
  accountBridge,
  messagingBridge,
  postBridge,
  type User,
} from '../lib/bridge'

import Home from './Home'
import VideoFeed from './VideoFeed'
import People from './People'
import Profile from './Profile'

export type Tab =
  | 'messages'
  | 'videos'
  | 'people'
  | 'profile'

const TABS: {
  id: Tab
  label: string
  icon: string
}[] = [
  { id: 'messages', label: 'Messages', icon: '💬' },
  { id: 'videos', label: 'Vidéos', icon: '▶️' },
  { id: 'people', label: 'Personnes', icon: '👥' },
  { id: 'profile', label: 'Profil', icon: '🙂' },
]

export default function Shell({
  user,
  onLogout,
}: {
  user: User
  onLogout: () => void
}) {
  const [tab, setTab] = useState<Tab>('messages')

  // Utilisateur avec lequel ouvrir une conversation directe.
  const [openChatWith, setOpenChatWith] =
    useState<User | null>(null)

  /**
   * Initialise les conversations de l'utilisateur connecté.
   * Réinitialise les données locales de messagerie à la déconnexion.
   */
  useEffect(() => {
    let cancelled = false

    const initializeBridges = async () => {
      try {
        await messagingBridge.setCurrentUser(user.id)

        if (cancelled) return
      } catch (error) {
        if (!cancelled) {
          console.error('Messaging bridge initialization failed:', error)
        }
        return
      }

      if (cancelled) return

      try {
        await postBridge.setCurrentUser(user.id)

        if (cancelled) return
      } catch (error) {
        if (!cancelled) {
          console.error('Posts bridge initialization failed:', error)
        }
      }
    }

    void initializeBridges()

    return () => {
      cancelled = true
    }
  }, [user.id])

  /**
   * Ouvre l'onglet Messages avec l'utilisateur sélectionné.
   */
  const writeTo = useCallback((targetUser: User) => {
    setOpenChatWith(targetUser)
    setTab('messages')
  }, [])

  /**
   * Appelé lorsque Home a terminé le traitement
   * de l'ouverture de la conversation.
   */
  const handleChatOpened = useCallback(() => {
    setOpenChatWith(null)
  }, [])

  return (
    <div className="h-full flex flex-col-reverse md:flex-row bg-page">

      {/* Navigation principale */}
      <nav className="shrink-0 bg-white border-t md:border-t-0 md:border-r border-hairline flex md:flex-col items-center justify-around md:justify-start md:gap-2 md:w-[76px] md:py-4">
        {TABS.map((item) => (
          <button
            key={item.id}
            onClick={() => setTab(item.id)}
            aria-label={item.label}
            aria-current={tab === item.id ? 'page' : undefined}
            className={`flex flex-col items-center gap-0.5 px-3 py-2 text-[11px] font-semibold rounded-xl ${
              tab === item.id
                ? 'text-brand bg-brand-50'
                : 'text-secondary'
            }`}
          >
            <span className="text-xl leading-none">
              {item.icon}
            </span>
            {item.label}
          </button>
        ))}
      </nav>

      {/* Contenu principal */}
      <div className="flex-1 min-h-0 min-w-0">

        {/* Messagerie */}
        {tab === 'messages' && (
          <Home
            user={user}
            bridge={messagingBridge}
            accountBridge={accountBridge}
            onLogout={onLogout}
            openChatWith={openChatWith}
            onChatOpened={handleChatOpened}
          />
        )}

        {/* Fil vidéo */}
        {tab === 'videos' && <VideoFeed userId={user.id} />}

        {/* Liste des utilisateurs */}
        {tab === 'people' && (
          <People
            currentUser={user}
            onWrite={writeTo}
          />
        )}

        {/* Profil */}
        {tab === 'profile' && (
          <Profile
            user={user}
            onLogout={onLogout}
            onDeleted={onLogout}
          />
        )}
      </div>
    </div>
  )
}
