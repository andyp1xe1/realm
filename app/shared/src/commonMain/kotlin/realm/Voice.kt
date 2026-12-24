// Recording a voice note, from the tap on the microphone to a file.
package realm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/** A recording under way. Ending it hands the device's [Recording] over once, so nothing can use that after it has ended. */
class Take(device: Recording) {
    private var device: Recording? = device

    val since = TimeSource.Monotonic.markNow()

    /** How loud it has been so far, 0 to 1, a step every [STEP_MILLIS], as Compose state. */
    val levels: List<Float> get() = measured
    private val measured = mutableStateListOf<Float>()

    /** Measures [levels] until it ends. */
    suspend fun listen() {
        var smooth = 0f
        while (true) {
            smooth = smooth * 0.35f + (device ?: return).level() * 0.65f
            measured += smooth.coerceIn(0f, 1f)
            delay(STEP_MILLIS)
        }
    }

    internal fun end(): Recording? = device.also { device = null }

    private companion object {
        const val STEP_MILLIS = 60L
    }
}

/**
 * The microphone of one feed. The recording outlives the composer, so looking elsewhere doesn't lose it, and is
 * dropped with [scope]. Call it on the UI thread.
 */
class Voice(private val platform: Platform, private val scope: CoroutineScope, private val say: (String) -> Unit) {
    var take by mutableStateOf<Take?>(null)
        private set
    private var starting = false
    private var watch: Job? = null

    fun start() {
        if (starting || take != null) return
        starting = true
        scope.launch {
            try {
                platform.player.pause()
                val device = platform.startRecording() ?: return@launch say("Can't use the microphone")
                val started = Take(device)
                take = started
                watch = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        started.listen()
                    } finally {
                        started.end()?.cancel()
                    }
                }
            } finally {
                starting = false
            }
        }
    }

    /** Ends the recording and hands its file to [use]. */
    fun finish(use: (LocalFile) -> Unit) {
        val ending = take ?: return
        val millis = ending.since.elapsedNow().inWholeMilliseconds
        val device = end() ?: return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val file = device.stop() ?: return@launch say("Nothing was recorded")
            platform.insides.put(file, Inside(millis, loudness = waveform(ending.levels.toList())))
            use(file)
        }
    }

    fun cancel() {
        val device = end() ?: return
        scope.launch(Dispatchers.IO) { device.cancel() }
    }

    private fun end(): Recording? = take?.end().also {
        take = null
        watch?.cancel()
        watch = null
    }
}
