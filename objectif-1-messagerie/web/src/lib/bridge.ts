
import { VideoBridgeMock } from './mock'
import { AccountBridgeTModeler } from './accountBridge'
import { MessagingBridgeTModeler } from './messagingBridge'
import { postBridge } from './postBridge'

import type {
  AccountBridge,
  VideoBridge,
} from './types'

/**
 * Bridge des comptes utilisateurs.
 * Les opérations de compte utilisent TModeler.
 */
export const accountBridge: AccountBridge =
  new AccountBridgeTModeler()

/**
 * Bridge de messagerie.
 * Les conversations directes utilisent TModeler.
 */
export const messagingBridge =
  new MessagingBridgeTModeler()

/**
 * Bridge des publications vidéo.
 * Le module vidéo conserve actuellement son implémentation Mock.
 */
export const videoBridge: VideoBridge =
  new VideoBridgeMock()

// Export des types partagés.
export { postBridge }

export * from './types'

// Export de l'identifiant utilisateur de démonstration
// encore utilisé par certains composants du module vidéo.
export { ME } from './mock'
