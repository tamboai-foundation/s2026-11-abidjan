export const MIN_PASSWORD_LENGTH = 8

// 600 000 tours : valeur conseillée par l'OWASP pour PBKDF2 avec SHA-256.
const ITERATIONS = 600_000

/** Même règle que normalizeIdentifier() dans AccountCore.kt. */
export function normalizeIdentifier(identifier: string): string {
  return identifier.replace(/\s+/g, '').toLowerCase()
}

/**
 * Transforme le mot de passe en empreinte. On ne peut pas revenir de l'empreinte au mot de passe,
 * et la lenteur voulue du calcul décourage les essais en série.
 * Le sel contient l'identifiant : deux comptes avec le même mot de passe ont deux empreintes différentes.
 * Web Crypto n'existe qu'en https ou sur localhost.
 */
export async function passwordFingerprint(identifier: string, password: string): Promise<string> {
  const encoder = new TextEncoder()
  const key = await crypto.subtle.importKey('raw', encoder.encode(password), 'PBKDF2', false, ['deriveBits'])
  const bits = await crypto.subtle.deriveBits(
    {
      name: 'PBKDF2',
      hash: 'SHA-256',
      salt: encoder.encode(`ngoma:${normalizeIdentifier(identifier)}`),
      iterations: ITERATIONS,
    },
    key,
    256,
  )
  return Array.from(new Uint8Array(bits), (byte) => byte.toString(16).padStart(2, '0')).join('')
}
