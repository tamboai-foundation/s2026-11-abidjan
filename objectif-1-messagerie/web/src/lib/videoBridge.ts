import { ME, VideoBridgeMock } from './mock'
import {
  editPostInCore,
  isTModelerReady,
  listPostsFromCore,
  onTModelerReady,
  publishPostInCore,
  removePostInCore,
  togglePostLikeInCore,
} from './tm'
import type { Post, PostComment, VideoBridge } from './types'

/**
 * Pont VideoBridge connecté au core Kotlin/Wasm (TModeler) pour Post et PostLike.
 * Tant que le module Commentaires (Ange) reste en mock, les opérations de commentaires
 * délèguent au mock local ; si le core Wasm n'est pas chargé, tout retombe sur le mock.
 */
export class VideoBridgeTModeler implements VideoBridge {
  private listeners = new Set<() => void>()
  private fallback = new VideoBridgeMock()
  private postsCache: Post[] = []
  private coreActive = false
  private getUserId: () => number
  private getUserName: () => string

  constructor(
    getUserId: () => number = () => ME,
    getUserName: () => string = () => 'Moi',
  ) {
    this.getUserId = getUserId
    this.getUserName = getUserName
    this.fallback.subscribe(() => this.emit())
    onTModelerReady(() => {
      this.coreActive = true
      void this.refreshPosts()
    })
  }

  private emit() {
    this.listeners.forEach((l) => l())
  }

  private async refreshPosts() {
    const list = await listPostsFromCore()
    if (list !== null) {
      this.postsCache = list
      this.emit()
    }
  }

  private applyPosts(list: Post[] | null) {
    if (list === null) return
    this.postsCache = list
    this.emit()
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  posts(): Post[] {
    if (!this.coreActive && !isTModelerReady()) {
      return this.fallback.posts()
    }
    return this.postsCache
  }

  userPosts(userId: number): Post[] {
    return this.posts().filter((p) => p.authorId === userId)
  }

  publish(input: { caption: string; file?: File }): Post {
    if (!this.coreActive && !isTModelerReady()) {
      return this.fallback.publish(input)
    }
    const mediaUrl = input.file ? URL.createObjectURL(input.file) : ''
    const mediaType = input.file ? (input.file.type.startsWith('image/') ? 'image' : 'video') : ''
    const userId = this.getUserId()
    const userName = this.getUserName()
    const optimistic: Post = {
      id: Date.now(),
      authorId: userId,
      caption: input.caption.trim(),
      mediaUrl,
      mediaType: mediaType || undefined,
      time: Date.now(),
      likes: [],
    }
    void publishPostInCore(userId, userName, input.caption, mediaUrl, mediaType).then((list) => this.applyPosts(list))
    return optimistic
  }

  editPost(postId: number, caption: string): void {
    if (!this.coreActive && !isTModelerReady()) {
      this.fallback.editPost(postId, caption)
      return
    }
    void editPostInCore(postId, this.getUserId(), caption).then((list) => this.applyPosts(list))
  }

  removePost(postId: number): void {
    if (!this.coreActive && !isTModelerReady()) {
      this.fallback.removePost(postId)
      return
    }
    void removePostInCore(postId, this.getUserId()).then((list) => this.applyPosts(list))
  }

  toggleLike(postId: number): void {
    if (!this.coreActive && !isTModelerReady()) {
      this.fallback.toggleLike(postId)
      return
    }
    void togglePostLikeInCore(postId, this.getUserId(), this.getUserName()).then((list) => this.applyPosts(list))
  }

  comments(postId: number): PostComment[] {
    return this.fallback.comments(postId)
  }

  addComment(postId: number, text: string, parentId?: number): void {
    this.fallback.addComment(postId, text, parentId)
  }

  editComment(commentId: number, text: string): void {
    this.fallback.editComment(commentId, text)
  }

  removeComment(commentId: number): void {
    this.fallback.removeComment(commentId)
  }

  toggleCommentLike(commentId: number): void {
    this.fallback.toggleCommentLike(commentId)
  }
}
