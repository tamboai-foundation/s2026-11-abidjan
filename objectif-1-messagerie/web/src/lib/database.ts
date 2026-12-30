import { DB_NAME } from './config'

export type DatabaseCore = {
  ngomaDbVersion(): number
  ngomaInit(dbName: string): boolean
}

/**
 * Changer DB_VERSION crée une base neuve, mais l'ancienne reste dans le navigateur et occupe
 * une partie des 5 Mo disponibles (guide React TModeler, section 13.1, règle 3).
 * On l'efface donc avant d'ouvrir la nouvelle.
 */
export function dropOldDatabases(currentVersion: number): void {
  const family = `tmodeler__${DB_NAME}-`
  const current = `${family}${currentVersion}__`
  try {
    Object.keys(localStorage)
      .filter((key) => key.startsWith(family) && !key.startsWith(current))
      .forEach((key) => localStorage.removeItem(key))
  } catch (error) {
    console.warn('Could not remove the old local databases:', error)
  }
}

/** Ouvre la base locale. Peut être appelée plusieurs fois : le core n'ouvre la base qu'une fois. */
export function openDatabase(core: DatabaseCore): boolean {
  dropOldDatabases(core.ngomaDbVersion())
  return core.ngomaInit(DB_NAME)
}
