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
import { deleteUnusedMedia, saveMedia } from './files'

/** React adapter for the Post, PostLike, Comment and CommentLike TModeler operations. */
export class VideoBridgeTModeler implements VideoBridge {
  private listeners = new Set<() => void>()
  private postsCache: Post[] = []
  private commentsCache = new Map<number, PostComment[]>()
  private loadedCommentPosts = new Set<number>()
  private loadingCommentPosts = new Set<number>()

  constructor(
    private readonly getUserId: () => number | null,
  ) {
    onTModelerReady(() => {
      void this.refreshPosts()
    })
  }

  private emit() {
    this.listeners.forEach((listener) => listener())
  }

  private async refreshPosts() {
    const list = await listPostsFromCore()
    if (list === null) return

    this.postsCache = list
    const postIds = new Set(list.map((post) => post.id))
    for (const postId of this.commentsCache.keys()) {
      if (!postIds.has(postId)) {
        this.commentsCache.delete(postId)
        this.loadedCommentPosts.delete(postId)
      }
    }
    this.emit()
  }

  private async refreshComments(postId: number) {
    if (this.loadedCommentPosts.has(postId) || this.loadingCommentPosts.has(postId)) return
    this.loadingCommentPosts.add(postId)

    try {
      const list = await listCommentsFromCore(postId)
      if (list !== null) {
        this.commentsCache.set(postId, list)
        this.loadedCommentPosts.add(postId)
        this.emit()
      }
    } finally {
      this.loadingCommentPosts.delete(postId)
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
    for (const [postId, comments] of this.commentsCache.entries()) {
      if (comments.some((comment) => comment.id === commentId)) return postId
    }
    return null
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  posts(): Post[] {
    return this.postsCache
  }

  userPosts(userId: number): Post[] {
    return this.posts().filter((post) => post.authorId === userId)
  }

  publish(input: { caption: string; file?: File }): void {
    const userId = this.getUserId()
    if (userId === null || !isTModelerReady()) return

    const mediaType = input.file
      ? input.file.type.startsWith('image/')
        ? 'image'
        : 'video'
      : ''

    const publish = async () => {
      const mediaUrl = input.file ? await saveMedia(input.file) : ''
      const list = await publishPostInCore(input.caption, mediaUrl, mediaType)
      // Publication refusée : son fichier ne servira à personne.
      if (mediaUrl && !list?.some((post) => post.mediaUrl === mediaUrl)) await deleteUnusedMedia(mediaUrl)
      this.applyPosts(list)
    }
    void publish().catch((error) => console.error('Could not publish the post:', error))
  }

  editPost(postId: number, caption: string): void {
    if (!isTModelerReady()) return
    void editPostInCore(postId, caption).then((list) => this.applyPosts(list))
  }

  removePost(postId: number): void {
    if (!isTModelerReady()) return
    this.commentsCache.delete(postId)
    this.loadedCommentPosts.delete(postId)
    const mediaUrl = this.postsCache.find((post) => post.id === postId)?.mediaUrl
    const remove = async () => {
      const list = await removePostInCore(postId)
      this.applyPosts(list)
      const removed = list !== null && !list.some((post) => post.id === postId)
      if (mediaUrl && removed) await deleteUnusedMedia(mediaUrl)
    }
    void remove().catch((error) => console.error('Could not remove the post:', error))
  }

  toggleLike(postId: number): void {
    if (!isTModelerReady()) return
    void togglePostLikeInCore(postId).then((list) => this.applyPosts(list))
  }

  comments(postId: number): PostComment[] {
    if (!this.loadedCommentPosts.has(postId)) {
      void this.refreshComments(postId)
    }
    return this.commentsCache.get(postId) ?? []
  }

  addComment(postId: number, text: string, parentId?: number): void {
    if (!isTModelerReady()) return
    void addCommentInCore(postId, text, parentId ?? 0).then((list) => {
      this.applyComments(postId, list)
    })
  }

  editComment(commentId: number, text: string): void {
    if (!isTModelerReady()) return
    const postId = this.findPostIdForComment(commentId)
    void editCommentInCore(commentId, text).then((list) => {
      if (postId !== null) this.applyComments(postId, list)
    })
  }

  removeComment(commentId: number): void {
    if (!isTModelerReady()) return
    const postId = this.findPostIdForComment(commentId)
    void deleteCommentInCore(commentId).then((list) => {
      if (postId !== null) this.applyComments(postId, list)
    })
  }

  toggleCommentLike(commentId: number): void {
    if (!isTModelerReady()) return
    const postId = this.findPostIdForComment(commentId)
    void toggleCommentLikeInCore(commentId).then((list) => {
      if (postId !== null) this.applyComments(postId, list)
    })
  }
}
