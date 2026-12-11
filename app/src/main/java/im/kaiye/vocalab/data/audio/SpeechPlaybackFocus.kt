package im.kaiye.vocalab.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

// Owner changes and platform focus callbacks are serialized on the main thread.
internal class SpeechPlaybackFocus(private val request: (() -> Unit) -> (() -> Unit)?) {
    private var owner: Any? = null
    private var interrupt: (() -> Unit)? = null
    private var abandon: (() -> Unit)? = null
    private var intent = 0L
    fun newIntent(): Long = ++intent
    fun isLatest(ticket: Long) = ticket == intent

    fun acquire(onLoss: () -> Unit): Any? {
        newIntent()
        val old = interrupt
        owner?.let(::release)
        old?.invoke()
        val token = Any()
        owner = token
        interrupt = onLoss
        abandon = request {
            if (owner === token) {
                newIntent()
                release(token)
                onLoss()
            }
        }
        if (abandon == null) {
            release(token)
            return null
        }
        return token
    }

    fun release(token: Any) {
        if (owner !== token) return
        owner = null
        interrupt = null
        val previous = abandon
        abandon = null
        previous?.invoke()
    }

    companion object {
        internal fun interruptsSpeech(change: Int) = change == AudioManager.AUDIOFOCUS_LOSS ||
            change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK

        private var shared: SpeechPlaybackFocus? = null
        @Synchronized fun process(context: Context): SpeechPlaybackFocus = shared ?: run {
            val manager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val main = Handler(Looper.getMainLooper())
            SpeechPlaybackFocus { lost ->
                val listener = AudioManager.OnAudioFocusChangeListener { change ->
                    if (interruptsSpeech(change)) lost()
                }
                if (Build.VERSION.SDK_INT >= 26) {
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener(listener, main).build()
                    if (manager.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                        ({ manager.abandonAudioFocusRequest(req); Unit }) else null
                } else {
                    @Suppress("DEPRECATION")
                    if (manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) ==
                        AudioManager.AUDIOFOCUS_REQUEST_GRANTED) ({ manager.abandonAudioFocus(listener); Unit }) else null
                }
            }.also { shared = it }
        }
    }
}
