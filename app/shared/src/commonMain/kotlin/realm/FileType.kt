// What a file is, which decides how it looks in the feed and what a tap does.
package realm

/**
 * To add a type: name it here with what its tap does, tell it apart in [fileTypeOf], and give it a body in ui/Bodies.kt.
 */
enum class FileType(val tap: Tap) {
    Picture(Tap.View),
    VoiceNote(Tap.Play),
    Sound(Tap.Play),
    Film(Tap.View),

    /** Any other: the app can't show it. */
    Plain(Tap.Open),
}

/** Shows it over the whole window, plays it where it is, or opens it in another app. */
enum class Tap { View, Play, Open }

/** [kind] is the server's: "image", "audio", "video" or "file". */
fun fileTypeOf(kind: String, name: String, size: Long?): FileType = when (kind) {
    "image" -> if ((size ?: 0) <= Attachments.MAX_PICTURE) FileType.Picture else FileType.Plain
    "audio" -> if (VOICE.matches(name)) FileType.VoiceNote else FileType.Sound
    "video" -> FileType.Film
    else -> FileType.Plain
}

/** What the apps name the voice notes they record. */
private val VOICE = Regex("""voice[_-]\d{8}[_-]\d{6}\.(m4a|wav)""")
