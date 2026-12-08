// Chargement du core Kotlin/Wasm (TModeler) : initialisation, exemple Note et pont Posts/PostLikes.
// Le core est construit par `npm run core:build` puis copié par `npm run sync:core` dans src/core.
// Sans lui, l'interface fonctionne quand même avec les mocks.
import { DB_NAME } from './config'
import type { Post } from './types'

type NGomaCore = {
  ngomaInit(dbName: string): boolean
  ngomaCreateNote(title: string, content: string): number
  ngomaNoteCount(cb: (count: number) => void): void
  ngomaListPosts(cb: (json: string) => void): void
  ngomaPublishPost(
    authorId: number,
    authorName: string,
    caption: string,
    mediaUrl: string,
    mediaType: string,
    cb: (json: string) => void,
  ): void
  ngomaEditPost(postId: number, authorId: number, caption: string, cb: (json: string) => void): void
  ngomaRemovePost(postId: number, authorId: number, cb: (json: string) => void): void
  ngomaTogglePostLike(postId: number, userId: number, userName: string, cb: (json: string) => void): void
}

let core: NGomaCore | null = null
const readyListeners = new Set<() => void>()

export function isTModelerReady(): boolean {
  return core !== null
}

export function onTModelerReady(listener: () => void): () => void {
  readyListeners.add(listener)
  if (core !== null) listener()
  return () => readyListeners.delete(listener)
}

export async function startTModeler(): Promise<boolean> {
  try {
    // Présent seulement après npm run sync:core : sans lui, aucune erreur, l'interface reste sur les mocks
    const load = Object.values(import.meta.glob<{ default?: unknown }>('../core/ngoma-core-web-wasm-js.mjs'))[0]
    if (!load) return false
    const mod = await load()
    const c = (mod.default ?? mod) as NGomaCore
    if (!c.ngomaInit(DB_NAME)) return false
    core = c
    readyListeners.forEach((l) => l())
    return true
  } catch {
    return false
  }
}

export function noteCount(): Promise<number | null> {
  if (!core) return Promise.resolve(null)
  return new Promise((resolve) => {
    core!.ngomaNoteCount((count) => resolve(count))
  })
}

export function createNote(title: string, content: string): boolean {
  if (!core) return false
  core.ngomaCreateNote(title, content)
  return true
}

function callPostsCore(invoke: (c: NGomaCore, cb: (json: string) => void) => void): Promise<Post[] | null> {
  if (!core) return Promise.resolve(null)
  return new Promise((resolve) => {
    invoke(core!, (raw) => {
      try {
        resolve(JSON.parse(raw) as Post[])
      } catch {
        resolve(null)
      }
    })
  })
}

export function listPostsFromCore(): Promise<Post[] | null> {
  return callPostsCore((c, cb) => c.ngomaListPosts(cb))
}

export function publishPostInCore(
  authorId: number,
  authorName: string,
  caption: string,
  mediaUrl: string,
  mediaType: string,
): Promise<Post[] | null> {
  return callPostsCore((c, cb) => c.ngomaPublishPost(authorId, authorName, caption, mediaUrl, mediaType, cb))
}

export function editPostInCore(postId: number, authorId: number, caption: string): Promise<Post[] | null> {
  return callPostsCore((c, cb) => c.ngomaEditPost(postId, authorId, caption, cb))
}

export function removePostInCore(postId: number, authorId: number): Promise<Post[] | null> {
  return callPostsCore((c, cb) => c.ngomaRemovePost(postId, authorId, cb))
}

export function togglePostLikeInCore(postId: number, userId: number, userName: string): Promise<Post[] | null> {
  return callPostsCore((c, cb) => c.ngomaTogglePostLike(postId, userId, userName, cb))
}
