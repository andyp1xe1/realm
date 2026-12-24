// Android's side of a voice note: AAC in an .m4a, from MediaRecorder.
package realm.android

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import realm.LocalFile
import realm.Recording
import java.io.File
import kotlin.math.sqrt

internal class AndroidRecording private constructor(private val recorder: MediaRecorder, private val file: File) : Recording {
    /** 0 when the recorder can't say, as after the phone's media service restarts. */
    override fun level() = sqrt(runCatching { recorder.maxAmplitude }.getOrDefault(0) / 32767f)

    override suspend fun stop(): LocalFile? = withContext(NonCancellable + Dispatchers.IO) {
        val whole = runCatching { recorder.stop() }.isSuccess
        recorder.release()
        if (whole && file.length() > 0) TempFile(file, "audio/mp4") else null.also { file.delete() }
    }

    override fun cancel() {
        runCatching { recorder.reset() }
        recorder.release()
        file.delete()
    }

    companion object {
        /** Records into [file], or gives null when the microphone can't be used. Blocks. */
        fun start(context: Context, file: File): AndroidRecording? {
            @Suppress("DEPRECATION")
            val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            return runCatching {
                recorder.apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setAudioEncodingBitRate(96_000)
                    setAudioSamplingRate(44_100)
                    setOutputFile(file.absolutePath)
                    prepare()
                    start()
                }
                AndroidRecording(recorder, file)
            }.getOrElse {
                recorder.release()
                file.delete()
                null
            }
        }
    }
}
