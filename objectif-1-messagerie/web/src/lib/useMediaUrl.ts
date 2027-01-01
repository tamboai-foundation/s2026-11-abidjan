import { useEffect, useState } from 'react'
import { mediaObjectUrl } from './files'

/** Adresse affichable d'un fichier : undefined pendant la lecture, null si le fichier est introuvable. */
export function useMediaUrl(reference: string | undefined): string | null | undefined {
  const [state, setState] = useState<{ reference: string; url: string | null }>()

  useEffect(() => {
    if (!reference) return
    let active = true
    const show = (url: string | null) => {
      if (active) setState({ reference, url })
    }
    mediaObjectUrl(reference).then(show, () => show(null))
    return () => {
      active = false
    }
  }, [reference])

  if (!reference) return null
  return state?.reference === reference ? state.url : undefined
}
