
import { useState, type FormEvent } from 'react'
import { accountBridge, type User } from '../lib/bridge'

export default function Auth({ onDone }: { onDone: (u: User) => void }) {
  const [register, setRegister] = useState(false)
  const [name, setName] = useState('')
  const [id, setId] = useState('')
  const [pwd, setPwd] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  async function submit(e: FormEvent) {
    e.preventDefault()

    if (busy) return

    setError('')
    setBusy(true)

    try {
      const user = register
        ? await accountBridge.register(name.trim(), id.trim(), pwd)
        : await accountBridge.login(id.trim(), pwd)

      if (!user) {
        throw new Error('AUTH_FAILED')
      }

      onDone(user)
    } catch (err) {
      const code = err instanceof Error ? err.message : ''

      switch (code) {
        case 'ACCOUNT_NOT_FOUND':
          setError('Aucun compte trouvé avec cet identifiant. Vérifiez vos informations ou créez un compte.')
          break

        case 'ACCOUNT_ALREADY_EXISTS':
          setError('Un compte existe déjà avec cet identifiant.')
          break

        case 'AUTH_FAILED':
          setError('Impossible de terminer l’authentification. Veuillez réessayer.')
          break

        default:
          console.error('Erreur d’authentification :', err)
          setError('Une erreur est survenue. Veuillez réessayer.')
      }
    } finally {
      setBusy(false)
    }
  }

  const input =
    'w-full rounded-xl border border-hairline px-4 py-3 text-sm outline-none focus:border-brand focus:ring-2 focus:ring-brand/20'

  return (
    <div className="h-full flex items-center justify-center bg-page p-4">
      <form
        onSubmit={submit}
        className="w-full max-w-sm bg-white rounded-3xl shadow-lg p-8 flex flex-col gap-4"
      >
        <h1 className="text-3xl font-extrabold text-brand">NGoma</h1>

        <p className="text-secondary text-sm -mt-2">
          {register ? 'Créer un compte' : 'Connexion'}
        </p>

        {register && (
          <input
            className={input}
            placeholder="Nom"
            value={name}
            onChange={(e) => {
              setName(e.target.value)
              setError('')
            }}
            required
          />
        )}

        <input
          className={input}
          placeholder="Téléphone ou e-mail"
          value={id}
          onChange={(e) => {
            setId(e.target.value)
            setError('')
          }}
          required
        />

        <input
          className={input}
          type="password"
          placeholder="Mot de passe"
          value={pwd}
          onChange={(e) => {
            setPwd(e.target.value)
            setError('')
          }}
          required
        />

        {error && (
          <div
            role="alert"
            className="rounded-xl border border-negative/30 bg-negative/5 px-4 py-3 text-sm text-negative"
          >
            {error}
          </div>
        )}

        <button
          type="submit"
          disabled={busy}
          className="rounded-xl bg-brand hover:bg-brand-dark text-white font-semibold py-3 disabled:opacity-60"
        >
          {busy
            ? 'Veuillez patienter...'
            : register
              ? "S'inscrire"
              : 'Se connecter'}
        </button>

        <button
          type="button"
          className="text-sm text-brand font-medium"
          onClick={() => {
            setRegister(!register)
            setError('')
          }}
        >
          {register ? "J'ai déjà un compte" : 'Créer un compte'}
        </button>

        <p className="text-xs text-secondary/70">
          Mode démo : les comptes sont enregistrés localement. La vérification
          réelle des mots de passe reste à implémenter.
        </p>
      </form>
    </div>
  )
}
