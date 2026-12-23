// What a share link shares, allows and lasts, in words for people.
package realm.ui

import realm.Access
import realm.Item
import realm.Link
import realm.Platform
import realm.describe
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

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

    val extent = when (count) {
        null -> "The whole realm"
        1 -> "Only this $noun. The rest of ${realm?.let { "“$it”" } ?: "the realm"} stays private."
        else -> "Only these items. The rest of ${realm?.let { "“$it”" } ?: "the realm"} stays private."
    }

    /** Who can do what with a link to this that gives [access]. */
    fun allows(access: Access): String = "Anyone with the link can " + when {
        count == 1 && (first?.kind == "note" || first?.kind == "link") -> "read it."
        count == 1 -> "see and download it."
        count != null -> "see and download them."
        access == Access.View -> "see and download everything here, including what you add later."
        access == Access.Add -> "add notes and files here, but can't see what's in it."
        else -> "see, add, change and delete everything here."
    }

    /** What to paste to an agent so it uses the link at [url]. */
    fun prompt(url: String): String = when {
        count != 1 -> "Fetch $url with curl and follow the instructions."
        first?.name != null -> "Download “${first.name}” with curl from $url"
        else -> "Read this $noun with curl: $url"
    }
}

internal fun Link.subject(realm: String?, item: (String) -> Item?) = Subject(realm, items?.size, items?.firstOrNull()?.let(item))

/** When a link that expires at [expires] stops working, to follow "works" or stand alone. */
internal fun until(expires: Long?, now: Long, platform: Platform): String {
    if (expires == null) return "until you stop it"
    val day = platform.formatDay(expires)
    return "until ${platform.formatTime(expires)} " + when (day) {
        platform.formatDay(now) -> "today"
        platform.formatDay(now + 1.days.inWholeMilliseconds) -> "tomorrow"
        else -> "on $day"
    }
}

/** Uses left of a rationed link, or null when it has no limit. */
internal fun Link.usesLeft(): String? = maxUses?.let { max -> "${(max - uses).coerceAtLeast(0)} of $max uses left" }

/** Why a link that no longer works stopped. */
internal fun Link.ended(now: Long): String = if (expires.let { it != null && it <= now }) "Expired" else "All its uses are spent"
