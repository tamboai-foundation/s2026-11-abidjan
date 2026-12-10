import type { Post, PostBridge, PostComment } from './types'

type PostDto = {
  id: number
  authorId: number
  caption: string
  mediaUrl: string
  mediaType?: 'image' | 'video' | null
  time: number
  edited?: boolean
  likes: number[]
}

type CommentDto = {
  id: number
  postId: number
  authorId: number
  text: string
  time: number
  parentId?: number | null
  edited?: boolean
  deleted?: boolean
  likes: number[]
}

type NgomaCore = {
  ngomaGetPosts: (callback: (json: string) => void) => void

  ngomaPublishPost: (
    authorId: number,
    caption: string,
    mediaUrl: string,
    mediaType: string,
    callback: (json: string) => void
  ) => void

  ngomaEditPost: (
    postId: number,
    authorId: number,
    caption: string,
    callback: (json: string) => void
  ) => void

  ngomaDeletePost: (
    postId: number,
    authorId: number,
    callback: (json: string) => void
  ) => void

  ngomaTogglePostLike: (
    postId: number,
    userId: number,
    callback: (json: string) => void
  ) => void

  ngomaGetComments: (
    postId: number,
    callback: (json: string) => void
  ) => void

  ngomaAddComment: (
    postId: number,
    authorId: number,
    text: string,
    parentId: number,
    callback: (json: string) => void
  ) => void

  ngomaEditComment: (
    commentId: number,
    userId: number,
    text: string,
    callback: (json: string) => void
  ) => void

  ngomaDeleteComment: (
    commentId: number,
    userId: number,
    callback: (json: string) => void
  ) => void

  ngomaToggleCommentLike: (
    commentId: number,
    userId: number,
    callback: (json: string) => void
  ) => void
}

type CoreModule = {
  default?: NgomaCore
} & Partial<NgomaCore>

export class PostBridgeTModeler implements PostBridge {
  private corePromise: Promise<NgomaCore> | null = null
  private currentUserId: number | null = null

  private cachedPosts: Post[] = []
  private cachedComments = new Map<number, PostComment[]>()
  private listeners = new Set<() => void>()

  private emit(): void {
    this.listeners.forEach((listener) => listener())
  }

