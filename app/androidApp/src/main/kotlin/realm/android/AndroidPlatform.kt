package realm.android

import android.Manifest
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import realm.AppVersion
import realm.ByteReader
import realm.FileType
import realm.Incoming
import realm.Insides
import realm.LocalFile
import realm.Platform
import realm.Prefs
import realm.Recording
import realm.Source
import realm.Updater
import realm.jvm.Dates
import realm.jvm.DiskCache
import realm.jvm.FileStore
import realm.jvm.JFile
import realm.jvm.ResultBridge
import realm.jvm.StreamReader
import realm.jvm.awaitRedirect
import realm.jvm.download
import realm.jvm.fileNameOf
import realm.jvm.guessMime
import realm.jvm.openedFile
import realm.jvm.writeAtomically
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.days

class AndroidPlatform(private val activity: ComponentActivity) : Platform {
    override val name = "android"
    override val canTakePhoto = true
    override val isForeground get() = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
    override val updater: Updater? = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName
        ?.takeIf { activity.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0 }
        ?.let(AppVersion::parse)?.let { AndroidUpdater(activity, it) }

    private val sp = activity.getSharedPreferences("realm", Context.MODE_PRIVATE)
    override val prefs = object : Prefs {
        override fun get(key: String) = sp.getString(key, null)
        override fun set(key: String, value: String?) {
            val e = sp.edit()
            if (value == null) e.remove(key) else e.putString(key, value)
            e.apply()
        }
    }

    private val incomingChannel = Channel<Incoming>(Channel.UNLIMITED)
    override val incoming: Flow<Incoming> = incomingChannel.receiveAsFlow()

    private val pick = activity.bridge(ActivityResultContracts.GetMultipleContents())
    private val photo = activity.bridge(ActivityResultContracts.TakePicture())
    private val permission = activity.bridge(ActivityResultContracts.RequestPermission())

    /** Deletes files opened, or photographed or recorded and never sent, more than a day ago. Blocks on disk. */
    fun sweepTempFiles() {
        val cutoff = System.currentTimeMillis() - 1.days.inWholeMilliseconds
        Temp.entries.forEach { temp ->
            File(activity.cacheDir, temp.dir).walkBottomUp().forEach { f ->
                if (f.isFile && f.lastModified() < cutoff) {
                    f.delete()
                } else if (f.isDirectory && f.list()?.isEmpty() == true) {
                    f.delete()
                }
            }
        }
    }

