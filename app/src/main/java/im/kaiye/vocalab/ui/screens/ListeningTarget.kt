package im.kaiye.vocalab.ui.screens

internal enum class ListeningSource(val title: String) { PHRASES("句集"), DAILY("精听") }

internal data class ListeningTarget(val source: ListeningSource, val playing: Boolean) {
    fun expanded(folded: ListeningSource?) = playing && source != folded
}

// Route chooses an idle entry point only. Never send the active transport to a different source.
internal fun listeningTarget(
    route: ListeningSource?,
    last: ListeningSource?,
    phrasesPlaying: Boolean,
    phrasesPaused: Boolean,
    dailyPlaying: Boolean,
    dailyPaused: Boolean,
    dailyAvailable: Boolean,
    blocked: Boolean
): ListeningTarget? {
    if (blocked || (phrasesPlaying && dailyPlaying)) return null
    if (phrasesPlaying) return ListeningTarget(ListeningSource.PHRASES, true)
    if (dailyPlaying) return ListeningTarget(ListeningSource.DAILY, true)
    val source = route ?: last ?: return null
    val available = when (source) {
        ListeningSource.DAILY -> dailyAvailable && (route != null || dailyPaused)
        ListeningSource.PHRASES -> phrasesPaused
    }
    return if (available) ListeningTarget(source, false) else null
}
