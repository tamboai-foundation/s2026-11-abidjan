import { DB_NAME } from './config'

import type {
  Conversation,
  GroupMember,
  Message,
  MessagingBridge,
} from './types'

type CoreConversation = {
  id: number
  title: string
  type: 'DIRECT' | 'GROUP'
  createdAt?: string
  createdBy?: number
  unread?: number
  pinned?: boolean
  muted?: boolean
  archived?: boolean
  members?: Array<{
    id: number
    name: string
    identifier: string
    role: string
  }>
}

type CoreMessage = {
  id: number
  conversationId: number
  authorId: number
  text: string
  time: number
  replyToId?: number | null
  edited?: boolean
  deleted?: boolean
  reactions?: Record<string, number>
}

type CoreMarkReadResponse = {
  success: boolean
  conversationId: number
  unread: number
}

type ConversationPreference = 'PINNED' | 'MUTED' | 'ARCHIVED'

type ConversationPreferenceKey =
  | 'pinned'
  | 'muted'
  | 'archived'

type StoredConversationPreferences = Partial<
  Record<ConversationPreferenceKey, boolean>
>

type NgomaCore = {
  ngomaInit: (dbName: string) => boolean

  ngomaGetConversations: (
    userId: number,
    callback: (json: string) => void
  ) => void

  ngomaSetConversationPreference: (
    currentUserId: number,
    conversationId: number,
    preference: string,
    value: boolean,
    callback: (json: string) => void
  ) => void

  ngomaCreateDirectConversation: (
    currentUserId: number,
    targetUserId: number,
    callback: (json: string) => void
  ) => void

  // GROUP CONVERSATIONS
  ngomaCreateGroupConversation: (
    currentUserId: number,
    title: string,
    memberIdsCsv: string,
    callback: (json: string) => void
  ) => void

  ngomaAddGroupMember: (
    currentUserId: number,
    conversationId: number,
    targetUserId: number,
    callback: (json: string) => void
  ) => void

  ngomaRemoveGroupMember: (
    currentUserId: number,
    conversationId: number,
    targetUserId: number,
    callback: (json: string) => void
  ) => void

  ngomaUpdateGroupMemberRole: (
    currentUserId: number,
    conversationId: number,
    targetUserId: number,
    newRole: string,
    callback: (json: string) => void
  ) => void

  ngomaSendMessage: (
    currentUserId: number,
    conversationId: number,
    text: string,
    replyToId: number,
    callback: (json: string) => void
  ) => void

  ngomaMarkConversationRead: (
    currentUserId: number,
    conversationId: number,
    callback: (json: string) => void
  ) => void

  ngomaGetMessages: (
    currentUserId: number,
    conversationId: number,
    callback: (json: string) => void
  ) => void

  ngomaEditMessage: (
    currentUserId: number,
    messageId: number,
    newText: string,
    callback: (json: string) => void
  ) => void

  ngomaDeleteMessage: (
    currentUserId: number,
    messageId: number,
    callback: (json: string) => void
  ) => void

  ngomaToggleReaction: (
    currentUserId: number,
    messageId: number,
    emoji: string,
    callback: (json: string) => void
  ) => void
}

type CoreModule = {
  default?: NgomaCore
} & Partial<NgomaCore>

export class MessagingBridgeTModeler implements MessagingBridge {
  private corePromise: Promise<NgomaCore> | null = null
  private currentUserId: number | null = null

  private cachedConversations: Conversation[] = []
  private cachedMessages = new Map<number, Message[]>()
  private inFlightMessages = new Map<number, Promise<void>>()

  /**
   * Anciennes préférences récupérées depuis localStorage.
   *
   * Elles servent uniquement à la migration vers TModeler
   * ou de solution temporaire si la migration échoue.
   */
  private cachedPreferences = new Map<
    number,
    StoredConversationPreferences
  >()

  /**
   * Indique si les anciennes préférences locales doivent
   * temporairement être utilisées dans le mapping frontend.
   */
  private legacyPreferencesActive = false

  private listeners = new Set<() => void>()

  subscribe(listener: () => void) {
    this.listeners.add(listener)

    return () => {
      this.listeners.delete(listener)
    }
  }

