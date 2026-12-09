import { ME, VideoBridgeMock } from './mock'
import {
  addCommentInCore,
  deleteCommentInCore,
  editCommentInCore,
  editPostInCore,
  isTModelerReady,
  listCommentsFromCore,
  listPostsFromCore,
  onTModelerReady,
  publishPostInCore,
  removePostInCore,
  toggleCommentLikeInCore,
  togglePostLikeInCore,
} from './tm'
import type { Post, PostComment, VideoBridge } from './types'

/**
 * Pont VideoBridge connecté au core Kotlin/Wasm (TModeler) pour Post, PostLike, Comment et CommentLike.
 * Si le core Wasm n'est pas chargé, tout retombe automatiquement sur VideoBridgeMock.
 */
export class VideoBridgeTModeler implements VideoBridge {
  private listeners = new Set<() => void>()
  private fallback = new VideoBridgeMock()
  private postsCache: Post[] = []
  private commentsCache = new Map<number, PostComment[]>()
  private loadedCommentPosts = new Set<number>()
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
      list.forEach((p) => void this.refreshComments(p.id))
      this.emit()
    }
  }

  private async refreshComments(postId: number) {
    const list = await listCommentsFromCore(postId)
    if (list !== null) {
      this.commentsCache.set(postId, list)
      this.loadedCommentPosts.add(postId)
      this.emit()
    }
  }

  private applyPosts(list: Post[] | null) {
    if (list === null) return
    this.postsCache = list
    this.emit()
  }

  private applyComments(postId: number, list: PostComment[] | null) {
    if (list === null) return
    this.commentsCache.set(postId, list)
    this.loadedCommentPosts.add(postId)
    this.emit()
  }

  private findPostIdForComment(commentId: number): number | null {
    for (const [postId, list] of this.commentsCache.entries()) {
      if (list.some((c) => c.id === commentId)) return postId
    }
    return null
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
    this.commentsCache.delete(postId)
    this.loadedCommentPosts.delete(postId)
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
    if (!this.coreActive && !isTModelerReady()) {
      return this.fallback.comments(postId)
    }
    if (!this.loadedCommentPosts.has(postId)) {
      this.loadedCommentPosts.add(postId)
      void this.refreshComments(postId)
    }
    return this.commentsCache.get(postId) ?? []
  }

  addComment(postId: number, text: string, parentId?: number): void {
    if (!this.coreActive && !isTModelerReady()) {
      this.fallback.addComment(postId, text, parentId)
      return
    }
    void addCommentInCore(postId, this.getUserId(), text, parentId ?? 0).then((list) =>
      this.applyComments(postId, list),
    )
  }

  editComment(commentId: number, text: string): void {
    if (!this.coreActive && !isTModelerReady()) {
      this.fallback.editComment(commentId, text)
      return
    }
    const postId = this.findPostIdForComment(commentId)
    void editCommentInCore(commentId, this.getUserId(), text).then((list) => {
      if (postId !== null) this.applyComments(postId, list)
    })
  }

  removeComment(commentId: number): void {
    if (!this.coreActive && !isTModelerReady()) {
      this.fallback.removeComment(commentId)
      return
    }
    const postId = this.findPostIdForComment(commentId)
    void deleteCommentInCore(commentId, this.getUserId()).then((list) => {
      if (postId !== null) this.applyComments(postId, list)
    })
  }

  toggleCommentLike(commentId: number): void {
    if (!this.coreActive && !isTModelerReady()) {
      this.fallback.toggleCommentLike(commentId)
      return
    }
    const postId = this.findPostIdForComment(commentId)
    void toggleCommentLikeInCore(commentId, this.getUserId()).then((list) => {
      if (postId !== null) this.applyComments(postId, list)
    })
  }
}
