// Android's player: ExoPlayer, streaming from the server a range at a time.
package realm.android

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import realm.ApiException
import realm.LocalFile
import realm.Playback
import realm.Player
import realm.Source
import realm.Track
import realm.jvm.download
import realm.jvm.openedFile
import java.io.File
import java.io.IOException
import androidx.media3.common.Player as Media3Player

/**
 * [uriOf] gives a file on this device as Android names it; files fetched whole are kept in [fetched]. When [silent], it
 * plays films over and over without sound, leaving what's heard alone.
 */
@OptIn(UnstableApi::class)
class AndroidPlayer(
    private val context: Context,
    private val fetched: File,
    private val silent: Boolean = false,
    private val uriOf: (LocalFile) -> Uri?,
) : Player {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var made: ExoPlayer? = null
    private var follow: Job? = null

    @Volatile private var auth: suspend () -> String? = { null }

    override var now by mutableStateOf<Playback?>(null)
        private set

    private fun exo(): ExoPlayer = made ?: ExoPlayer.Builder(context)
        .setLooper(Looper.getMainLooper())
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, kept())))
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), !silent)
        .setHandleAudioBecomingNoisy(!silent)
        .build()
        .also {
            if (silent) {
                it.volume = 0f
                it.repeatMode = Media3Player.REPEAT_MODE_ONE
                it.trackSelectionParameters =
                    it.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build()
            }
            it.addListener(Listener())
            made = it
        }

    /** What's streamed is kept as it comes, so playing it again, or over and over, asks the server for nothing. */
    private fun kept() = CacheDataSource.Factory()
        .setCache(MediaKept.of(context))
        .setUpstreamDataSourceFactory(web())
        .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    /** Every request asks for its own Authorization header, as a login may renew while something plays. */
    private fun web() = ResolvingDataSource.Factory(DefaultHttpDataSource.Factory()) { spec ->
        val header = try {
            runBlocking { auth() }
        } catch (e: ApiException) {
            throw IOException(e.message, e)
        }
        if (header == null) spec else spec.withAdditionalHeaders(mapOf("Authorization" to header))
    }

    private inner class Listener : Media3Player.Listener {
        override fun onEvents(player: Media3Player, events: Media3Player.Events) = publish()

        override fun onVideoSizeChanged(size: VideoSize) {
            if (size.height > 0) now?.ratio = size.width * size.pixelWidthHeightRatio / size.height
        }

        override fun onPlayerError(error: PlaybackException) = fail(
            when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
                -> "Can't reach the server"

                in IO_ERRORS -> "Can't get this file from the server"

                else -> "Can't play this kind of file"
            },
        )
    }

    private fun publish() {
        val exo = made ?: return
        val to = now ?: return
        if (to.error != null || exo.mediaItemCount == 0) return
        to.playing = exo.playWhenReady && exo.playbackState != Media3Player.STATE_ENDED
        to.waiting = exo.playWhenReady && exo.playbackState == Media3Player.STATE_BUFFERING
        to.duration = exo.duration.takeIf { it != C.TIME_UNSET }
        to.position = exo.currentPosition
    }

    private fun fail(why: String) {
        now?.run {
            error = why
            playing = false
            waiting = false
        }
    }

    override fun play(track: Track, at: Long) {
        stop()
        val playback = Playback(track)
        now = playback
        follow = scope.launch {
            try {
                val exo = exo()
                exo.setMediaItem(MediaItem.fromUri(uri(track)), at)
                exo.playWhenReady = playback.playing
                exo.prepare()
                while (true) {
                    publish()
                    delay(TICK_MILLIS)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e.message ?: "Can't play this file")
            }
        }
    }

    private suspend fun uri(track: Track): Uri = when (val source = track.source) {
        is Source.Here -> uriOf(source.file) ?: throw IOException("Can't read ${source.file.name}")

        is Source.There -> if (source.streams) {
            auth = source.auth
            Uri.parse(source.url)
        } else {
            val header = source.auth()
            val file = openedFile(fetched, source.url, track.name)
            withContext(Dispatchers.IO) { if (!file.exists()) download(source.url, header, file) }
            Uri.fromFile(file)
        }
    }

    override fun resume() {
        now?.playing = true
        val exo = made ?: return
        if (exo.playbackState == Media3Player.STATE_ENDED) exo.seekTo(0)
        exo.play()
    }

    override fun pause() {
        now?.playing = false
        made?.pause()
    }

    override fun seek(ms: Long) {
        made?.seekTo(ms)
        now?.position = ms
    }

    override fun stop() {
        follow?.cancel()
        now = null
        made?.run {
            stop()
            clearMediaItems()
        }
    }

    /** Lets go of the device's decoders for good. */
    fun release() {
        stop()
        scope.cancel()
        made?.release()
        made = null
    }

    @Composable
    override fun Picture(modifier: Modifier) {
        PlayerSurface(exo(), modifier, SURFACE_TYPE_TEXTURE_VIEW)
        val view = LocalView.current
        val awake = !silent && now?.playing == true
        DisposableEffect(view, awake) {
            view.keepScreenOn = awake
            onDispose { view.keepScreenOn = false }
        }
    }

    private companion object {
        const val TICK_MILLIS = 100L

        /** Media3's codes for trouble with reading, from its ERROR_CODE_IO_UNSPECIFIED up to its parsing errors. */
        val IO_ERRORS = PlaybackException.ERROR_CODE_IO_UNSPECIFIED until PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED
    }
}

/** Sound and film kept on this device, the least recently played going first. Only one may have the folder open, so the process shares it. */
@OptIn(UnstableApi::class)
private object MediaKept {
    private const val MOST = 500L * 1024 * 1024
    private var cache: SimpleCache? = null

    @Synchronized
    fun of(context: Context): SimpleCache = cache ?: context.applicationContext.let { app ->
        SimpleCache(File(app.cacheDir, "media"), LeastRecentlyUsedCacheEvictor(MOST), StandaloneDatabaseProvider(app)).also { cache = it }
    }
}