    fun handleShare(intent: Intent?) {
        intent ?: return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(intent.parcelable(Intent.EXTRA_STREAM))
            Intent.ACTION_SEND_MULTIPLE -> intent.parcelables(Intent.EXTRA_STREAM)
            else -> return
        }
        if (uris.isNotEmpty()) {
            incomingChannel.trySend(Incoming.Files(uris.map { UriFile(activity, it) }, text))
        } else if (!text.isNullOrBlank()) {
            incomingChannel.trySend(Incoming.Text(text))
        }
    }

    override suspend fun pickFiles(): List<LocalFile> = pick("*/*").map { UriFile(activity, it) }

    override suspend fun takePhoto(): LocalFile? {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = activity.tempFile(Temp.Camera, "IMG_$stamp.jpg")
        return if (photo(uriFor(file)) && file.length() > 0) TempFile(file, "image/jpeg") else null.also { file.delete() }
    }

    override suspend fun startRecording(): Recording? {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            if (!permission(Manifest.permission.RECORD_AUDIO)) return null
        }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val file = activity.tempFile(Temp.Voice, "voice_$stamp.m4a")
        return withContext(NonCancellable + Dispatchers.IO) { AndroidRecording.start(activity, file) }
    }

    override fun clipboardFiles(): List<LocalFile> {
        val clip = activity.getSystemService(ClipboardManager::class.java).primaryClip ?: return emptyList()
        return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri?.let { u -> UriFile(activity, u) } }
    }

    override fun copyText(text: String) {
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("realm", text))
    }

    override suspend fun save(url: String, auth: String?, name: String): String {
        val file = fileNameOf(name)
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle(file)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, file)
        auth?.let { req.addRequestHeader("Authorization", it) }
        activity.getSystemService(DownloadManager::class.java).enqueue(req)
        return "Downloading to Downloads/$file"
    }

    override suspend fun open(url: String, auth: String?, name: String, mime: String?, progress: (Float) -> Unit) {
        val file = openedFile(File(activity.cacheDir, Temp.Open.dir), url, name)
        withContext(Dispatchers.IO) { if (!file.exists()) download(url, auth, file, progress) }
        view(uriFor(file), mime, name)
    }

    override suspend fun open(file: LocalFile) {
        val uri = when (file) {
            is TempFile -> uriFor(file.file)

            else -> {
                val copy = openedFile(File(activity.cacheDir, Temp.Open.dir), "here:${System.identityHashCode(file)}", file.name)
                withContext(Dispatchers.IO) { file.reader().use { r -> writeAtomically(copy) { copyTo(it, r) } } }
                uriFor(copy)
            }
        }
        view(uri, file.mime, file.name)
    }

    private fun copyTo(path: Path, from: ByteReader) = Files.newOutputStream(path).use { out ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = from.read(buf, 0, buf.size)
            if (n < 0) break
            out.write(buf, 0, n)
        }
    }

    private fun uriFor(file: File) = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)

    /** Shows [uri] in the app for its type: [mime], else what [name] says when that tells nothing, else any app that takes files. */
    private fun view(uri: Uri, mime: String?, name: String) {
        val named = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: guessMime(name)
        val told = mime?.substringBefore(';')?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && it != "application/octet-stream" }
        for (type in listOfNotNull(told, named, "*/*").distinct()) {
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try {
                return activity.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                continue
            }
        }
        throw IOException("No app can open $name")
    }

    private fun uriOf(file: LocalFile): Uri? = when (file) {
        is TempFile -> Uri.fromFile(file.file)
        is UriFile -> file.uri
        else -> null
    }

    private val fetched = File(activity.cacheDir, Temp.Open.dir)
    override val player = AndroidPlayer(activity, fetched, uriOf = ::uriOf)
    override val preview = AndroidPlayer(activity, fetched, silent = true, ::uriOf)

    private var onScreen by mutableStateOf(false)
    private var free by mutableStateOf(false)
    override val autoplays get() = onScreen && free
    override val insides = Insides(this)
    override suspend fun lookInside(source: Source, type: FileType, loudness: Boolean) =
        lookInside(activity, source, type, loudness, ::uriOf)

    init {
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                private val network = activity.getSystemService(ConnectivityManager::class.java)
                private val watch = object : ConnectivityManager.NetworkCallback() {
                    override fun onCapabilitiesChanged(n: Network, now: NetworkCapabilities) {
                        free = now.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    }

                    override fun onLost(n: Network) {
                        free = false
                    }
                }

                override fun onStart(owner: LifecycleOwner) {
                    onScreen = true
                    network.registerDefaultNetworkCallback(watch)
                }

                override fun onStop(owner: LifecycleOwner) {
                    onScreen = false
                    network.unregisterNetworkCallback(watch)
                    player.pause()
                }

                override fun onDestroy(owner: LifecycleOwner) {
                    player.release()
                    preview.release()
                }
            },
        )
    }

    @Composable
    override fun FullScreen(wide: Boolean) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window ?: activity.window
        DisposableEffect(window) {
            val bars = WindowCompat.getInsetsController(window, window.decorView)
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
            onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
        }
        DisposableEffect(wide) {
            if (wide) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose { activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
        }
    }

    private val loginBack get() = "${activity.getString(R.string.login_scheme)}://back"

    override suspend fun authorize(url: String, port: Int, path: String) = awaitRedirect(port, path, loginBack) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            throw IOException("No browser to log in with")
        }
    }

    private val imageCache = DiskCache(File(activity.cacheDir, "images"), 150L * 1024 * 1024)
    override val cache = FileStore(File(activity.cacheDir, "data"))
    override fun cachedImage(key: String) = imageCache.get(key)
    override fun cacheImage(key: String, bytes: ByteArray) = imageCache.put(key, bytes)

    override fun decodeImage(bytes: ByteArray, maxSize: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val rotation = runCatching {
            when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        val out = if (rotation ==
            0f
        ) {
            bmp
        } else {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
        }
        return out.asImageBitmap()
    }

    override fun formatTime(epochMs: Long) = Dates.time(epochMs)
    override fun formatDay(epochMs: Long) = Dates.day(epochMs)
}

private enum class Temp(val dir: String) { Open("open"), Camera("camera"), Voice("voice") }

private fun Context.tempFile(temp: Temp, name: String) = File(File(cacheDir, temp.dir), name).apply { parentFile?.mkdirs() }

/** A photo or recording made only to be sent: gone once the app is done with it. */
internal class TempFile(val file: File, mime: String) : LocalFile by JFile(file, mime) {
    override fun finished() {
        file.delete()
    }
}

private class UriFile(private val context: Context, val uri: Uri) : LocalFile {
    override val name: String
    override val size: Long
    override val mime: String?

    init {
        var n: String? = null
        var s = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    n = c.getString(0)
                    if (!c.isNull(1)) s = c.getLong(1)
                }
            }
        }
        if (s < 0 && uri.scheme == "file") s = uri.path?.let { File(it).length() } ?: -1
        mime = context.contentResolver.getType(uri) ?: n?.let { guessMime(it) }
        name = n ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        size = s
    }

    override fun reader(): ByteReader = StreamReader(context.contentResolver.openInputStream(uri) ?: throw IOException("can't read $name"))
}

private fun <I, O> ComponentActivity.bridge(contract: ActivityResultContract<I, O>): suspend (I) -> O {
    val bridge = ResultBridge<O>()
    val launcher = registerForActivityResult(contract, bridge::deliver)
    return { input -> bridge.await { launcher.launch(input) } }
}

@Suppress("DEPRECATION")
private fun Intent.parcelable(key: String): Uri? =
    if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(key, Uri::class.java) else getParcelableExtra(key)

@Suppress("DEPRECATION")
private fun Intent.parcelables(key: String): List<Uri> =
    (if (Build.VERSION.SDK_INT >= 33) getParcelableArrayListExtra(key, Uri::class.java) else getParcelableArrayListExtra(key))
        ?: emptyList()
