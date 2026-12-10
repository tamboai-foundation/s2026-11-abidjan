import { useEffect, useState } from 'react'
import { accountBridge, messagingBridge, postBridge, type User } from './lib/bridge'
import { startTModeler } from './lib/tm'
import Splash from './components/Splash'
import Auth from './components/Auth'
import Shell from './components/Shell'

type Phase = 'splash' | 'auth' | 'home'

export default function App() {
  const [phase, setPhase] = useState<Phase>('splash')
  const [user, setUser] = useState<User | null>(null)

  useEffect(() => {
    let alive = true
    ;(async () => {
      await startTModeler()
      const u = await accountBridge.restoreSession()
      if (!alive) return
      setUser(u)
      setPhase(u ? 'home' : 'auth')
    })()
    return () => {
      alive = false
    }
  }, [])

  if (phase === 'splash') return <Splash />
  if (phase === 'auth' || !user) {
    return (
      <Auth
        onDone={(u) => {
          setUser(u)
          setPhase('home')
        }}
      />
    )
  }
  return (
    <Shell
      user={user}
      onLogout={async () => {
        await accountBridge.logout()

        await Promise.all([
          messagingBridge.setCurrentUser(null),
          postBridge.setCurrentUser(null),
        ])

        setUser(null)
        setPhase('auth')
      }}
    />
  )
}
