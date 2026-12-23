// Recording a voice note, from the tap on the microphone to a file.
package realm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

/** A recording under way. Ending it hands the device's [Recording] over once, so nothing can use that after it has ended. */
class Take(device: Recording) {
    private var device: Recording? = device

    val since = TimeSource.Monotonic.markNow()

    /** Peak level 0..1 since the last call; 0 once it has ended. */
    fun level(): Float = device?.level() ?: 0f

    internal fun end(): Recording? = device.also { device = null }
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
                        awaitCancellation()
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
        val device = end() ?: return
        scope.launch(start = CoroutineStart.UNDISPATCHED) { device.stop()?.let(use) ?: say("Nothing was recorded") }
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
