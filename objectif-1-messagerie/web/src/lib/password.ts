export const MIN_PASSWORD_LENGTH = 8

// 600 000 tours : valeur conseillée par l'OWASP pour PBKDF2 avec SHA-256.
// Changer ce nombre change les empreintes : les comptes déjà créés ne pourraient plus se connecter.
const TOURS = 600_000

/** Un sel tiré au hasard, différent pour chaque compte. Il est enregistré à côté de l'empreinte. */
export function nouveauSel(): string {
  return crypto.randomUUID()
}

/**
 * Transforme le mot de passe en empreinte. On ne peut pas revenir de l'empreinte au mot de passe,
 * et la lenteur voulue du calcul décourage les essais en série.
 * Le sel est propre à chaque compte : deux comptes avec le même mot de passe ont deux empreintes différentes.
 * Web Crypto n'existe qu'en https ou sur localhost.
 */
export async function empreinte(motDePasse: string, sel: string): Promise<string> {
  const enc = new TextEncoder()
  const cle = await crypto.subtle.importKey('raw', enc.encode(motDePasse), 'PBKDF2', false, ['deriveBits'])
  const bits = await crypto.subtle.deriveBits(
    { name: 'PBKDF2', hash: 'SHA-256', salt: enc.encode(sel), iterations: TOURS }, cle, 256)
  return Array.from(new Uint8Array(bits)).map((o) => o.toString(16).padStart(2, '0')).join('')
}
