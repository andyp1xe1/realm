// What's inside a file, read once and kept on disk: how long it plays, its title, a film's picture, how loud it is over time.
package realm

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** What could be read of a file; everything is null when nothing could. */
class Inside(
    val millis: Long? = null,
    val title: String? = null,
    val artist: String? = null,
    /** A film's width over its height, the way up it was held. */
    val ratio: Float? = null,
    /** A film's picture, as a JPEG the way up it was held. */
    val frame: ByteArray? = null,
    /** From [waveform]. */
    val loudness: List<Float>? = null,
)

/**
 * How loud a sound is over its length, in [WAVE] steps from 0 to 1, given in order the square roots of how far it swings,
 * as [Recording.level] gives them; null without any. The loudest tenth counts as 1, so that one bang leaves the rest in sight.
 */
fun waveform(levels: List<Float>): List<Float>? {
    if (levels.isEmpty()) return null
    val steps = List(WAVE) { i ->
        val from = i * levels.size / WAVE
        val to = maxOf(from + 1, (i + 1) * levels.size / WAVE)
        levels.subList(from, to).map { it * it }.average().toFloat()
    }
    val loudest = steps.sorted()[WAVE * 9 / 10]
    return if (loudest < SILENT) steps.map { 0f } else steps.map { (it / loudest).coerceIn(0f, 1f) }
}

private const val WAVE = 80
private const val SILENT = 0.0005f

/** What's inside files, by item id or [LocalFile], for every feed and tile on this device. Call it on the UI thread. */
class Insides(private val platform: Platform) {
    private class Found(val inside: Inside, val frame: ImageBitmap?)

    private val found = mutableStateMapOf<Any, Found>()
    private val order = ArrayDeque<Any>()
    private val looking = mutableSetOf<Any>()
    private val gate = Semaphore(AT_ONCE)

    private val ratios: LinkedHashMap<String, Float> by lazy {
        platform.cache.get(RATIOS).orEmpty().lines().mapNotNull { l ->
            l.substringAfter(' ').toFloatOrNull()?.let { l.substringBefore(' ') to it }
        }.toMap(LinkedHashMap())
    }

    operator fun get(key: Any): Inside? = found[key]?.inside

    fun frame(key: Any): ImageBitmap? = found[key]?.frame

    /** The width over the height of the picture or film with [key], known from last time before anything of it is read. */
    fun ratio(key: Any): Float? = found[key]?.inside?.ratio ?: ratios[key]

    /**
     * Finds out what's inside the file with [key]: from disk, else by [read]ing it, unless that's null. Waits a moment
     * first, so what's scrolled past isn't read. With [glance], what that finds shows until [read] is done.
     */
    suspend fun look(key: Any, glance: (suspend () -> Inside)? = null, read: (suspend () -> Inside)?) {
        if (key in found || !looking.add(key)) return
        try {
            val kept = (key as? String)?.let { withContext(Dispatchers.IO) { fromDisk(it) } }
            if (kept != null) return put(key, kept)
            if (read == null) return
            delay(PASSING_MILLIS)
            gate.withPermit {
                withContext(NonCancellable) {
                    glance?.let { put(key, it()) }
                    val inside = read()
                    put(key, inside)
                    if (key is String) keep(key, inside)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            looking -= key
        }
    }

    suspend fun put(key: Any, inside: Inside) {
        val frame = inside.frame?.let { withContext(Dispatchers.Default) { platform.decodeImage(it, FRAME) } }
        if (found.put(key, Found(inside, frame)) == null) order.addLast(key)
        while (order.size > KEPT) found.remove(order.removeFirst())
        if (key is String && inside.ratio != null) remember(key, inside.ratio)
    }

    /** What's known of [file] holds for the item [id] it became. */
    suspend fun landed(file: LocalFile, id: String) {
        val inside = this[file] ?: return
        put(id, inside)
        keep(id, inside)
    }

    /** Keeps the [ratio] of the picture with [id], to hold its room next time. */
    suspend fun remember(id: String, ratio: Float) {
        if (ratios[id]?.let { kotlin.math.abs(it - ratio) < 0.01f } == true) return
        ratios.remove(id)
        ratios[id] = ratio
        while (ratios.size > RATIOS_KEPT) ratios.remove(ratios.keys.first())
        val lines = ratios.entries.joinToString("\n") { "${it.key} ${it.value}" }
        withContext(Dispatchers.IO) { platform.cache.set(RATIOS, lines) }
    }

    private suspend fun keep(id: String, i: Inside) = withContext(Dispatchers.IO) {
        i.frame?.let { platform.cacheImage("$id-frame", it) }
        val facts = buildJsonObject {
            put("millis", i.millis)
            put("title", i.title)
            put("artist", i.artist)
            put("ratio", i.ratio)
            i.loudness?.let { l -> putJsonArray("loudness") { l.forEach { add((it * 100).toInt()) } } }
        }
        platform.cacheImage("$id-inside", facts.toString().encodeToByteArray())
    }

    private fun fromDisk(id: String): Inside? = runCatching {
        val o = Json.parseToJsonElement((platform.cachedImage("$id-inside") ?: return null).decodeToString()).jsonObject
        fun text(name: String) = o[name]?.jsonPrimitive?.takeIf { it.isString }?.content
        Inside(
            o["millis"]?.jsonPrimitive?.longOrNull,
            text("title"),
            text("artist"),
            o["ratio"]?.jsonPrimitive?.floatOrNull,
            platform.cachedImage("$id-frame"),
            o["loudness"]?.jsonArray?.map { (it.jsonPrimitive.floatOrNull ?: 0f) / 100 },
        )
    }.getOrNull()

    private companion object {
        const val AT_ONCE = 2
        const val PASSING_MILLIS = 250L
        const val KEPT = 150
        const val FRAME = 640
        const val RATIOS = "ratios"
        const val RATIOS_KEPT = 500
    }
}
