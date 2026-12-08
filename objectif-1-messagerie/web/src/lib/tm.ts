import { DB_NAME } from './config'

type NGomaCore = {
  ngomaInit(dbName: string): boolean
}

let core: NGomaCore | null = null

/**
 * Charge et initialise le Core Kotlin/Wasm de NGoma.
 */
export async function startTModeler(): Promise<boolean> {
  try {
    const load = Object.values(
      import.meta.glob<{ default?: unknown }>(
        '../core/ngoma-core-web-wasm-js.mjs'
      )
    )[0]

    if (!load) {
      console.error('TModeler Core introuvable. Vérifie npm run sync:core.')
      return false
    }

    const mod = await load()
    const instance = (mod.default ?? mod) as NGomaCore

    if (!instance.ngomaInit(DB_NAME)) {
      console.error("L'initialisation de TModeler a échoué.")
      return false
    }

    core = instance
    console.info('TModeler Core initialisé avec succès.')
    return true
  } catch (error) {
    console.error('Erreur lors du chargement de TModeler :', error)
    return false
  }
}