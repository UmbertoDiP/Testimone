package com.genoma.shiftrecorder.data.vault

import com.genoma.shiftrecorder.data.vault.crypto.SecureFileStore
import java.io.File

/**
 * Rinomino dei file gia' nel vault: il contenuto non si tocca.
 *
 * Il rinomino avviene solo quando il nome attuale e' un'etichetta generica e i metadati
 * permettono di scriverne una vera; prima e dopo si verifica lo SHA-256, e il sidecar `.enc`
 * si sposta insieme al file, altrimenti il vault non saprebbe piu' decifrarlo.
 */
object RecordingRenamer {

    data class Plan(val from: File, val to: File)

    data class Outcome(val ok: Boolean, val file: File, val reason: String)

    private val STAMP = Regex("\\d{8}-\\d{6}")
    private val SEGMENT = Regex("-s\\d+$")
    /** Marcatori di sorgente scritti dal registratore quando non c'era nessun contatto. */
    private val KIND_MARKER = Regex("(?i)^(ambient|voip|sim|rec)$")

    /**
     * Piano di rinomino, oppure null quando non serve o non si puo' fare in sicurezza:
     * nome gia' parlante, niente metadati nuovi, file di destinazione gia' occupato.
     */
    fun plan(
        current: File,
        contactName: String?,
        phoneNumber: String?,
        fallbackTitle: String?,
    ): Plan? {
        val name = current.name
        val dot = name.lastIndexOf('.')
        val base = if (dot <= 0) name else name.substring(0, dot)
        val extension = if (dot <= 0) "" else name.substring(dot)

        val hasStamp = base.contains('_') && STAMP.matches(base.substringBefore('_'))
        val stamp = if (hasStamp) base.substringBefore('_') else null
        val slugWithSegment = if (stamp != null) base.substringAfter('_') else base
        val segment = SEGMENT.find(slugWithSegment)?.value.orEmpty()
        val slug = slugWithSegment.removeSuffix(segment)

        // Nome gia' parlante: nessun rinomino, nessun rischio sui segmenti. Un nome che e'
        // solo il numero si completa con quello del contatto (stesso audio, nome migliore).
        val slugDigits = slug.filter { it.isDigit() }
        val slugIsNumberOnly = slugDigits.isNotEmpty() && slugDigits.length == slug.length
        val usefulName = contactName?.takeIf { !ContactLabels.isGeneric(it) }
        val ideal = ContactLabels.fileSlug(contactName, phoneNumber, fallbackTitle)
        val idealDigits = phoneNumber.orEmpty().filter { it.isDigit() }
        // Nome senza numero: se il numero ora si conosce, si aggiunge una volta sola.
        val slugIsNameOnly = usefulName != null && idealDigits.isNotEmpty() &&
            slug.equals(ContactLabels.fileSlug(contactName, null, fallbackTitle), ignoreCase = true)
        val renamable = ContactLabels.isGeneric(slug) ||
            KIND_MARKER.matches(slug) ||
            (slugIsNumberOnly && usefulName != null) ||
            slugIsNameOnly
        if (!renamable) return null

        // Senza nome ne' numero non c'e' niente di nuovo da scrivere.
        if (usefulName == null && idealDigits.isEmpty()) return null

        val targetName = buildString {
            if (stamp != null) append(stamp).append('_')
            append(ideal).append(segment).append(extension)
        }
        val target = File(current.parentFile, targetName)
        if (target.name == current.name || target.exists()) return null
        return Plan(current, target)
    }

    /**
     * Esegue il piano con verifica dell'hash: se qualcosa non torna, il file resta dov'era.
     * [hashOf] decide come leggere il contenuto (in chiaro o decifrato dal vault).
     */
    fun apply(
        plan: Plan,
        expectedSha256: String?,
        hashOf: (File) -> String,
    ): Outcome {
        val from = plan.from
        if (!from.isFile) return Outcome(false, from, "file assente")
        val before = runCatching { hashOf(from) }.getOrNull()
            ?: return Outcome(false, from, "hash non leggibile")
        if (!expectedSha256.isNullOrBlank() && !before.equals(expectedSha256, ignoreCase = true)) {
            return Outcome(false, from, "hash diverso dal vault")
        }

        val sidecar = SecureFileStore.sidecarFor(from)
        val sidecarTarget = SecureFileStore.sidecarFor(plan.to)
        val hasSidecar = sidecar.isFile

        if (!from.renameTo(plan.to)) return Outcome(false, from, "rinomina non riuscita")
        if (hasSidecar && !sidecar.renameTo(sidecarTarget)) {
            from.renameTo(plan.from)
            return Outcome(false, plan.from, "rinomina del sidecar non riuscita")
        }

        val after = runCatching { hashOf(plan.to) }.getOrNull()
        if (after != before) {
            plan.to.renameTo(plan.from)
            if (hasSidecar) sidecarTarget.renameTo(sidecar)
            return Outcome(false, plan.from, "hash cambiato dopo il rinomino")
        }
        return Outcome(true, plan.to, "rinominato")
    }
}