  private emit() {
    this.listeners.forEach((listener) => listener())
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

  private async loadCore(): Promise<NgomaCore> {
    const module = (await import(
      '../core/ngoma-core-web-wasm-js.mjs'
    )) as unknown as CoreModule

    const core = module.default ?? module

    console.log(
      '[NGoma Core exports]',
      Object.keys(core).sort()
    )

    const requiredFunctions: Array<keyof NgomaCore> = [
      'ngomaInit',
      'ngomaGetConversations',
      'ngomaSetConversationPreference',
      'ngomaCreateDirectConversation',

      // Group functions
      'ngomaCreateGroupConversation',
      'ngomaAddGroupMember',
      'ngomaRemoveGroupMember',
      'ngomaUpdateGroupMemberRole',

      'ngomaSendMessage',
      'ngomaMarkConversationRead',
      'ngomaGetMessages',
      'ngomaEditMessage',
      'ngomaDeleteMessage',
      'ngomaToggleReaction',
    ]

    for (const functionName of requiredFunctions) {
      if (typeof core[functionName] !== 'function') {
        throw new Error(`MISSING_CORE_FUNCTION: ${functionName}`)
      }
    }

    if (!core.ngomaInit!(DB_NAME)) {
      throw new Error('TMODELER_INITIALIZATION_FAILED')
    }

    return core as NgomaCore
  }

  /**
   * Appelle une fonction Kotlin qui retourne du JSON
   * à travers son callback.
   */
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
              const value = JSON.parse(json)

              if (
                value &&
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

  /**
   * Vérifie qu'un utilisateur est connecté.
   */
  private requireCurrentUser(): number {
    if (this.currentUserId === null) {
      throw new Error('NO_CONNECTED_USER')
    }

    return this.currentUserId
  }

  /**
   * Convertit le compteur en nombre entier positif.
   */
  private normalizeUnread(value: unknown): number {
    const unread = Number(value ?? 0)

    if (!Number.isFinite(unread)) {
      return 0
    }

    return Math.max(0, Math.floor(unread))
  }

  // =========================================================
  // LEGACY CONVERSATION PREFERENCES - MIGRATION
  // =========================================================

  private getPreferenceStorageKey(userId: number): string {
    return `ngoma:conversation-preferences:v1:${userId}`
  }

  private getPreferenceMigrationKey(userId: number): string {
    return `ngoma:conversation-preferences-migrated:v1:${userId}`
  }

  private loadConversationPreferences(userId: number): void {
    this.cachedPreferences.clear()
    this.legacyPreferencesActive = false

    if (typeof window === 'undefined') return

    try {
      const storageKey = this.getPreferenceStorageKey(userId)
      const stored = window.localStorage.getItem(storageKey)

      if (!stored) return

      const parsed: unknown = JSON.parse(stored)

      if (
        !parsed ||
        typeof parsed !== 'object' ||
        Array.isArray(parsed)
      ) {
        return
      }

      const entries = parsed as Record<string, unknown>

      for (const [id, value] of Object.entries(entries)) {
        const conversationId = Number(id)

        if (
          !Number.isInteger(conversationId) ||
          conversationId <= 0 ||
          !value ||
          typeof value !== 'object' ||
          Array.isArray(value)
        ) {
          continue
        }

        const item = value as Record<string, unknown>

        const preferences: StoredConversationPreferences = {}

        if (typeof item.pinned === 'boolean') {
          preferences.pinned = item.pinned
        }

        if (typeof item.muted === 'boolean') {
          preferences.muted = item.muted
        }

        if (typeof item.archived === 'boolean') {
          preferences.archived = item.archived
        }

        if (Object.keys(preferences).length > 0) {
          this.cachedPreferences.set(
            conversationId,
            preferences
          )
        }
      }

      this.legacyPreferencesActive =
        this.cachedPreferences.size > 0

      if (this.legacyPreferencesActive) {
        console.log(
          '[NGoma] Anciennes préférences locales détectées pour utilisateur :',
          userId
        )
      }
    } catch (error) {
      console.error(
        '[NGoma] Impossible de lire les anciennes préférences :',
        error
      )
    }
  }

  private getCorePreference(
    key: ConversationPreferenceKey
  ): ConversationPreference {
    switch (key) {
      case 'pinned':
        return 'PINNED'

      case 'muted':
        return 'MUTED'

      case 'archived':
        return 'ARCHIVED'
    }
  }

  private getPreferenceKey(
    preference: ConversationPreference
  ): ConversationPreferenceKey {
    switch (preference) {
      case 'PINNED':
        return 'pinned'

      case 'MUTED':
        return 'muted'

      case 'ARCHIVED':
        return 'archived'
    }
  }

  private updateLegacyPreference(
    userId: number,
    conversationId: number,
    preference: ConversationPreference,
    value: boolean
  ): void {
    if (!this.legacyPreferencesActive) return

    const key = this.getPreferenceKey(preference)

    const updatedPreferences = new Map(this.cachedPreferences)

    const current =
      updatedPreferences.get(conversationId) ?? {}

    updatedPreferences.set(conversationId, {
      ...current,
      [key]: value,
    })

    this.cachedPreferences = updatedPreferences

    if (typeof window === 'undefined') return

    try {
      window.localStorage.setItem(
        this.getPreferenceStorageKey(userId),
        JSON.stringify(
          Object.fromEntries(updatedPreferences)
        )
      )
    } catch (error) {
      console.error(
        '[NGoma] Impossible d’actualiser les anciennes préférences :',
        error
      )
    }
  }

  private isPreferenceMigrationComplete(userId: number): boolean {
    if (typeof window === 'undefined') return false

    return (
      window.localStorage.getItem(
        this.getPreferenceMigrationKey(userId)
      ) === 'true'
    )
  }

  private markPreferenceMigrationComplete(userId: number): void {
    if (typeof window === 'undefined') return

    window.localStorage.setItem(
      this.getPreferenceMigrationKey(userId),
      'true'
    )
  }

  private validatePreferenceResponse(
    result: CoreConversation,
    conversationId: number,
    preference: ConversationPreference,
    value: boolean
  ): void {
    const key = this.getPreferenceKey(preference)

    if (Number(result.id) !== conversationId) {
      throw new Error('INVALID_PREFERENCE_CONVERSATION_RESPONSE')
    }

    if (result[key] !== value) {
      throw new Error('PREFERENCE_SAVE_NOT_CONFIRMED')
    }
  }

  private async getCoreConversations(
    core: NgomaCore,
    userId: number
  ): Promise<CoreConversation[]> {
    const result = await this.call<CoreConversation[]>((callback) =>
      core.ngomaGetConversations(userId, callback)
    )

    if (!Array.isArray(result)) {
      throw new Error('INVALID_CONVERSATIONS_RESPONSE')
    }

    return result
  }

  private async migrateLegacyConversationPreferences(
    userId: number
  ): Promise<void> {
    if (typeof window === 'undefined') return

    if (this.isPreferenceMigrationComplete(userId)) {
      this.cachedPreferences.clear()
      this.legacyPreferencesActive = false

      console.log(
        '[NGoma] Migration des préférences déjà effectuée pour utilisateur :',
        userId
      )

      return
    }

    this.loadConversationPreferences(userId)

    if (this.cachedPreferences.size === 0) {
      this.markPreferenceMigrationComplete(userId)

      this.legacyPreferencesActive = false

      console.log(
        '[NGoma] Aucune ancienne préférence à migrer pour utilisateur :',
        userId
      )

      return
    }

    const core = await this.getCore()

    const existingConversations =
      await this.getCoreConversations(core, userId)

    const existingConversationIds = new Set(
      existingConversations.map((item) => Number(item.id))
    )

    let migratedCount = 0

    for (const [conversationId, preferences] of this.cachedPreferences) {
      if (this.currentUserId !== userId) {
        throw new Error('CONNECTED_USER_CHANGED')
      }

      if (!existingConversationIds.has(conversationId)) {
        console.warn(
          '[NGoma] Ancienne préférence ignorée : conversation inaccessible.',
          conversationId
        )

        continue
      }

      for (const [key, value] of Object.entries(preferences)) {
        if (typeof value !== 'boolean') continue

        if (this.currentUserId !== userId) {
          throw new Error('CONNECTED_USER_CHANGED')
        }

        const preference = this.getCorePreference(
          key as ConversationPreferenceKey
        )

        const result = await this.call<CoreConversation>(
          (callback) =>
            core.ngomaSetConversationPreference(
              userId,
              conversationId,
              preference,
              value,
              callback
            )
        )

        this.validatePreferenceResponse(
          result,
          conversationId,
          preference,
          value
        )

        migratedCount += 1
      }
    }

    if (this.currentUserId !== userId) {
      throw new Error('CONNECTED_USER_CHANGED')
    }

    const verifiedConversations =
      await this.getCoreConversations(core, userId)

    const verifiedMap = new Map(
      verifiedConversations.map((item) => [
        Number(item.id),
        item,
      ])
    )

    for (const [conversationId, preferences] of this.cachedPreferences) {
      if (!existingConversationIds.has(conversationId)) {
        continue
      }

      const verifiedConversation = verifiedMap.get(conversationId)

      if (!verifiedConversation) {
        throw new Error('PREFERENCE_MIGRATION_VERIFICATION_FAILED')
      }

      for (const [key, value] of Object.entries(preferences)) {
        if (typeof value !== 'boolean') continue

        const preferenceKey = key as ConversationPreferenceKey

        if (verifiedConversation[preferenceKey] !== value) {
          throw new Error('PREFERENCE_MIGRATION_VERIFICATION_FAILED')
        }
      }
    }

    if (this.currentUserId !== userId) {
      throw new Error('CONNECTED_USER_CHANGED')
    }

    this.markPreferenceMigrationComplete(userId)

    this.cachedPreferences.clear()
    this.legacyPreferencesActive = false

    console.log(
      '[NGoma] Migration des préférences terminée :',
      {
        userId,
        migratedCount,
      }
    )
  }

  // =========================================================
  // DATA MAPPING
  // =========================================================

  private mapCoreConversation(
    item: CoreConversation
  ): Conversation {
    const conversationId = Number(item.id)

    const stored = this.legacyPreferencesActive
      ? this.cachedPreferences.get(conversationId)
      : undefined

    const members: GroupMember[] = (item.members ?? []).map(
      (member) => ({
        id: Number(member.id),
        name: member.name,
        identifier: member.identifier,
        role: member.role === 'ADMIN' ? 'ADMIN' : 'MEMBER',
      })
    )

    return {
      id: conversationId,
      title: item.title,
      type: item.type,
      createdAt: item.createdAt,
      createdBy:
        item.createdBy === undefined
          ? undefined
          : Number(item.createdBy),
      members,
      unread: this.normalizeUnread(item.unread),

      pinned: stored?.pinned ?? Boolean(item.pinned),
      muted: stored?.muted ?? Boolean(item.muted),
      archived: stored?.archived ?? Boolean(item.archived),
    }
  }

  private mapCoreMessage(item: CoreMessage): Message {
    return {
      id: Number(item.id),
      conversationId: Number(item.conversationId),
      authorId: Number(item.authorId),
      text: item.text ?? '',
      time: Number(item.time),
      replyToId:
        item.replyToId == null
          ? undefined
          : Number(item.replyToId),
      edited: Boolean(item.edited),
      deleted: Boolean(item.deleted),
      reactions: item.reactions ?? {},
    }
  }

  // =========================================================
  // CURRENT USER
  // =========================================================

  async setCurrentUser(userId: number | null): Promise<void> {
    this.currentUserId = userId

    if (userId === null) {
      this.cachedConversations = []
      this.cachedMessages.clear()
      this.inFlightMessages.clear()
      this.cachedPreferences.clear()
      this.legacyPreferencesActive = false

      this.emit()
      return
    }

    this.cachedConversations = []
    this.cachedMessages.clear()
      this.inFlightMessages.clear()
    this.cachedPreferences.clear()
    this.legacyPreferencesActive = false

    this.emit()

    try {
      await this.migrateLegacyConversationPreferences(userId)
    } catch (error) {
      if (this.currentUserId !== userId) return

      this.legacyPreferencesActive =
        this.cachedPreferences.size > 0

      console.error(
        '[NGoma] Migration des préférences non terminée. Nouvelle tentative à la prochaine connexion.',
        error
      )
    }

    if (this.currentUserId !== userId) return

    await this.refreshConversations()
  }

  // =========================================================
  // CONVERSATIONS
  // =========================================================

  private async refreshConversations(): Promise<void> {
    const userId = this.requireCurrentUser()
    const core = await this.getCore()

    const result = await this.getCoreConversations(core, userId)

    if (this.currentUserId !== userId) return

    this.cachedConversations = result.map((item) =>
      this.mapCoreConversation(item)
    )

    this.cachedMessages.clear()

    this.emit()

    const conversations = [...this.cachedConversations]
    let nextIndex = 0

    const loadWorker = async (): Promise<void> => {
      while (nextIndex < conversations.length) {
        if (this.currentUserId !== userId) return

        const index = nextIndex++
        const conversation = conversations[index]

        try {
          await this.ensureMessagesLoaded(conversation.id)

          if (this.currentUserId !== userId) return
        } catch (error) {
          if (this.currentUserId !== userId) return

          console.error(
            `Impossible de charger les messages de la conversation ${conversation.id}:`,
            error
          )

          this.cachedMessages.set(conversation.id, [])
          this.emit()
        }
      }
    }

    const workerCount = Math.min(3, conversations.length)

    await Promise.all(
      Array.from({ length: workerCount }, () => loadWorker())
    )
  }

  conversations(): Conversation[] {
    return [...this.cachedConversations]
  }

  async openDirectConversation(targetUserId: number): Promise<number> {
    const currentUserId = this.requireCurrentUser()
    const core = await this.getCore()

    const conversation = await this.call<CoreConversation>(
      (callback) =>
        core.ngomaCreateDirectConversation(
          currentUserId,
          targetUserId,
          callback
        )
    )

    if (this.currentUserId !== currentUserId) {
      throw new Error('CONNECTED_USER_CHANGED')
    }

    const mapped = this.mapCoreConversation(conversation)

    const existingIndex = this.cachedConversations.findIndex(
      (item) => item.id === mapped.id
    )

    if (existingIndex >= 0) {
      this.cachedConversations[existingIndex] = {
        ...this.cachedConversations[existingIndex],
        ...mapped,
      }
    } else {
      this.cachedConversations = [
        mapped,
        ...this.cachedConversations,
      ]
    }

    // Display the conversation immediately.
    this.emit()

    // Load its history in the background.
    // ensureMessagesLoaded deduplicates concurrent requests.
    void this.ensureMessagesLoaded(mapped.id).catch((error) => {
      if (this.currentUserId === currentUserId) {
        console.error(
          `Impossible de charger les messages de la conversation ${mapped.id}:`,
          error
        )
      }
    })

    return mapped.id
  }

  // =========================================================
  // GROUP CONVERSATIONS
  // =========================================================

  /**
   * Crée un groupe.
   *
   * L'utilisateur connecté est ajouté comme administrateur
   * par le Kotlin Core. Les autres identifiants sont transmis
   * au Core sous forme de liste séparée par des virgules.
   */
  async createGroupConversation(
    title: string,
    memberIds: number[]
  ): Promise<number> {
    const currentUserId = this.requireCurrentUser()
    const cleanTitle = title.trim()

    if (!cleanTitle) {
      throw new Error('GROUP_TITLE_REQUIRED')
    }

    if (cleanTitle.length > 80) {
      throw new Error('GROUP_TITLE_TOO_LONG')
    }

    if (!Array.isArray(memberIds)) {
      throw new Error('INVALID_GROUP_MEMBERS')
    }

    const uniqueMemberIds = [
      ...new Set(
        memberIds
          .map(Number)
          .filter(
            (id) =>
              Number.isInteger(id) &&
              id > 0 &&
              id !== currentUserId
          )
      ),
    ]

    if (uniqueMemberIds.length === 0) {
      throw new Error('GROUP_REQUIRES_OTHER_MEMBERS')
    }

    const core = await this.getCore()

    const result = await this.call<CoreConversation>(
      (callback) =>
        core.ngomaCreateGroupConversation(
          currentUserId,
          cleanTitle,
          uniqueMemberIds.join(','),
          callback
        )
    )

    if (this.currentUserId !== currentUserId) {
      throw new Error('CONNECTED_USER_CHANGED')
    }

    const mapped = this.mapCoreConversation(result)

    if (mapped.type !== 'GROUP') {
      throw new Error('INVALID_GROUP_CREATION_RESPONSE')
    }

    this.upsertConversation(mapped)

    await this.loadMessages(mapped.id)

    this.emit()

    return mapped.id
  }

  /**
   * Ajoute un utilisateur à un groupe.
   * Le Kotlin Core vérifie que l'utilisateur connecté
   * possède les droits d'administration.
   */
  async addGroupMember(
    conversationId: number,
    targetUserId: number
  ): Promise<void> {
    await this.performGroupMemberOperation(
      conversationId,
      targetUserId,
      (core, currentUserId, callback) =>
        core.ngomaAddGroupMember(
          currentUserId,
          conversationId,
          targetUserId,
          callback
        )
    )
  }

  /**
   * Retire un utilisateur d'un groupe.
   * Le Kotlin Core vérifie les droits et protège
   * le dernier administrateur actif.
   */
  async removeGroupMember(
    conversationId: number,
    targetUserId: number
  ): Promise<void> {
    await this.performGroupMemberOperation(
      conversationId,
      targetUserId,
      (core, currentUserId, callback) =>
        core.ngomaRemoveGroupMember(
          currentUserId,
          conversationId,
          targetUserId,
          callback
        )
    )
  }

  /**
   * Modifie le rôle d'un membre.
   * Le Kotlin Core vérifie les droits et protège
   * le dernier administrateur actif.
   */
  async updateGroupMemberRole(
    conversationId: number,
    targetUserId: number,
    newRole: 'ADMIN' | 'MEMBER'
  ): Promise<void> {
    if (newRole !== 'ADMIN' && newRole !== 'MEMBER') {
      throw new Error('INVALID_GROUP_MEMBER_ROLE')
    }

    await this.performGroupMemberOperation(
      conversationId,
      targetUserId,
      (core, currentUserId, callback) =>
        core.ngomaUpdateGroupMemberRole(
          currentUserId,
          conversationId,
          targetUserId,
          newRole,
          callback
        )
    )
  }

  /**
   * Exécute une opération sur les membres d'un groupe,
   * puis recharge les données depuis TModeler.
   *
   * Le résultat du Core est vérifié avant la mise à jour du cache.
   */
  private async performGroupMemberOperation(
    conversationId: number,
    targetUserId: number,
    operation: (
      core: NgomaCore,
      currentUserId: number,
      callback: (json: string) => void
    ) => void
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()

    if (
      !Number.isInteger(conversationId) ||
      conversationId <= 0 ||
      !Number.isInteger(targetUserId) ||
      targetUserId <= 0
    ) {
      throw new Error('INVALID_GROUP_MEMBER_OPERATION')
    }

    const currentConversation = this.cachedConversations.find(
      (item) => item.id === conversationId
    )

    if (currentConversation?.type !== 'GROUP') {
      throw new Error('GROUP_CONVERSATION_NOT_FOUND')
    }

    const core = await this.getCore()

    const result = await this.call<CoreConversation>(
      (callback) =>
        operation(core, currentUserId, callback)
    )

    if (this.currentUserId !== currentUserId) {
      throw new Error('CONNECTED_USER_CHANGED')
    }

    if (
      !result ||
      Number(result.id) !== conversationId ||
      result.type !== 'GROUP' ||
      !Array.isArray(result.members)
    ) {
      throw new Error('INVALID_GROUP_OPERATION_RESPONSE')
    }

    const validMembers = result.members.every(
      (member) =>
        Number.isInteger(Number(member.id)) &&
        Number(member.id) > 0 &&
        (member.role === 'ADMIN' || member.role === 'MEMBER')
    )

    if (!validMembers) {
      throw new Error('INVALID_GROUP_MEMBERS_RESPONSE')
    }

    // Le Core renvoie la conversation et ses membres à jour.
    // Si l'utilisateur connecté n'en fait plus partie, retirer
    // la conversation de son cache local.
    const currentUserIsStillMember = result.members.some(
      (member) => Number(member.id) === currentUserId
    )

    if (!currentUserIsStillMember) {
      const pendingMessageRequest = this.inFlightMessages.get(
        conversationId
      )

      if (pendingMessageRequest) {
        await pendingMessageRequest.catch(() => undefined)
      }

      if (this.currentUserId !== currentUserId) {
        throw new Error('CONNECTED_USER_CHANGED')
      }

      this.cachedConversations = this.cachedConversations.filter(
        (item) => item.id !== conversationId
      )
      this.cachedMessages.delete(conversationId)
      this.emit()
      return
    }

    this.upsertConversation(this.mapCoreConversation(result))
    this.emit()
  }
  /**
   * Ajoute ou remplace une conversation dans le cache.
   */
  private upsertConversation(conversation: Conversation): void {
    const index = this.cachedConversations.findIndex(
      (item) => item.id === conversation.id
    )

    if (index >= 0) {
      this.cachedConversations[index] = {
        ...this.cachedConversations[index],
        ...conversation,
      }
    } else {
      this.cachedConversations = [
        conversation,
        ...this.cachedConversations,
      ]
    }
  }

  /**
   * Charge les messages persistés d'une conversation.
   *
   * Le chargement ne remet pas le compteur à zéro.
   */
  async loadMessages(
    conversationId: number,
    force = true
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()

    if (!force && this.cachedMessages.has(conversationId)) {
      return
    }

    const existingRequest = this.inFlightMessages.get(conversationId)

    if (existingRequest) {
      if (!force) {
        return existingRequest
      }

      await existingRequest.catch(() => undefined)

      if (this.currentUserId !== currentUserId) return
    }

    const request = (async () => {
      const core = await this.getCore()

      const result = await this.call<CoreMessage[]>((callback) =>
        core.ngomaGetMessages(
          currentUserId,
          conversationId,
          callback
        )
      )

      if (this.currentUserId !== currentUserId) return

      if (!Array.isArray(result)) {
        throw new Error('INVALID_MESSAGES_RESPONSE')
      }

      const messages = result.map((item) =>
        this.mapCoreMessage(item)
      )

      this.cachedMessages.set(conversationId, messages)
      this.emit()
    })()

    this.inFlightMessages.set(conversationId, request)

    try {
      await request
    } finally {
      if (this.inFlightMessages.get(conversationId) === request) {
        this.inFlightMessages.delete(conversationId)
      }
    }
  }

  async ensureMessagesLoaded(conversationId: number): Promise<void> {
    if (this.cachedMessages.has(conversationId)) {
      return
    }

    await this.loadMessages(conversationId, false)
  }

  messages(conversationId: number): Message[] {
    return [
      ...(this.cachedMessages.get(conversationId) ?? []),
    ]
  }

  lastMessage(conversationId: number): Message | undefined {
    const items = this.cachedMessages.get(conversationId) ?? []

    return items[items.length - 1]
  }

  // =========================================================
  // SEND MESSAGE
  // =========================================================

  send(
    conversationId: number,
    text: string,
    opts?: { replyToId?: number; attachment?: string }
  ): void {
    const cleanText = text.trim()

    if (opts?.attachment) {
      console.warn(
        'Les pièces jointes ne sont pas encore persistées dans TModeler.'
      )
    }

    if (!cleanText) return

    const replyToId = opts?.replyToId

    if (
      replyToId !== undefined &&
      (
        !Number.isFinite(replyToId) ||
        !Number.isInteger(replyToId) ||
        replyToId <= 0
      )
    ) {
      console.error('Identifiant du message parent invalide.')
      return
    }

    void this.sendPersistedMessage(
      conversationId,
      cleanText,
      replyToId
    )
  }

  private async sendPersistedMessage(
    conversationId: number,
    text: string,
    replyToId?: number
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()
    const core = await this.getCore()

    try {
      const createdMessage = await this.call<CoreMessage>((callback) =>
        core.ngomaSendMessage(
          currentUserId,
          conversationId,
          text,
          replyToId ?? 0,
          callback
        )
      )

      if (this.currentUserId !== currentUserId) return

      await this.applyMessageResponse(
        createdMessage,
        currentUserId,
        conversationId
      )

      // Conservé : le Core ne renvoie pas ici le compteur unread.
      await this.refreshConversationUnread(conversationId)
    } catch (error) {
      console.error('Erreur lors de l’envoi du message :', error)
    }
  }
  private async refreshConversationUnread(
    conversationId: number
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()
    const core = await this.getCore()

    const result = await this.getCoreConversations(
      core,
      currentUserId
    )

    if (this.currentUserId !== currentUserId) return

    const updatedConversation = result.find(
      (item) => Number(item.id) === conversationId
    )

    if (!updatedConversation) return

    const mapped = this.mapCoreConversation(updatedConversation)

    this.updateConversation(conversationId, {
      unread: mapped.unread,
      pinned: mapped.pinned,
      muted: mapped.muted,
      archived: mapped.archived,
      type: mapped.type,
      createdBy: mapped.createdBy,
      members: mapped.members,
    })
  }

  // =========================================================
  // EDIT MESSAGE
  // =========================================================

  edit(messageId: number, text: string): void {
    const cleanText = text.trim()

    if (!cleanText) return

    void this.editPersistedMessage(messageId, cleanText)
  }

  private async editPersistedMessage(
    messageId: number,
    newText: string
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()
    const core = await this.getCore()

    try {
      const updatedMessage = await this.call<CoreMessage>((callback) =>
        core.ngomaEditMessage(
          currentUserId,
          messageId,
          newText,
          callback
        )
      )

      if (this.currentUserId !== currentUserId) return

      await this.applyMessageResponse(
        updatedMessage,
        currentUserId,
        undefined,
        messageId
      )
    } catch (error) {
      console.error(
        'Erreur lors de la modification du message :',
        error
      )
    }
  }
  // =========================================================
  // DELETE MESSAGE
  // =========================================================

  remove(messageId: number): void {
    void this.removePersistedMessage(messageId)
  }

  private async removePersistedMessage(
    messageId: number
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()
    const core = await this.getCore()

    try {
      const deletedMessage = await this.call<CoreMessage>((callback) =>
        core.ngomaDeleteMessage(
          currentUserId,
          messageId,
          callback
        )
      )

      if (this.currentUserId !== currentUserId) return

      if (deletedMessage.deleted !== true) {
        throw new Error('INVALID_DELETE_MESSAGE_RESPONSE')
      }

      await this.applyMessageResponse(
        deletedMessage,
        currentUserId,
        undefined,
        messageId
      )
    } catch (error) {
      console.error(
        'Erreur lors de la suppression du message :',
        error
      )
    }
  }

  /**
   * Applique au cache un message renvoyé par Kotlin.
   * Ne crée jamais un cache partiel si l'historique n'a pas
   * encore été chargé. Attend une éventuelle lecture déjà en cours
   * pour éviter qu'une ancienne réponse écrase la mise à jour.
   */
  private async applyMessageResponse(
    item: CoreMessage,
    currentUserId: number,
    expectedConversationId?: number,
    expectedMessageId?: number
  ): Promise<void> {
    const mapped = this.mapCoreMessage(item)

    if (
      !Number.isInteger(mapped.id) ||
      mapped.id <= 0 ||
      !Number.isInteger(mapped.conversationId) ||
      mapped.conversationId <= 0 ||
      !Number.isFinite(mapped.time) ||
      (expectedConversationId !== undefined &&
        mapped.conversationId !== expectedConversationId) ||
      (expectedMessageId !== undefined &&
        mapped.id !== expectedMessageId)
    ) {
      throw new Error('INVALID_MESSAGE_MUTATION_RESPONSE')
    }

    const pendingRequest = this.inFlightMessages.get(
      mapped.conversationId
    )

    if (pendingRequest) {
      await pendingRequest.catch(() => undefined)
    }

    if (this.currentUserId !== currentUserId) return

    const existingMessages = this.cachedMessages.get(
      mapped.conversationId
    )

    // L'historique n'est pas chargé : ne pas marquer un tableau
    // incomplet comme étant l'historique complet.
    if (!existingMessages) return

    const index = existingMessages.findIndex(
      (message) => message.id === mapped.id
    )

    const updatedMessages = [...existingMessages]

    if (index >= 0) {
      updatedMessages[index] = mapped
    } else {
      updatedMessages.push(mapped)
    }

    // Le Core renvoie les messages dans l'ordre croissant des IDs.
    updatedMessages.sort((a, b) => a.id - b.id)

    this.cachedMessages.set(
      mapped.conversationId,
      updatedMessages
    )

    this.emit()
  }
  private findMessageConversation(
    messageId: number
  ): number | undefined {
    for (const [conversationId, items] of this.cachedMessages) {
      if (items.some((message) => message.id === messageId)) {
        return conversationId
      }
    }

    return undefined
  }

  // =========================================================
  // REACTIONS
  // =========================================================

  react(messageId: number, emoji: string): void {
    if (!emoji.trim()) return

    void this.togglePersistedReaction(messageId, emoji)
  }

  private async togglePersistedReaction(
    messageId: number,
    emoji: string
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()
    const core = await this.getCore()

    try {
      const updatedMessage = await this.call<CoreMessage>(
        (callback) =>
          core.ngomaToggleReaction(
            currentUserId,
            messageId,
            emoji,
            callback
          )
      )

      if (this.currentUserId !== currentUserId) return

      await this.applyMessageResponse(
        updatedMessage,
        currentUserId,
        undefined,
        messageId
      )
    } catch (error) {
      console.error(
        'Erreur lors de l’ajout ou du retrait de la réaction :',
        error
      )
    }
  }
  // =========================================================
  // MARK AS READ
  // =========================================================

  markRead(conversationId: number): void {
    void this.markConversationReadPersisted(conversationId)
  }

  private async markConversationReadPersisted(
    conversationId: number
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()
    const core = await this.getCore()

    try {
      const result = await this.call<CoreMarkReadResponse>(
        (callback) =>
          core.ngomaMarkConversationRead(
            currentUserId,
            conversationId,
            callback
          )
      )

      if (this.currentUserId !== currentUserId) return

      if (
        result.success !== true ||
        Number(result.conversationId) !== conversationId
      ) {
        throw new Error('INVALID_MARK_READ_RESPONSE')
      }

      this.updateConversation(conversationId, {
        unread: this.normalizeUnread(result.unread),
      })
    } catch (error) {
      console.error(
        'Erreur lors du marquage de la conversation comme lue :',
        error
      )
    }
  }

  // =========================================================
  // CONVERSATION PREFERENCES - TMODELER
  // =========================================================

  private async persistConversationPreference(
    conversationId: number,
    preference: ConversationPreference,
    value: boolean
  ): Promise<void> {
    const currentUserId = this.requireCurrentUser()

    if (
      !Number.isInteger(conversationId) ||
      conversationId <= 0
    ) {
      console.error(
        '[NGoma] Identifiant de conversation invalide :',
        conversationId
      )
      return
    }

    try {
      const core = await this.getCore()

      if (this.currentUserId !== currentUserId) return

      const savedConversation =
        await this.call<CoreConversation>((callback) =>
          core.ngomaSetConversationPreference(
            currentUserId,
            conversationId,
            preference,
            value,
            callback
          )
        )

      if (this.currentUserId !== currentUserId) return

      this.validatePreferenceResponse(
        savedConversation,
        conversationId,
        preference,
        value
      )

      // setConversationPreference() renvoie conversationJson()
      // avec les préférences de l'utilisateur déjà actualisées.
      this.updateLegacyPreference(
        currentUserId,
        conversationId,
        preference,
        value
      )

      const mapped = this.mapCoreConversation(savedConversation)

      this.updateConversation(conversationId, {
        pinned: mapped.pinned,
        muted: mapped.muted,
        archived: mapped.archived,
      })

      console.log(
        `[NGoma] Préférence ${preference} sauvegardée dans TModeler :`,
        {
          conversationId,
          value,
          userId: currentUserId,
        }
      )
    } catch (error) {
      console.error(
        `[NGoma] Échec de la sauvegarde TModeler pour ${preference} :`,
        error
      )
    }
  }
  setPinned(conversationId: number, value: boolean): void {
    void this.persistConversationPreference(
      conversationId,
      'PINNED',
      value
    )
  }

  setMuted(conversationId: number, value: boolean): void {
    void this.persistConversationPreference(
      conversationId,
      'MUTED',
      value
    )
  }

  setArchived(conversationId: number, value: boolean): void {
    void this.persistConversationPreference(
      conversationId,
      'ARCHIVED',
      value
    )
  }

  // =========================================================
  // LOCAL CACHE
  // =========================================================

  private updateConversation(
    conversationId: number,
    patch: Partial<Conversation>
  ): void {
    this.cachedConversations = this.cachedConversations.map(
      (conversation) =>
        conversation.id === conversationId
          ? { ...conversation, ...patch }
          : conversation
    )

    this.emit()
  }
}
