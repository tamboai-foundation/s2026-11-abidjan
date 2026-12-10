
export type User = {
  id: number
  name: string
  bio?: string
  joinedAt?: number
}

export type Message = {
  id: number
  conversationId: number
  authorId: number
  text: string
  time: number
  replyToId?: number
  edited?: boolean
  deleted?: boolean
  attachment?: string
  reactions: Record<string, number>
}

/** Membre d'une conversation de groupe. */
export type GroupMember = {
  id: number
  name: string
  identifier: string
  role: 'ADMIN' | 'MEMBER'
}

export type Conversation = {
  id: number
  title: string
  type?: 'DIRECT' | 'GROUP'
  createdAt?: string
  createdBy?: number
  members?: GroupMember[]
  unread: number
  pinned: boolean
  muted: boolean
  archived: boolean
}

/** Interface UI <-> TModeler : compte. */
export interface AccountBridge {
  restoreSession(): Promise<User | null>
  login(identifier: string, password: string): Promise<User>
  register(name: string, identifier: string, password: string): Promise<User>
  logout(): Promise<void>

  /** Gestion des utilisateurs : affichage, recherche et profil. */
  subscribe(listener: () => void): () => void
  users(query?: string): User[]
  user(id: number): User | undefined
  updateProfile(patch: { name?: string; bio?: string }): void
  deleteAccount(): Promise<void>
}

/** Interface UI <-> TModeler : messagerie. */
export interface MessagingBridge {
  subscribe(listener: () => void): () => void

  /** Retourne les conversations de l'utilisateur connecté. */
  conversations(): Conversation[]

  /**
   * Ouvre une conversation directe avec un utilisateur.
   * Si elle existe déjà, elle est réutilisée.
   * Sinon, elle est créée dans TModeler.
   *
   * La méthode reste optionnelle pour maintenir la compatibilité
   * avec MessagingBridgeMock pendant la transition.
   */
  openDirectConversation?(targetUserId: number): Promise<number>

  /** Crée un groupe avec l'utilisateur connecté comme administrateur. */
  createGroupConversation?(
    title: string,
    memberIds: number[]
  ): Promise<number>

  /** Ajoute un membre à un groupe. Réservé aux administrateurs. */
  addGroupMember?(
    conversationId: number,
    targetUserId: number
  ): Promise<void>

  /** Retire un membre d'un groupe. Réservé aux administrateurs. */
  removeGroupMember?(
    conversationId: number,
    targetUserId: number
  ): Promise<void>

  /** Modifie le rôle d'un membre. Réservé aux administrateurs. */
  updateGroupMemberRole?(
    conversationId: number,
    targetUserId: number,
    newRole: 'ADMIN' | 'MEMBER'
  ): Promise<void>

  /** Retourne les messages d'une conversation. */
  messages(conversationId: number): Message[]

  /** Retourne le dernier message d'une conversation. */
  lastMessage(conversationId: number): Message | undefined

  /** Envoie un message. */
  send(
    conversationId: number,
    text: string,
    opts?: {
      replyToId?: number
      attachment?: string
    }
  ): void

  edit(messageId: number, text: string): void
  remove(messageId: number): void
  react(messageId: number, emoji: string): void

  markRead(conversationId: number): void
  setPinned(conversationId: number, value: boolean): void
  setMuted(conversationId: number, value: boolean): void
  setArchived(conversationId: number, value: boolean): void

  /** Création d'une conversation (utilisée par l'ancien mock). */
  createConversation?(title: string): number
}

/** Publication : média facultatif et légende. */
export type Post = {
  id: number
  authorId: number
  caption: string
  mediaUrl: string

  /** Type du média ; absent si mediaUrl est vide. */
  mediaType?: 'image' | 'video'

  time: number
  edited?: boolean

  /** Identifiants des utilisateurs qui ont aimé la publication. */
  likes: number[]
}

export type PostComment = {
  id: number
  postId: number
  authorId: number
  text: string
  time: number

  /** Identifiant du commentaire parent. */
  parentId?: number

  edited?: boolean
  deleted?: boolean

  /** Identifiants des utilisateurs qui ont aimé le commentaire. */
  likes: number[]
}

/** Interface UI <-> TModeler : publications, likes et commentaires. */
export interface VideoBridge {
  subscribe(listener: () => void): () => void

  /**
   * Définit l'utilisateur connecté.
   * Optionnel pour conserver la compatibilité avec les anciens mocks.
   */
  setCurrentUser?(userId: number | null): void

  /** Fil d'actualité : publications de tous les utilisateurs. */
  posts(): Post[]

  /** Publications d'un utilisateur. */
  userPosts(userId: number): Post[]

  publish(input: {
    caption: string
    mediaUrl?: string
    mediaType?: 'image' | 'video'
    file?: File
  }): Post

  editPost(postId: number, caption: string): void
  removePost(postId: number): void

  /** Aime ou n'aime plus une publication. */
  toggleLike(postId: number): void

  comments(postId: number): PostComment[]

  addComment(
    postId: number,
    text: string,
    parentId?: number
  ): void

  editComment(commentId: number, text: string): void
  removeComment(commentId: number): void
  toggleCommentLike(commentId: number): void
}

/** Interface UI <-> TModeler : publications et commentaires persistants. */
export interface PostBridge {
  subscribe(listener: () => void): () => void

  /** D?finit l'utilisateur actuellement connect? et charge ses publications. */
  setCurrentUser(userId: number | null): Promise<void>

  /** Recharge les publications depuis TModeler. */
  refresh(): Promise<void>

  /** Publications de tous les utilisateurs, depuis le cache. */
  posts(): Post[]

  /** Publications d'un utilisateur, depuis le cache. */
  userPosts(userId: number): Post[]

  /** Publie une publication avec une URL distante facultative. */
  publish(input: {
    caption: string
    mediaUrl?: string
    mediaType?: 'image' | 'video'
  }): Promise<void>

  editPost(postId: number, caption: string): Promise<void>
  removePost(postId: number): Promise<void>
  toggleLike(postId: number): Promise<void>

  /** Commentaires en cache pour une publication. */
  comments(postId: number): PostComment[]

  /** Recharge les commentaires d'une publication depuis TModeler. */
  refreshComments(postId: number): Promise<void>

  addComment(
    postId: number,
    text: string,
    parentId?: number
  ): Promise<void>

  editComment(commentId: number, text: string): Promise<void>
  removeComment(commentId: number): Promise<void>
  toggleCommentLike(commentId: number): Promise<void>
}
