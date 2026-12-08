import { AccountBridgeMock, MessagingBridgeMock } from './mock'
import type { AccountBridge, MessagingBridge, VideoBridge } from './types'
import { VideoBridgeTModeler } from './videoBridge'

// Point de bascule mock -> TModeler : remplacer ces trois instances par des implémentations qui appellent le core Kotlin/Wasm.
export const accountBridge: AccountBridge = new AccountBridgeMock()
export const messagingBridge: MessagingBridge = new MessagingBridgeMock()
export const videoBridge: VideoBridge = new VideoBridgeTModeler()

export * from './types'
export { ME } from './mock'
