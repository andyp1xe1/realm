// What a file is, which decides how it looks in the feed and what a tap does.
package realm

/**
 * To add a type: name it here with what its tap does, tell it apart in [fileTypeOf], and give it a body in ui/Bodies.kt.
 */
enum class FileType(val tap: Tap) {
    Picture(Tap.View),
    Sound(Tap.Play),
    Film(Tap.View),

    /** Any other: the app can't show it. */
    Plain(Tap.Open),
}

/** Shows it over the whole window, plays it where it is, or opens it in another app. */
enum class Tap { View, Play, Open }

/** [kind] is the server's: "image", "audio", "video" or "file". */
fun fileTypeOf(kind: String, size: Long?): FileType = when (kind) {
    "image" -> if ((size ?: 0) <= Attachments.MAX_PICTURE) FileType.Picture else FileType.Plain
    "audio" -> FileType.Sound
    "video" -> FileType.Film
    else -> FileType.Plain
}

/** The name someone gave a file, without its extension; null when a device or an app made it up, as in IMG_2041.jpg. */
fun givenName(name: String): String? {
    val base = name.substringBeforeLast('.').trim()
    if (HASH.matches(base)) return null
    return base.takeIf { b -> WORD.findAll(b.lowercase()).any { it.value !in MADE_UP } }
}

private val HASH = Regex("[0-9a-fA-F-]{8,}")
private val WORD = Regex("""\p{L}+""")
private val MADE_UP = (
    "img image images photo photos pic picture pxl dsc dscn dcim mvimg vid video movie mov clip aud audio ptt voice sound rec record " +
        "recording memo note screenshot screen shot capture whatsapp signal telegram wa mp at from new file am pm of"
    ).split(' ').toSet()
