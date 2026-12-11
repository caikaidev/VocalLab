package im.kaiye.vocalab.ui

/** Only the explicit finish action routes captured audio. A review stays attached to its own turn. */
internal class DialogueSubmission<T : Any> {
    var pending: T? = null
        private set

    suspend fun finish(reviewId: String?, saveReview: (String) -> Unit, makeTurn: () -> T, send: suspend (T) -> Unit) {
        if (reviewId != null) {
            saveReview(reviewId)
            return
        }
        val turn = makeTurn()
        pending = turn
        send(turn)
    }

    fun clear() {
        pending = null
    }
}

// The recorder stops capturing samples at its limit. Consuming the buffer belongs to the next tap.
internal fun onDialogueMicTap(recording: Boolean, finish: () -> Unit, start: (onLimit: () -> Unit) -> Unit) {
    if (recording) finish() else start { }
}
