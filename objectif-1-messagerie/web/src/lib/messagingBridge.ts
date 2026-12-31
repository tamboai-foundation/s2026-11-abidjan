import {
  addMemberInCore,
  createConversationInCore,
  deleteMessageInCore,
  editMessageInCore,
  isTModelerReady,
  leaveConversationInCore,
  listConversationsFromCore,
  listMembersFromCore,
  listMessagesFromCore,
  markConversationReadInCore,
  onTModelerReady,
  reactToMessageInCore,
  removeMemberInCore,
  sendMessageInCore,
  updateConversationPreferenceInCore,
} from './tm'
import type { AccountBridge, Conversation, ConversationMember, Message, MessagingBridge } from './types'
import { deleteUnusedMedia, saveMedia } from './files'

type AccountSession = Pick<AccountBridge, 'getCurrentUserId' | 'subscribe'>

export class MessagingBridgeTModeler implements MessagingBridge {
  private listeners = new Set<() => void>()
  private conversationsCache: Conversation[] = []
  private messagesCache = new Map<number, Message[]>()
  private loadedConversationIds = new Set<number>()
  private loadingConversationIds = new Set<number>()
  private currentUserId: number | null
  private sessionEpoch = 0

  constructor(private readonly account: AccountSession) {
    this.currentUserId = account.getCurrentUserId()
    account.subscribe(() => {
      const nextUserId = account.getCurrentUserId()
      if (nextUserId !== this.currentUserId) {
        this.currentUserId = nextUserId
        this.sessionEpoch += 1
        this.messagesCache.clear()
        this.loadedConversationIds.clear()
        this.loadingConversationIds.clear()
      }
      void this.refreshConversations()
    })
    onTModelerReady(() => {
      void this.refreshConversations()
    })
  }

  private emit() {
    this.listeners.forEach((listener) => listener())
  }

  private async refreshConversations() {
    const userId = this.account.getCurrentUserId()
    if (userId === null || !isTModelerReady()) {
      this.conversationsCache = []
      this.messagesCache.clear()
      this.loadedConversationIds.clear()
      this.emit()
      return
    }

    const conversations = await listConversationsFromCore()
    if (conversations === null || this.account.getCurrentUserId() !== userId) return

    this.currentUserId = userId
    this.conversationsCache = conversations
    const conversationIds = new Set(conversations.map((conversation) => conversation.id))
    for (const conversationId of this.messagesCache.keys()) {
      if (!conversationIds.has(conversationId)) {
        this.messagesCache.delete(conversationId)
        this.loadedConversationIds.delete(conversationId)
      }
    }
    this.emit()

    conversations.forEach((conversation) => {
      if (!this.loadedConversationIds.has(conversation.id)) {
        void this.refreshMessages(conversation.id)
      }
    })
  }

  private async refreshMessages(conversationId: number) {
    if (this.loadingConversationIds.has(conversationId) || !isTModelerReady()) return
    this.loadingConversationIds.add(conversationId)
    const requestedUserId = this.account.getCurrentUserId()
    const requestedSessionEpoch = this.sessionEpoch

    try {
      const messages = await listMessagesFromCore(conversationId)
      if (
        messages !== null &&
        this.account.getCurrentUserId() === requestedUserId &&
        this.sessionEpoch === requestedSessionEpoch
      ) {
        this.messagesCache.set(conversationId, messages)
        this.loadedConversationIds.add(conversationId)
        this.emit()
      }
    } finally {
      if (this.sessionEpoch === requestedSessionEpoch) {
        this.loadingConversationIds.delete(conversationId)
      }
    }
  }

  private applyConversations(conversations: Conversation[] | null) {
    if (conversations === null) return
    this.conversationsCache = conversations
    this.emit()
  }

  private applyMessages(conversationId: number, messages: Message[] | null) {
    if (messages === null) return
    this.messagesCache.set(conversationId, messages)
    this.loadedConversationIds.add(conversationId)
    this.emit()
  }

  private findConversationIdForMessage(messageId: number): number | null {
    for (const [conversationId, messages] of this.messagesCache.entries()) {
      if (messages.some((message) => message.id === messageId)) return conversationId
    }
    return null
  }

  private findMessage(messageId: number): Message | undefined {
    for (const messages of this.messagesCache.values()) {
      const found = messages.find((message) => message.id === messageId)
      if (found) return found
    }
    return undefined
  }

  private applyMessageResult(messages: Message[] | null, fallbackConversationId: number | null) {
    if (messages === null) return
    const conversationId = messages[0]?.conversationId ?? fallbackConversationId
    if (conversationId !== null) this.applyMessages(conversationId, messages)
    void this.refreshConversations()
  }

