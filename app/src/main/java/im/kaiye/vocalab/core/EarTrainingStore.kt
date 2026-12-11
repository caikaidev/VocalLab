package im.kaiye.vocalab.core

import android.content.Context
import android.content.SharedPreferences
import im.kaiye.vocalab.data.audio.EarTrainingCategory
import im.kaiye.vocalab.data.audio.EarTrainingCheckpoint
import im.kaiye.vocalab.data.audio.EarTrainingCheckpointStorage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val EAR_TRAINING_PREFS_NAME = "vocalab_ear_training_prefs"
const val KEY_EAR_TRAINING_TOTAL_SECONDS = "ear_training_total_seconds"
const val KEY_EAR_TRAINING_CHECKPOINT_CATEGORY = "ear_training_checkpoint_category"
const val KEY_EAR_TRAINING_CHECKPOINT_SHUFFLE = "ear_training_checkpoint_shuffle"
const val KEY_EAR_TRAINING_CHECKPOINT_INDEX = "ear_training_checkpoint_index"
const val KEY_EAR_TRAINING_CHECKPOINT_FINGERPRINT = "ear_training_checkpoint_fingerprint"
const val KEY_EAR_TRAINING_CHECKPOINT_PHRASE_ID = "ear_training_checkpoint_phrase_id"

/**
 * Local-only persistence for Ear Training (磨耳朵) listening duration and playback resume checkpoint.
 * Intentionally isolated from PracticeSession and Firestore practice statistics.
 */
class EarTrainingStore internal constructor(
    private val prefs: SharedPreferences
) : EarTrainingCheckpointStorage {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(EAR_TRAINING_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _totalSeconds = MutableStateFlow(
        prefs.getLong(KEY_EAR_TRAINING_TOTAL_SECONDS, 0L).coerceAtLeast(0L)
    )
    val totalSeconds: StateFlow<Long> = _totalSeconds.asStateFlow()

    private val _totalMinutes = MutableStateFlow((_totalSeconds.value / 60L).toInt())
    val totalMinutes: StateFlow<Int> = _totalMinutes.asStateFlow()

    private val _checkpoint = MutableStateFlow(readCheckpointFromPrefs())
    val checkpoint: StateFlow<EarTrainingCheckpoint?> = _checkpoint.asStateFlow()

    @Synchronized
    fun addListeningSeconds(deltaSeconds: Long): Long {
        if (deltaSeconds <= 0L) return _totalSeconds.value
        val updated = (_totalSeconds.value + deltaSeconds).coerceAtLeast(0L)
        prefs.edit().putLong(KEY_EAR_TRAINING_TOTAL_SECONDS, updated).apply()
        _totalSeconds.value = updated
        _totalMinutes.value = (updated / 60L).toInt()
        return updated
    }

    @Synchronized
    override fun loadCheckpoint(): EarTrainingCheckpoint? {
        val loaded = readCheckpointFromPrefs()
        _checkpoint.value = loaded
        return loaded
    }

    @Synchronized
    override fun saveCheckpoint(checkpoint: EarTrainingCheckpoint) {
        if (checkpoint.currentIndex < 0 || checkpoint.playlistFingerprint.isBlank()) {
            clearCheckpoint()
            return
        }
        prefs.edit()
            .putString(KEY_EAR_TRAINING_CHECKPOINT_CATEGORY, checkpoint.category.name)
            .putBoolean(KEY_EAR_TRAINING_CHECKPOINT_SHUFFLE, checkpoint.shuffleEnabled)
            .putInt(KEY_EAR_TRAINING_CHECKPOINT_INDEX, checkpoint.currentIndex)
            .putString(KEY_EAR_TRAINING_CHECKPOINT_FINGERPRINT, checkpoint.playlistFingerprint)
            .apply {
                val phraseId = checkpoint.currentPhraseId?.takeIf { it.isNotBlank() }
                if (phraseId != null) {
                    putString(KEY_EAR_TRAINING_CHECKPOINT_PHRASE_ID, phraseId)
                } else {
                    remove(KEY_EAR_TRAINING_CHECKPOINT_PHRASE_ID)
                }
            }
            .apply()
        _checkpoint.value = checkpoint
    }

    @Synchronized
    override fun clearCheckpoint() {
        prefs.edit()
            .remove(KEY_EAR_TRAINING_CHECKPOINT_CATEGORY)
            .remove(KEY_EAR_TRAINING_CHECKPOINT_SHUFFLE)
            .remove(KEY_EAR_TRAINING_CHECKPOINT_INDEX)
            .remove(KEY_EAR_TRAINING_CHECKPOINT_FINGERPRINT)
            .remove(KEY_EAR_TRAINING_CHECKPOINT_PHRASE_ID)
            .apply()
        _checkpoint.value = null
    }

    private fun readCheckpointFromPrefs(): EarTrainingCheckpoint? {
        val categoryName = prefs.getString(KEY_EAR_TRAINING_CHECKPOINT_CATEGORY, null) ?: return null
        val category = EarTrainingCategory.entries.firstOrNull { it.name == categoryName } ?: return null
        val fingerprint = prefs.getString(KEY_EAR_TRAINING_CHECKPOINT_FINGERPRINT, null)
            ?.takeIf { it.isNotBlank() } ?: return null
        val index = prefs.getInt(KEY_EAR_TRAINING_CHECKPOINT_INDEX, -1)
        if (index < 0) return null
        val shuffle = prefs.getBoolean(KEY_EAR_TRAINING_CHECKPOINT_SHUFFLE, false)
        val phraseId = prefs.getString(KEY_EAR_TRAINING_CHECKPOINT_PHRASE_ID, null)
            ?.takeIf { it.isNotBlank() }
        return EarTrainingCheckpoint(
            category = category,
            shuffleEnabled = shuffle,
            currentIndex = index,
            playlistFingerprint = fingerprint,
            currentPhraseId = phraseId
        )
    }
}
