// Chargement du core Kotlin/Wasm (TModeler) et adaptateurs Promise pour les callbacks Kotlin.
// Le core est construit par `npm run core:build` puis copié par `npm run sync:core` dans src/core.
import { openDatabase } from './database'
import type { Conversation, ConversationMember, Message, Post, PostComment } from './types'

type NGomaCore = {
  ngomaDbVersion(): number
  ngomaInit(dbName: string): boolean
  ngomaListPosts(cb: (json: string) => void): void
  ngomaPublishPost(caption: string, mediaUrl: string, mediaType: string, cb: (json: string) => void): void
  ngomaEditPost(postId: number, caption: string, cb: (json: string) => void): void
  ngomaRemovePost(postId: number, cb: (json: string) => void): void
  ngomaTogglePostLike(postId: number, cb: (json: string) => void): void
  ngomaMediaIsUsed(path: string, cb: (json: string) => void): void
  ngomaCommentList(postId: number, cb: (json: string) => void): void
  ngomaCommentAdd(postId: number, text: string, parentId: number, cb: (json: string) => void): void
  ngomaCommentEdit(commentId: number, text: string, cb: (json: string) => void): void
  ngomaCommentDelete(commentId: number, cb: (json: string) => void): void
  ngomaCommentToggleLike(commentId: number, cb: (json: string) => void): void
  ngomaMessagingListConversations(cb: (json: string) => void): void
  ngomaMessagingListMessages(conversationId: number, cb: (json: string) => void): void
  ngomaMessagingCreateConversation(title: string, participantId: number, cb: (json: string) => void): void
  ngomaMessagingSendMessage(
    conversationId: number,
    text: string,
    replyToId: number,
    attachmentName: string,
    attachmentUrl: string,
    attachmentType: string,
    attachmentSize: number,
    cb: (json: string) => void,
  ): void
  ngomaMessagingEditMessage(messageId: number, text: string, cb: (json: string) => void): void
  ngomaMessagingDeleteMessage(messageId: number, cb: (json: string) => void): void
  ngomaMessagingReact(messageId: number, emoji: string, cb: (json: string) => void): void
  ngomaMessagingMarkRead(conversationId: number, cb: (json: string) => void): void
  ngomaMessagingUpdatePreference(
    conversationId: number,
    preference: string,
    value: boolean,
    cb: (json: string) => void,
  ): void
  ngomaMessagingListMembers(conversationId: number, cb: (json: string) => void): void
  ngomaMessagingAddMember(conversationId: number, userId: number, cb: (json: string) => void): void
  ngomaMessagingRemoveMember(conversationId: number, userId: number, cb: (json: string) => void): void
  ngomaMessagingLeaveConversation(conversationId: number, cb: (json: string) => void): void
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
    // Le bundle est ajouté par `npm run sync:core`.
    const load = Object.values(import.meta.glob<{ default?: unknown }>('../core/ngoma-core-web-wasm-js.mjs'))[0]
    if (!load) return false
    const mod = await load()
    const c = (mod.default ?? mod) as NGomaCore
    if (!openDatabase(c)) return false
    core = c
    readyListeners.forEach((l) => l())
    return true
  } catch {
    return false
  }
}

function callJsonCore<T>(invoke: (c: NGomaCore, cb: (json: string) => void) => void): Promise<T | null> {
  if (!core) return Promise.resolve(null)
  return new Promise((resolve) => {
    invoke(core!, (raw) => {
      try {
        const value = JSON.parse(raw) as T | { error?: unknown }
        if (
          value &&
          typeof value === 'object' &&
          'error' in value &&
          typeof value.error === 'string'
        ) {
          throw new Error(value.error)
        }
        resolve(value as T)
      } catch {
        resolve(null)
      }
    })
  })
}

export function listPostsFromCore(): Promise<Post[] | null> {
  return callJsonCore<Post[]>((c, cb) => c.ngomaListPosts(cb))
}

export function publishPostInCore(
  caption: string,
  mediaUrl: string,
  mediaType: string,
): Promise<Post[] | null> {
  return callJsonCore<Post[]>((c, cb) => c.ngomaPublishPost(caption, mediaUrl, mediaType, cb))
}

export function editPostInCore(postId: number, caption: string): Promise<Post[] | null> {
  return callJsonCore<Post[]>((c, cb) => c.ngomaEditPost(postId, caption, cb))
}

export function removePostInCore(postId: number): Promise<Post[] | null> {
  return callJsonCore<Post[]>((c, cb) => c.ngomaRemovePost(postId, cb))
}

export function togglePostLikeInCore(postId: number): Promise<Post[] | null> {
  return callJsonCore<Post[]>((c, cb) => c.ngomaTogglePostLike(postId, cb))
}