  subscribe(listener: () => void) {
    this.listeners.add(listener)
    return () => this.listeners.delete(listener)
  }

  conversations(): Conversation[] {
    return this.conversationsCache
  }

  messages(conversationId: number): Message[] {
    if (!this.loadedConversationIds.has(conversationId)) {
      void this.refreshMessages(conversationId)
    }
    return this.messagesCache.get(conversationId) ?? []
  }

  lastMessage(conversationId: number): Message | undefined {
    return [...this.messages(conversationId)].reverse().find((message) => !message.deleted)
  }

  send(
    conversationId: number,
    text: string,
    options?: { replyToId?: number; attachment?: File },
  ): void {
    if (!isTModelerReady()) return
    const send = async () => {
      const attachment = options?.attachment
        ? {
            name: options.attachment.name,
            url: await saveMedia(options.attachment),
            type: options.attachment.type,
            size: options.attachment.size,
          }
        : undefined
      const messages = await sendMessageInCore(conversationId, text, {
        replyToId: options?.replyToId,
        attachment,
      })
      // Message refusé : son fichier ne servira à personne.
      if (messages === null && attachment) await deleteUnusedMedia(attachment.url)
      this.applyMessageResult(messages, conversationId)
    }
    void send().catch((error) => console.error('Could not send the message:', error))
  }

  edit(messageId: number, text: string): void {
    if (!isTModelerReady()) return
    const conversationId = this.findConversationIdForMessage(messageId)
    void editMessageInCore(messageId, text).then((messages) => {
      this.applyMessageResult(messages, conversationId)
    })
  }

  remove(messageId: number): void {
    if (!isTModelerReady()) return
    const conversationId = this.findConversationIdForMessage(messageId)
    const attachment = this.findMessage(messageId)?.attachment
    const remove = async () => {
      const messages = await deleteMessageInCore(messageId)
      this.applyMessageResult(messages, conversationId)
      const deleted = messages?.some((message) => message.id === messageId && message.deleted)
      if (attachment && deleted) await deleteUnusedMedia(attachment.url)
    }
    void remove().catch((error) => console.error('Could not remove the message:', error))
  }

  react(messageId: number, emoji: string): void {
    if (!isTModelerReady()) return
    const conversationId = this.findConversationIdForMessage(messageId)
    void reactToMessageInCore(messageId, emoji).then((messages) => {
      this.applyMessageResult(messages, conversationId)
    })
  }

  markRead(conversationId: number): void {
    if (!isTModelerReady()) return
    void markConversationReadInCore(conversationId).then((conversations) => {
      this.applyConversations(conversations)
    })
  }

  setPinned(conversationId: number, value: boolean): void {
    this.updatePreference(conversationId, 'pinned', value)
  }

  setMuted(conversationId: number, value: boolean): void {
    this.updatePreference(conversationId, 'muted', value)
  }

  setArchived(conversationId: number, value: boolean): void {
    this.updatePreference(conversationId, 'archived', value)
  }

  private updatePreference(
    conversationId: number,
    preference: 'pinned' | 'muted' | 'archived',
    value: boolean,
  ) {
    if (!isTModelerReady()) return
    void updateConversationPreferenceInCore(conversationId, preference, value).then((conversations) => {
      this.applyConversations(conversations)
    })
  }

  async createConversation(title: string, participantId?: number): Promise<number> {
    const conversationId = await createConversationInCore(title, participantId)
    if (conversationId === null) throw new Error('CONVERSATION_CREATE_FAILED')

    await this.refreshConversations()
    await this.refreshMessages(conversationId)
    return conversationId
  }

  async members(conversationId: number): Promise<ConversationMember[]> {
    const members = await listMembersFromCore(conversationId)
    if (members === null) throw new Error('MEMBERS_LOAD_FAILED')
    return members
  }

  async addMember(conversationId: number, userId: number): Promise<ConversationMember[]> {
    const members = await addMemberInCore(conversationId, userId)
    if (members === null) throw new Error('MEMBER_ADD_FAILED')
    return members
  }

  async removeMember(conversationId: number, userId: number): Promise<ConversationMember[]> {
    const members = await removeMemberInCore(conversationId, userId)
    if (members === null) throw new Error('MEMBER_REMOVE_FAILED')
    return members
  }

  async leave(conversationId: number): Promise<void> {
    const conversations = await leaveConversationInCore(conversationId)
    if (conversations === null) throw new Error('CONVERSATION_LEAVE_FAILED')
    this.messagesCache.delete(conversationId)
    this.loadedConversationIds.delete(conversationId)
    this.applyConversations(conversations)
  }
}
