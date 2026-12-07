package com.example.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val EAR_TRAINING_PREFS_NAME = "vocalab_ear_training_prefs"
const val KEY_EAR_TRAINING_TOTAL_SECONDS = "ear_training_total_seconds"

/**
 * Local-only persistence for cumulative Ear Training (磨耳朵) listening duration.
 * Intentionally isolated from PracticeSession and Firestore practice statistics.
 */
class EarTrainingStore internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(EAR_TRAINING_PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val _totalSeconds = MutableStateFlow(
        prefs.getLong(KEY_EAR_TRAINING_TOTAL_SECONDS, 0L).coerceAtLeast(0L)
    )
    val totalSeconds: StateFlow<Long> = _totalSeconds.asStateFlow()

    private val _totalMinutes = MutableStateFlow((_totalSeconds.value / 60L).toInt())
    val totalMinutes: StateFlow<Int> = _totalMinutes.asStateFlow()

    @Synchronized
    fun addListeningSeconds(deltaSeconds: Long): Long {
        if (deltaSeconds <= 0L) return _totalSeconds.value
        val updated = (_totalSeconds.value + deltaSeconds).coerceAtLeast(0L)
        prefs.edit().putLong(KEY_EAR_TRAINING_TOTAL_SECONDS, updated).apply()
        _totalSeconds.value = updated
        _totalMinutes.value = (updated / 60L).toInt()
        return updated
    }
}
