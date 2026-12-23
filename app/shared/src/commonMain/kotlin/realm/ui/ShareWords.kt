// What a share link shares, allows and lasts, in words for people.
package realm.ui

import realm.Item
import realm.Link
import realm.describe
import kotlin.time.Clock

internal fun now(): Long = Clock.System.now().toEpochMilliseconds()

/** What's shared from [realm]: all of it when [count] is null, or that many items, [first] of them if it's known. */
internal class Subject(val realm: String?, val count: Int? = null, val first: Item? = null) {
    val title = when {
        count == null -> realm ?: "This realm"
        first == null -> if (count == 1) "One item" else "$count items"
        count == 1 -> describe(first)
        else -> "$count items: ${describe(first)}"
    }

    private val noun = when (first?.kind) {
        null -> "item"
        "note" -> "note"
        "link" -> "web address"
        "image" -> "picture"
        else -> "file"
    }

    /** What to paste to an agent so it uses the link at [url]. */
    fun prompt(url: String): String = when {
        count != 1 -> "Fetch $url with curl and follow the instructions."
        first?.name != null -> "Download “${first.name}” with curl from $url"
        else -> "Read this $noun with curl: $url"
    }
}

internal fun Link.subject(realm: String?, item: (String) -> Item?) = Subject(realm, items?.size, items?.firstOrNull()?.let(item))

/** How much longer this works: "6d", or "∞ · 3×" with that many uses left. */
internal fun Link.lasts(now: Long): String =
    listOfNotNull(expires?.let { left(it - now) } ?: "∞", maxUses?.let { "${(it - uses).coerceAtLeast(0)}×" }).joinToString(" · ")

/** [ms] roughly, as "5m", "23h" or "6d", never less than a minute. */
internal fun left(ms: Long): String {
    val minutes = (ms / 60_000).coerceAtLeast(1)
    return when {
        minutes < 60 -> "${minutes}m"
        minutes < 48 * 60 -> "${(minutes + 30) / 60}h"
        else -> "${(minutes + 12 * 60) / (24 * 60)}d"
    }
}
