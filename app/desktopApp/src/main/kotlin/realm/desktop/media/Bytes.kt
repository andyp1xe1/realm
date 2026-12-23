// Reading from anywhere in a file, on disk or on the server a range at a time.
package realm.desktop.media

import realm.jvm.failure
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URI
import kotlin.math.min

/** A file's bytes. One thread reads, blocking; any may close, which ends a read under way. */
internal interface Bytes : AutoCloseable {
    val size: Long

    /** Reads up to [len] bytes from [at] into the start of [buf]; how many, or -1 at the end. */
    fun read(at: Long, buf: ByteArray, len: Int): Int
}

internal class DiskBytes(file: File) : Bytes {
    private val input = RandomAccessFile(file, "r")
    override val size = input.length()
    override fun read(at: Long, buf: ByteArray, len: Int): Int {
        input.seek(at)
        return input.read(buf, 0, len)
    }

    override fun close() = input.close()
}

/** Bytes at hand, for a file that isn't on disk. */
internal class MemoryBytes(private val all: ByteArray) : Bytes {
    override val size = all.size.toLong()
    override fun read(at: Long, buf: ByteArray, len: Int): Int {
        val n = min(len.toLong(), size - at).toInt()
        if (n <= 0) return -1
        all.copyInto(buf, 0, at.toInt(), at.toInt() + n)
        return n
    }

    override fun close() = Unit
}

/** What's at [url], in one long request for as long as it's read in order. [auth] gives the Authorization header for each. */
internal class RemoteBytes(private val url: String, private val auth: () -> String?) : Bytes {
    private class Request(val connection: HttpURLConnection, val body: InputStream, var at: Long)

    @Volatile private var request: Request? = null

    @Volatile private var closed = false

    override val size: Long

    init {
        val first = ask(0)
        size = first.connection.contentLengthLong
        request = first
    }

    private fun ask(from: Long): Request {
        val c = URI(url).toURL().openConnection() as HttpURLConnection
        c.connectTimeout = TIMEOUT
        c.readTimeout = TIMEOUT
        c.setRequestProperty("Accept-Encoding", "identity")
        auth()?.let { c.setRequestProperty("Authorization", it) }
        if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
        try {
            if (c.responseCode >= 400) throw c.failure()
            val body = c.inputStream
            if (from > 0 && c.responseCode != HttpURLConnection.HTTP_PARTIAL) body.skipNBytes(from)
            return Request(c, body, from)
        } catch (e: IOException) {
            c.disconnect()
            throw e
        }
    }

    private fun drop() {
        request?.connection?.disconnect()
        request = null
    }

    override fun read(at: Long, buf: ByteArray, len: Int): Int {
        if (size in 0..at) return -1
        var tries = 0
        while (true) {
            if (closed) throw IOException("closed")
            try {
                val r = at(at)
                val n = r.body.read(buf, 0, len)
                if (n < 0 && at < size) throw IOException("The server hung up")
                if (n > 0) r.at += n
                return n
            } catch (e: IOException) {
                drop()
                if (closed || ++tries > RETRIES) throw e
            }
        }
    }

    private fun at(at: Long): Request {
        val open = request
        if (open != null && at - open.at in 0..NEAR) {
            val skip = ByteArray(min(at - open.at, 1L shl 14).toInt())
            while (open.at < at) {
                val n = open.body.read(skip, 0, min(at - open.at, skip.size.toLong()).toInt())
                if (n < 0) throw IOException("The server hung up")
                open.at += n
            }
            return open
        }
        drop()
        return ask(at).also { request = it }
    }

    override fun close() {
        closed = true
        drop()
    }

    private companion object {
        const val TIMEOUT = 20_000
        const val RETRIES = 2

        /** Skipping ahead this far is quicker than asking again. */
        const val NEAR = 256L * 1024
    }
}
