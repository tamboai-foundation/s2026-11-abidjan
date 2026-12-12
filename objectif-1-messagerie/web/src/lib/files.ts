export type FileAttachment = {
  name: string
  url: string
  type: string
  size: number
}

/** Encode a selected file as a data URL so its content survives a page reload. */
export function fileToDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader()
    reader.onload = () => {
      if (typeof reader.result === 'string') resolve(reader.result)
      else reject(new Error('FILE_READ_FAILED'))
    }
    reader.onerror = () => reject(reader.error ?? new Error('FILE_READ_FAILED'))
    reader.readAsDataURL(file)
  })
}
