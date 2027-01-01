import { openDatabase } from './database'
import { MIN_PASSWORD_LENGTH, empreinte, nouveauSel } from './password'
import type { AccountBridge, User } from './types'

type NgomaCore = {
  ngomaDbVersion: () => number
  ngomaInit: (dbName: string) => boolean
  ngomaRestoreSession: (callback: (json: string) => void) => void
  ngomaRegister: (
    name: string,
    identifier: string,
    passwordSalt: string,
    passwordHash: string,
    callback: (json: string) => void
  ) => void
  ngomaPasswordSalt: (identifier: string, callback: (json: string) => void) => void
  ngomaLogin: (
    identifier: string,
    passwordHash: string,
    callback: (json: string) => void
  ) => void
  ngomaGetUsers: (query: string, callback: (json: string) => void) => void
  ngomaGetUser: (id: number, callback: (json: string) => void) => void
  ngomaUpdateUser: (
    id: number,
    name: string,
    bio: string,
    callback: (json: string) => void
  ) => void
  ngomaDeleteUser: (id: number, callback: (json: string) => void) => void
  ngomaLogout: (callback: (json: string) => void) => void
}

type CoreModule = NgomaCore & {
  default?: NgomaCore
}

export class AccountBridgeTModeler implements AccountBridge {
  private corePromise: Promise<NgomaCore> | null = null
  private currentUser: User | null = null
  private cachedUsers: User[] = []
  private listeners = new Set<() => void>()

  getCurrentUserId(): number | null {
    return this.currentUser?.id ?? null
  }

  private emit() {
    this.listeners.forEach((listener) => listener())
  }

  subscribe(listener: () => void) {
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

  private async loadCore(): Promise<NgomaCore> {
    const load = Object.values(
      import.meta.glob<{ default?: unknown }>('../core/ngoma-core-web-wasm-js.mjs'),
    )[0]
    if (!load) {
      throw new Error('TMODELER_CORE_NOT_FOUND')
    }
    const module = (await load()) as unknown as CoreModule

    const core = module.default ?? module

    if (!openDatabase(core)) {
      throw new Error('TMODELER_INITIALIZATION_FAILED')
    }

    return core
  }

  private call<T>(
    start: (callback: (json: string) => void) => void
  ): Promise<T> {
    return new Promise((resolve, reject) => {
      try {
        start((json) => {
          if (!json) {
            resolve(null as T)
            return
          }

          try {
            const value = JSON.parse(json)

            if (value && typeof value.error === 'string') {
              reject(new Error(value.error))
              return
            }

            resolve(value as T)
          } catch (error) {
            reject(error)
          }
        })
      } catch (error) {
        reject(error)
      }
    })
  }

  private async refreshUsers() {
    const core = await this.getCore()

    this.cachedUsers = await this.call<User[]>((callback) =>
      core.ngomaGetUsers('', callback)
    )

    this.emit()
  }

  async restoreSession(): Promise<User | null> {
    const core = await this.getCore()

    try {
      this.currentUser = await this.call<User | null>((callback) =>
        core.ngomaRestoreSession(callback)
      )
    } catch (error) {
      console.warn('Session restore failed; continuing as signed out.', error)
      this.currentUser = null
    }

    try {
      await this.refreshUsers()
    } catch (error) {
      console.warn('Unable to refresh users after session restore.', error)
      this.cachedUsers = []
    }
    return this.currentUser
  }

  async login(identifier: string, password: string): Promise<User> {
    const core = await this.getCore()

    const { salt } = await this.call<{ salt: string }>((callback) =>
      core.ngomaPasswordSalt(identifier, callback)
    )
    // Compte inconnu : on fait le même calcul avec un sel au hasard, et login() refuse.
    const fingerprint = await empreinte(password, salt || nouveauSel())
    const user = await this.call<User>((callback) =>
      core.ngomaLogin(identifier, fingerprint, callback)
    )

    this.currentUser = user
    await this.refreshUsers()

    return user
  }

  async register(
    name: string,
    identifier: string,
    password: string
  ): Promise<User> {
    const core = await this.getCore()

    if (password.length < MIN_PASSWORD_LENGTH) throw new Error('WEAK_PASSWORD')
    const salt = nouveauSel()
    const fingerprint = await empreinte(password, salt)
    const user = await this.call<User>((callback) =>
      core.ngomaRegister(name, identifier, salt, fingerprint, callback)
    )

    this.currentUser = user
    await this.refreshUsers()

    return user
  }

  async logout(): Promise<void> {
    const core = await this.getCore()

    await this.call<{ success: boolean }>((callback) =>
      core.ngomaLogout(callback)
    )

    this.currentUser = null
    this.emit()
  }

  users(query = ''): User[] {
    const cleanQuery = query.trim().toLowerCase()

    return this.cachedUsers.filter((user) => {
      return (
        !cleanQuery ||
        user.name.toLowerCase().includes(cleanQuery) ||
        (user.bio ?? '').toLowerCase().includes(cleanQuery)
      )
    })
  }

  user(id: number): User | undefined {
    return this.cachedUsers.find((user) => user.id === id)
  }

  updateProfile(patch: { name?: string; bio?: string }): void {
    if (!this.currentUser) return

    void this.updateProfileAsync(patch).catch((error) => {
      console.error('Account profile update failed:', error)
    })
  }

  private async updateProfileAsync(
    patch: { name?: string; bio?: string }
  ): Promise<void> {
    if (!this.currentUser) return

    const currentUserId = this.currentUser.id
    const core = await this.getCore()

    const updatedUser = await this.call<User>((callback) =>
      core.ngomaUpdateUser(
        currentUserId,
        patch.name ?? this.currentUser!.name,
        patch.bio ?? this.currentUser!.bio ?? '',
        callback
      )
    )

    this.currentUser = updatedUser
    await this.refreshUsers()
  }

  async deleteAccount(): Promise<void> {
    if (!this.currentUser) return

    const currentUserId = this.currentUser.id
    const core = await this.getCore()

    await this.call<{ success: boolean }>((callback) =>
      core.ngomaDeleteUser(currentUserId, callback)
    )

    this.cachedUsers = this.cachedUsers.filter(
      (user) => user.id !== currentUserId
    )

    this.currentUser = null
    this.emit()
  }
}
