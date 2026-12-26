package im.kaiye.vocalab.data.audio

import android.content.Context
import android.media.AudioManager
import androidx.test.core.app.ApplicationProvider
import im.kaiye.vocalab.data.model.PhraseLevel
import im.kaiye.vocalab.data.model.PracticePhrase
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SpeechPlaybackFocusTest {
    @Test fun pendingEarAudioCannotReclaimPlaybackAndLossNeverResumes() {
        val callbacks = mutableListOf<() -> Unit>()
        val focus = SpeechPlaybackFocus { loss -> callbacks.add(loss); ({ Unit }) }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gate = CompletableDeferred<Unit>()
        var plays = 0
        val backend = object : EarTrainingSpeechBackend {
            override suspend fun resolvePhraseAudio(phrase: PracticePhrase): ResolvedPhraseAudio {
                withContext(NonCancellable) { gate.await() }
                return ResolvedPhraseAudio.Pcm(byteArrayOf(1), "audio/wav", phrase.englishText, phrase.effectiveChunks)
            }
            override suspend fun playResolvedAudio(audio: ResolvedPhraseAudio, speed: SpeechSpeed) { plays++; awaitCancellation() }
            override fun stopActiveAudio() {}
            override fun clearSessionCache() {}
        }
        val phrase = PracticePhrase("id", PhraseLevel.ANCHOR, "例句", "A sentence.", "", "", "", "")
        val ear = EarTrainingPlaybackCoordinator(scope, backend, { listOf(phrase) }, {}, elapsedRealtimeMs = { 100L })
        ear.focus = focus
        val player = AudioPlayerManager(ApplicationProvider.getApplicationContext<Context>())
        player.focus = focus
        try {
            ear.play()
            ear.ensurePlaylistLoaded()
            ear.restoreCheckpointIfIdle()
            assertTrue(ear.state.value.isPlaying)
            player.prepare(scope, "demo", { fail(it) }) { awaitCancellation() }
            gate.complete(Unit)
            assertTrue(ear.state.value.isPaused)
            assertEquals(0, plays)
            callbacks.first().invoke()
            assertEquals("demo", player.playingKey.value)
            ear.play()
            assertNull(player.playingKey.value)
            assertEquals(1, plays)
            callbacks.last().invoke()
            assertTrue(ear.state.value.isPaused)
            assertEquals(0, ear.state.value.currentIndex)
            assertEquals(3, callbacks.size)
        } finally { player.release(); scope.cancel() }
    }

    @Test fun platformDuckTransientAndLossPauseTheRealForegroundPlayer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(AudioManager::class.java)
        val shadow = org.robolectric.Shadows.shadowOf(manager)
        val player = AudioPlayerManager(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            for (loss in listOf(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS)) {
                player.prepare(scope, "sample", { fail(it) }) { awaitCancellation() }
                val request = shadow.lastAudioFocusRequest
                assertTrue(request.audioFocusRequest.willPauseWhenDucked())
                assertEquals(android.media.AudioAttributes.CONTENT_TYPE_SPEECH, request.audioFocusRequest.audioAttributes.contentType)
                request.listener.onAudioFocusChange(loss)
                assertNull(player.playingKey.value)
                assertSame(request.audioFocusRequest, shadow.lastAbandonedAudioFocusRequest)
                request.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_GAIN)
                assertNull(player.playingKey.value)
            }
            shadow.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            var denied = false
            player.prepare(scope, "sample", { denied = true }) { fail("started without focus") }
            assertTrue(denied)
            assertNull(player.playingKey.value)
        } finally { player.release(); scope.cancel() }
    }

    @Test fun deniedFocusDoesNotStartAndStaleCommandsExpire() {
        val focus = SpeechPlaybackFocus { null }
        val ticket = focus.newIntent()
        assertNull(focus.acquire { fail("unexpected loss") })
        assertFalse(focus.isLatest(ticket))
        for (loss in listOf(AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)) assertTrue(SpeechPlaybackFocus.interruptsSpeech(loss))
        assertFalse(SpeechPlaybackFocus.interruptsSpeech(AudioManager.AUDIOFOCUS_GAIN))
    }
}
