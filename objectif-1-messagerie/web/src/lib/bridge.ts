import { AccountBridgeTModeler } from './accountBridge'
import type { AccountBridge, MessagingBridge, VideoBridge } from './types'
import { MessagingBridgeTModeler } from './messagingBridge'
import { VideoBridgeTModeler } from './videoBridge'

const accountCoreBridge = new AccountBridgeTModeler()

export const getCurrentUserId = (): number | null => accountCoreBridge.getCurrentUserId()

// Les trois modules utilisent les contrôleurs TModeler exposés par le core Kotlin/Wasm.
export const accountBridge: AccountBridge = accountCoreBridge
export const messagingBridge: MessagingBridge = new MessagingBridgeTModeler(accountCoreBridge)
export const videoBridge: VideoBridge = new VideoBridgeTModeler(getCurrentUserId)

export * from './types'
