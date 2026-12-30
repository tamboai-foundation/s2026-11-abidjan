package ai.tambo.foundation.ngoma

/**
 * Référence d'un fichier : « media: » suivi d'un identifiant unique.
 * La base garde cette référence, jamais le contenu du fichier (voir src/lib/files.ts).
 */
internal object MediaRef {
    private val format = Regex("media:[0-9a-f-]{36}")

    fun isValid(value: String): Boolean = format.matches(value)
}