/** false : plus aucune publication ni aucun message ne montre ce fichier ; null : le core n'a pas répondu. */
export function mediaIsUsedInCore(path: string): Promise<boolean | null> {
  return callJsonCore<boolean>((c, cb) => c.ngomaMediaIsUsed(path, cb))
}

export function listCommentsFromCore(postId: number): Promise<PostComment[] | null> {
  return callJsonCore<PostComment[]>((c, cb) => c.ngomaCommentList(postId, cb))
}

export function addCommentInCore(
  postId: number,
  text: string,
  parentId = 0,
): Promise<PostComment[] | null> {
  return callJsonCore<PostComment[]>((c, cb) => c.ngomaCommentAdd(postId, text, parentId, cb))
}

export function editCommentInCore(commentId: number, text: string): Promise<PostComment[] | null> {
  return callJsonCore<PostComment[]>((c, cb) => c.ngomaCommentEdit(commentId, text, cb))
}

export function deleteCommentInCore(commentId: number): Promise<PostComment[] | null> {
  return callJsonCore<PostComment[]>((c, cb) => c.ngomaCommentDelete(commentId, cb))
}

export function toggleCommentLikeInCore(commentId: number): Promise<PostComment[] | null> {
  return callJsonCore<PostComment[]>((c, cb) => c.ngomaCommentToggleLike(commentId, cb))
}

export function listConversationsFromCore(): Promise<Conversation[] | null> {
  return callJsonCore<Conversation[]>((c, cb) => c.ngomaMessagingListConversations(cb))
}

export function listMessagesFromCore(conversationId: number): Promise<Message[] | null> {
  return callJsonCore<Message[]>((c, cb) => c.ngomaMessagingListMessages(conversationId, cb))
}

export function createConversationInCore(
  title: string,
  participantId?: number,
): Promise<number | null> {
  return callJsonCore<number>((c, cb) =>
    c.ngomaMessagingCreateConversation(title, participantId ?? 0, cb),
  )
}

export function sendMessageInCore(
  conversationId: number,
  text: string,
  options?: { replyToId?: number; attachment?: { name: string; url: string; type: string; size: number } },
): Promise<Message[] | null> {
  return callJsonCore<Message[]>((c, cb) =>
    c.ngomaMessagingSendMessage(
      conversationId,
      text,
      options?.replyToId ?? 0,
      options?.attachment?.name ?? '',
      options?.attachment?.url ?? '',
      options?.attachment?.type ?? '',
      options?.attachment?.size ?? 0,
      cb,
    ),
  )
}

export function editMessageInCore(messageId: number, text: string): Promise<Message[] | null> {
  return callJsonCore<Message[]>((c, cb) => c.ngomaMessagingEditMessage(messageId, text, cb))
}

export function deleteMessageInCore(messageId: number): Promise<Message[] | null> {
  return callJsonCore<Message[]>((c, cb) => c.ngomaMessagingDeleteMessage(messageId, cb))
}

export function reactToMessageInCore(messageId: number, emoji: string): Promise<Message[] | null> {
  return callJsonCore<Message[]>((c, cb) => c.ngomaMessagingReact(messageId, emoji, cb))
}

export function markConversationReadInCore(conversationId: number): Promise<Conversation[] | null> {
  return callJsonCore<Conversation[]>((c, cb) => c.ngomaMessagingMarkRead(conversationId, cb))
}

export type ConversationPreference = 'pinned' | 'muted' | 'archived'

export function updateConversationPreferenceInCore(
  conversationId: number,
  preference: ConversationPreference,
  value: boolean,
): Promise<Conversation[] | null> {
  return callJsonCore<Conversation[]>((c, cb) =>
    c.ngomaMessagingUpdatePreference(conversationId, preference, value, cb),
  )
}

export function listMembersFromCore(conversationId: number): Promise<ConversationMember[] | null> {
  return callJsonCore<ConversationMember[]>((c, cb) => c.ngomaMessagingListMembers(conversationId, cb))
}

export function addMemberInCore(conversationId: number, userId: number): Promise<ConversationMember[] | null> {
  return callJsonCore<ConversationMember[]>((c, cb) => c.ngomaMessagingAddMember(conversationId, userId, cb))
}

export function removeMemberInCore(conversationId: number, userId: number): Promise<ConversationMember[] | null> {
  return callJsonCore<ConversationMember[]>((c, cb) => c.ngomaMessagingRemoveMember(conversationId, userId, cb))
}

export function leaveConversationInCore(conversationId: number): Promise<Conversation[] | null> {
  return callJsonCore<Conversation[]>((c, cb) => c.ngomaMessagingLeaveConversation(conversationId, cb))
}
