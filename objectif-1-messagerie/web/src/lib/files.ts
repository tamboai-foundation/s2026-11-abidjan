import { mediaIsUsedInCore } from './tm'

export type FileAttachment = {
  name: string
  /** Référence du fichier (« media:… ») ; mediaObjectUrl() la transforme en adresse affichable. */
  url: string
  type: string
  size: number
}

// Les fichiers vont dans IndexedDB, la base du navigateur prévue pour les contenus volumineux.
// La base TModeler n'en garde que le chemin, dans Media.file : « media: » + un identifiant unique.
const MEDIA_DB = 'ngoma_media'
const STORE = 'files'
const PREFIX = 'media:'

let database: Promise<IDBDatabase> | null = null
const objectUrls = new Map<string, Promise<string | null>>()

function openMediaDatabase(): Promise<IDBDatabase> {
  database ??= new Promise<IDBDatabase>((resolve, reject) => {
    const request = indexedDB.open(MEDIA_DB, 1)
    request.onupgradeneeded = () => request.result.createObjectStore(STORE)
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error ?? new Error('MEDIA_DATABASE_FAILED'))
  }).catch((error) => {
    database = null
    throw error
  })
  return database
}

async function withStore<T>(
  mode: IDBTransactionMode,
  action: (store: IDBObjectStore) => IDBRequest<T>,
): Promise<T> {
  const db = await openMediaDatabase()
  return new Promise<T>((resolve, reject) => {
    const transaction = db.transaction(STORE, mode)
    const request = action(transaction.objectStore(STORE))
    // On attend la fin de la transaction : à ce moment-là, l'écriture est faite.
    transaction.oncomplete = () => resolve(request.result)
    transaction.onerror = () => reject(transaction.error ?? new Error('MEDIA_STORAGE_FAILED'))
    transaction.onabort = () => reject(transaction.error ?? new Error('MEDIA_STORAGE_FAILED'))
  })
}

/** Range le fichier tel quel et renvoie sa référence, la seule chose que la base TModeler enregistre. */
export async function saveMedia(file: Blob): Promise<string> {
  const reference = `${PREFIX}${crypto.randomUUID()}`
  await withStore('readwrite', (store) => store.put(file, reference))
  return reference
}

/** Adresse temporaire pour afficher le fichier ; null s'il n'est pas dans ce navigateur. */
export function mediaObjectUrl(reference: string): Promise<string | null> {
  // Les ponts de démonstration (mock.ts) donnent déjà une adresse affichable.
  if (!reference.startsWith(PREFIX)) return Promise.resolve(reference || null)

  let url = objectUrls.get(reference)
  if (!url) {
    url = withStore<Blob | undefined>('readonly', (store) => store.get(reference)).then((file) =>
      file ? URL.createObjectURL(file) : null,
    )
    objectUrls.set(reference, url)
    url.then(
      (value) => value ?? objectUrls.delete(reference),
      () => objectUrls.delete(reference),
    )
  }
  return url
}

/** Supprime le fichier, sauf si une autre publication ou un autre message le montre encore. */
export async function deleteUnusedMedia(reference: string): Promise<void> {
  if (!reference.startsWith(PREFIX)) return
  if ((await mediaIsUsedInCore(reference)) !== false) return
  const url = objectUrls.get(reference)
  objectUrls.delete(reference)
  await withStore('readwrite', (store) => store.delete(reference))
  const value = await url?.catch(() => null)
  if (value) URL.revokeObjectURL(value)
}