  subscribe(listener: () => void): () => void {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  private async getCore(): Promise<NgomaCore> {
    if (!this.corePromise) {
      this.corePromise = this.loadCore().catch((error) => {
        this.corePromise = null
        throw error
      })
    }

    return this.corePromise
  }

  /**
   * Le core est initialis? par MessagingBridgeTModeler.
   * Shell doit donc initialiser la messagerie avant ce bridge.
   * On r?utilise le m?me module WASM et la m?me base versionn?e.
   */
  private async loadCore(): Promise<NgomaCore> {
    const module = (await import(
      '../core/ngoma-core-web-wasm-js.mjs'
    )) as unknown as CoreModule

    const core = module.default ?? module

    const requiredFunctions: Array<keyof NgomaCore> = [
      'ngomaGetPosts',
      'ngomaPublishPost',
      'ngomaEditPost',
      'ngomaDeletePost',
      'ngomaTogglePostLike',
      'ngomaGetComments',
      'ngomaAddComment',
      'ngomaEditComment',
      'ngomaDeleteComment',
      'ngomaToggleCommentLike',
    ]

    for (const functionName of requiredFunctions) {
      if (typeof core[functionName] !== 'function') {
        throw new Error('MISSING_CORE_FUNCTION: ' + functionName)
      }
    }

    return core as NgomaCore
  }

  private call<T>(
    start: (callback: (json: string) => void) => void
  ): Promise<T> {
    return new Promise((resolve, reject) => {
      let completed = false

      const finish = (callback: () => void) => {
        if (completed) return
        completed = true
        callback()
      }

      try {
        start((json) => {
          finish(() => {
            if (!json) {
              reject(new Error('EMPTY_CORE_RESPONSE'))
              return
            }

            try {
              const value: unknown = JSON.parse(json)

              if (
                value &&
                typeof value === 'object' &&
                'error' in value &&
                typeof value.error === 'string'
              ) {
                reject(new Error(value.error))
                return
              }

              resolve(value as T)
            } catch (error) {
              reject(error)
            }
          })
        })
      } catch (error) {
        finish(() => reject(error))
      }
    })
  }

  private requireCurrentUser(): number {
    if (this.currentUserId === null) {
      throw new Error('NO_CONNECTED_USER')
    }

    return this.currentUserId
  }

  private mapPost(item: PostDto): Post {
    return {
      id: Number(item.id),
      authorId: Number(item.authorId),
      caption: item.caption ?? '',
      mediaUrl: item.mediaUrl ?? '',
      mediaType: item.mediaType ?? undefined,
      time: Number(item.time),
      edited: Boolean(item.edited),
      likes: Array.isArray(item.likes)
        ? item.likes.map(Number)
        : [],
    }
  }

  private mapComment(item: CommentDto): PostComment {
    return {
      id: Number(item.id),
      postId: Number(item.postId),
      authorId: Number(item.authorId),
      text: item.text ?? '',
      time: Number(item.time),
      parentId:
        item.parentId == null ? undefined : Number(item.parentId),
      edited: Boolean(item.edited),
      deleted: Boolean(item.deleted),
      likes: Array.isArray(item.likes)
        ? item.likes.map(Number)
        : [],
    }
  }

  private updatePosts(result: PostDto[], userId: number): void {
    if (this.currentUserId !== userId) return

    if (!Array.isArray(result)) {
      throw new Error('INVALID_POSTS_RESPONSE')
    }

    this.cachedPosts = result.map((item) => this.mapPost(item))
    this.emit()
  }

  private updateComments(
    result: CommentDto[],
    postId: number,
    userId: number
  ): void {
    if (this.currentUserId !== userId) return

    if (!Array.isArray(result)) {
      throw new Error('INVALID_COMMENTS_RESPONSE')
    }

    this.cachedComments.set(
      postId,
      result.map((item) => this.mapComment(item))
    )

    this.emit()
  }

  async setCurrentUser(userId: number | null): Promise<void> {
    if (userId !== null && (!Number.isInteger(userId) || userId <= 0)) {
      throw new Error('INVALID_USER_ID')
    }

    this.currentUserId = userId
    this.cachedPosts = []
    this.cachedComments.clear()
    this.emit()

    if (userId === null) return

    await this.refresh()
  }

  async refresh(): Promise<void> {
    const userId = this.requireCurrentUser()
    const core = await this.getCore()

    const result = await this.call<PostDto[]>((callback) =>
      core.ngomaGetPosts(callback)
    )

    this.updatePosts(result, userId)
  }

  posts(): Post[] {
    return [...this.cachedPosts]
  }

  userPosts(userId: number): Post[] {
    return this.cachedPosts.filter((post) => post.authorId === userId)
  }

  async publish(input: {
    caption: string
    mediaUrl?: string
    mediaType?: 'image' | 'video'
  }): Promise<void> {
    const userId = this.requireCurrentUser()
    const caption = input.caption.trim()
    const mediaUrl = input.mediaUrl?.trim() ?? ''
    const mediaType = mediaUrl ? input.mediaType ?? '' : ''

    if (!caption && !mediaUrl) {
      throw new Error('POST_CONTENT_REQUIRED')
    }

    if (mediaUrl && !input.mediaType) {
      throw new Error('MEDIA_TYPE_REQUIRED')
    }

    const core = await this.getCore()

    const result = await this.call<PostDto[]>((callback) =>
      core.ngomaPublishPost(
        userId,
        caption,
        mediaUrl,
        mediaType,
        callback
      )
    )

    this.updatePosts(result, userId)
  }

  async editPost(postId: number, caption: string): Promise<void> {
    const userId = this.requireCurrentUser()
    const cleanCaption = caption.trim()

    if (!cleanCaption) {
      throw new Error('POST_CAPTION_REQUIRED')
    }

    const core = await this.getCore()

    const result = await this.call<PostDto[]>((callback) =>
      core.ngomaEditPost(postId, userId, cleanCaption, callback)
    )

    this.updatePosts(result, userId)
  }

  async removePost(postId: number): Promise<void> {
    const userId = this.requireCurrentUser()
    const core = await this.getCore()

    const result = await this.call<PostDto[]>((callback) =>
      core.ngomaDeletePost(postId, userId, callback)
    )

    this.updatePosts(result, userId)
    this.cachedComments.delete(postId)
  }

  async toggleLike(postId: number): Promise<void> {
    const userId = this.requireCurrentUser()
    const core = await this.getCore()

    const result = await this.call<PostDto[]>((callback) =>
      core.ngomaTogglePostLike(postId, userId, callback)
    )

    this.updatePosts(result, userId)
  }

  comments(postId: number): PostComment[] {
    return [...(this.cachedComments.get(postId) ?? [])]
  }

  async refreshComments(postId: number): Promise<void> {
    const userId = this.requireCurrentUser()
    const core = await this.getCore()

    const result = await this.call<CommentDto[]>((callback) =>
      core.ngomaGetComments(postId, callback)
    )

    this.updateComments(result, postId, userId)
  }

  async addComment(
    postId: number,
    text: string,
    parentId?: number
  ): Promise<void> {
    const userId = this.requireCurrentUser()
    const cleanText = text.trim()

    if (!cleanText) {
      throw new Error('COMMENT_TEXT_REQUIRED')
    }

    const core = await this.getCore()

    const result = await this.call<CommentDto[]>((callback) =>
      core.ngomaAddComment(
        postId,
        userId,
        cleanText,
        parentId ?? 0,
        callback
      )
    )

    this.updateComments(result, postId, userId)
  }

  async editComment(commentId: number, text: string): Promise<void> {
    const userId = this.requireCurrentUser()
    const cleanText = text.trim()

    if (!cleanText) {
      throw new Error('COMMENT_TEXT_REQUIRED')
    }

    const core = await this.getCore()

    const result = await this.call<CommentDto[]>((callback) =>
      core.ngomaEditComment(commentId, userId, cleanText, callback)
    )

    const comment = this.cachedComments
      .values()

    // Le r?sultat Kotlin contient les commentaires de la publication.
    // On identifie la publication ? partir du commentaire en cache.
    let postId: number | undefined

    for (const comments of comment) {
      const existing = comments.find((item) => item.id === commentId)
      if (existing) {
        postId = existing.postId
        break
      }
    }

    if (postId === undefined) {
      throw new Error('COMMENT_NOT_FOUND_IN_CACHE')
    }

    this.updateComments(result, postId, userId)
  }

  async removeComment(commentId: number): Promise<void> {
    const userId = this.requireCurrentUser()
    const core = await this.getCore()

    const result = await this.call<CommentDto[]>((callback) =>
      core.ngomaDeleteComment(commentId, userId, callback)
    )

    let postId: number | undefined

    for (const comments of this.cachedComments.values()) {
      const existing = comments.find((item) => item.id === commentId)
      if (existing) {
        postId = existing.postId
        break
      }
    }

    if (postId === undefined) {
      throw new Error('COMMENT_NOT_FOUND_IN_CACHE')
    }

    this.updateComments(result, postId, userId)
  }

  async toggleCommentLike(commentId: number): Promise<void> {
    const userId = this.requireCurrentUser()
    const core = await this.getCore()

    let postId: number | undefined

    for (const comments of this.cachedComments.values()) {
      const existing = comments.find((item) => item.id === commentId)

      if (existing) {
        postId = existing.postId
        break
      }
    }

    if (postId === undefined) {
      throw new Error('COMMENT_NOT_FOUND_IN_CACHE')
    }

    const result = await this.call<CommentDto[]>((callback) =>
      core.ngomaToggleCommentLike(commentId, userId, callback)
    )

    this.updateComments(result, postId, userId)
  }
}

export const postBridge = new PostBridgeTModeler()
