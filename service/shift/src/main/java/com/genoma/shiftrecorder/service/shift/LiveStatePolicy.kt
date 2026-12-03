package com.genoma.shiftrecorder.service.shift

/**
 * Fase dell'avvio della sessione libera.
 * [STARTING] e' l'attesa del motore: in questa fase lo stato live non e' vero.
 */
enum class LivePhase { IDLE, STARTING, RUNNING }

/**
 * Decisione pura di visibilita' dello stato live: nessuna dipendenza Android, testabile in JVM.
 *
 * Lo stato live e' attivo SOLO con motore confermato Started (fase [LivePhase.RUNNING] e gruppo
 * assegnato). Un gruppo impostato durante l'avvio non basta: senza questa regola la UI mostrava
 * "Registrazione in corso" mentre il microfono non era ancora partito (difetto R15).
 */
object LiveStatePolicy {

    data class View(
        val active: Boolean,
        val startedAtEpochMs: Long?,
        val title: String?,
        val parts: Int,
    )

    fun view(
        phase: LivePhase,
        groupId: String?,
        startedAtMs: Long,
        title: String?,
        parts: Int,
    ): View {
        val active = phase == LivePhase.RUNNING && groupId != null
        return if (active) {
            View(active = true, startedAtEpochMs = startedAtMs, title = title, parts = parts)
        } else {
            View(active = false, startedAtEpochMs = null, title = null, parts = 0)
        }
    }
}
