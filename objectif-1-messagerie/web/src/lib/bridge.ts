import { AccountBridgeTModeler } from './accountBridge'
import { ME, MessagingBridgeMock } from './mock'
import type { AccountBridge, MessagingBridge, VideoBridge } from './types'
import { VideoBridgeTModeler } from './videoBridge'

const accountCoreBridge = new AccountBridgeTModeler()

export const getCurrentUserId = (): number => accountCoreBridge.getCurrentUserId() ?? ME

// Point de bascule mock -> TModeler : compte et vidéos (Post/PostLike) utilisent le core Kotlin/Wasm.
export const accountBridge: AccountBridge = accountCoreBridge
export const messagingBridge: MessagingBridge = new MessagingBridgeMock()
export const videoBridge: VideoBridge = new VideoBridgeTModeler(
  getCurrentUserId,
  () => accountCoreBridge.user(getCurrentUserId())?.name ?? 'Utilisateur',
)

export * from './types'
export { ME } from './mock'
