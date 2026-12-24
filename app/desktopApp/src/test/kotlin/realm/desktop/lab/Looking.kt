// What a screen has on it, as the crawl sees it: its controls, what it says, and what looks like a control but isn't.
package realm.desktop.lab

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult

internal enum class Use(val words: String) { Tap("tap"), Hold("hold"), Type("type in"), Scroll("scroll") }

/**
 * One way to use a node: the [nth] that says [label] and can be used so. It's [covered] when something else is over it, and
 * [chosen] when it's the one selected already.
 */
internal data class Control(val label: String, val use: Use, val nth: Int, val small: Boolean, val covered: Boolean, val chosen: Boolean) {
    val key: Any = Triple(label, use, nth)
    val short = label.replace("\n", " ").let { if (it.length > 40) it.take(40) + "…" else it }
}

/**
 * The screen at a moment: how many [layers] of dialogs and menus, and [lines], everything said, with its state; those
 * [passing] go by themselves after a while.
 */
internal class Look(val layers: Int, val lines: List<String>, val passing: Set<String>) {
    /** The same for screens that differ only in numbers. */
    val key: Any = layers to lines.map { it.replace(Regex("""\d+"""), "#") }.toSet()
}

/** What the screen is [now], and what the app did meanwhile. */
internal class Change(val now: Look, private val events: List<Event>) {
    /** Whether this is more than [idle] by a dialog, menu or page, one that says how to leave it. */
    fun opens(idle: Change) = now.layers > idle.now.layers || (added(idle).any { l -> LEAVING.any { l.startsWith(it) } })

    private fun added(idle: Change) = now.lines - idle.now.lines.toSet()

    private fun gone(idle: Change) = idle.now.lines - now.lines.toSet() - idle.now.passing

    /** Whether the screen or this device shows a difference from [idle], not only the network. */
    fun shows(idle: Change) =
        now.layers != idle.now.layers || added(idle).isNotEmpty() || gone(idle).isNotEmpty() || told(idle).isNotEmpty()

    private fun told(idle: Change) = events.filter { it.kind == Event.Kind.Device } - idle.events.toSet()

    /** What came of it that doesn't when nothing is done, in words; empty when nothing did. */
    fun beyond(idle: Change): String {
        val added = added(idle)
        val gone = gone(idle)
        val usual = idle.events.map { it.what }.toMutableList()
        val did = events.filter { !usual.remove(it.what) }
        return listOfNotNull(
            "opens a layer".takeIf { now.layers > idle.now.layers },
            "closes a layer".takeIf { now.layers < idle.now.layers },
            did.filter { it.kind == Event.Kind.Device }.joinToString("; ") { it.what }.ifEmpty { null },
            added.joinToString(", ") { "“${it.take(50)}”" }.ifEmpty { null }?.let { "shows " + it.take(150) },
            gone.joinToString(", ") {
                "“${it.take(50)}”"
            }.ifEmpty { null }?.takeIf { added.isEmpty() }?.let { "takes away " + it.take(150) },
            did.count { it.kind == Event.Kind.Request }.takeIf { it > 0 }?.let { "asks the network ($it)" },
        ).joinToString("; ")
    }

    private companion object {
        val LEAVING = listOf("Back", "Cancel", "Close", "Shrink composer", "Cancel edit")
    }
}

private val SemanticsNode.lazyState: String
    get() = listOfNotNull(
        config.getOrNull(SemanticsProperties.Selected)?.let { if (it) "selected" else "not selected" },
        config.getOrNull(SemanticsProperties.ToggleableState)?.toString(),
        "disabled".takeIf { !enabled },
        config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { "down ${it.value().toInt()}" },
        config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange)?.let { "across ${it.value().toInt()}" },
    ).joinToString(" ")

/** The nodes that can be used now: those of the dialog or menu on top, if there's one. */
private fun Stage.top(merged: Boolean = true): List<SemanticsNode> = nodes(merged).let { all ->
    all.filter {
        it.root ===
            all.lastOrNull()?.root
    }
}

internal fun Stage.look(): Look {
    val said = nodes().map { it to "${it.words} ${it.lazyState}".trim().replace(clock, "a time") }.filter { it.second.isNotEmpty() }
    return Look(layers, said.map { it.second }, said.filter { it.first.announced }.mapTo(HashSet()) { it.second })
}

/** In a part of the screen that's read out as it comes, as messages are. */
private val SemanticsNode.announced: Boolean
    get() = generateSequence(this) { it.parent }.any { it.config.getOrNull(SemanticsProperties.LiveRegion) != null }

private val clock = Regex("""\d{1,2}:\d{2}[\s\u202F]?[AP]M""")

/** Every use of every node on top, in reading order, one for each of several alike. */
internal fun Stage.controls(): List<Pair<Control, SemanticsNode>> {
    val counts = mutableMapOf<Pair<String, Use>, Int>()
    val on = top()
    val under = under(on)
    return on.filter { it.enabled && !it.isRoot }.flatMap { node -> node.uses().map { node to it } }.map { (node, use) ->
        val label = node.name()
        val nth = counts.merge(label to use, 1, Int::plus)!! - 1
        val chosen = node.config.getOrNull(SemanticsProperties.Selected) == true
        Control(label, use, nth, use == Use.Tap && shown(node) >= Stage.WHOLE && node.small(density), node.id in under, chosen) to node
    }
}

/** The nodes of [on] under others: under a page opened over them, or where a later one takes the taps. */
private fun under(on: List<SemanticsNode>): Set<Int> {
    val page = on.indexOfLast { it.says("Back") }
    val takers = on.withIndex().filter { (_, n) -> n.canTap || n.config.getOrNull(SemanticsActions.SetText) != null }
    return on.withIndex().filter { (i, n) ->
        i < page || takers.any { (at, over) -> at > i && !over.isUnder(n) && n.boundsInWindow.center in over.boundsInWindow }
    }.map { it.value.id }.toSet()
}

private fun SemanticsNode.name(): String = words.replace(clock, "a time").ifBlank {
    children.joinToString(" · ") { it.words }.ifBlank { "" }
}

private fun SemanticsNode.uses(): List<Use> {
    val field = config.getOrNull(SemanticsActions.SetText) != null
    val scrolls = listOfNotNull(
        config.getOrNull(SemanticsProperties.VerticalScrollAxisRange),
        config.getOrNull(SemanticsProperties.HorizontalScrollAxisRange),
    ).any { it.maxValue() > 0f }
    return listOfNotNull(
        Use.Type.takeIf { field },
        Use.Tap.takeIf { !field && canTap },
        Use.Hold.takeIf { !field && config.getOrNull(SemanticsActions.OnLongClick) != null },
        Use.Scroll.takeIf { scrolls && config.getOrNull(SemanticsActions.ScrollBy) != null },
    )
}

private fun SemanticsNode.small(density: Float) = touchBoundsInRoot.let { minOf(it.width, it.height) < 48 * density - 1 }

internal fun Stage.use(c: Control) {
    var node: SemanticsNode? = null
    until("${c.use.words} “${c.short}”", within = 5_000) {
        node = controls().firstOrNull { it.first.label == c.label && it.first.use == c.use && it.first.nth == c.nth }?.second
        node != null
    }
    val n = checkNotNull(node)
    when (c.use) {
        Use.Tap -> tap(n)

        Use.Hold -> tap(n, hold = true)

        Use.Type -> n.config[SemanticsActions.SetText].action?.invoke(androidx.compose.ui.text.AnnotatedString("typed"))

        Use.Scroll -> {
            val down = n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)
            val range = down ?: n.config[SemanticsProperties.HorizontalScrollAxisRange]
            val by = (if (range.value() < range.maxValue()) 200f else -200f)
            n.config[SemanticsActions.ScrollBy].action?.invoke(if (down == null) by else 0f, if (down == null) 0f else by)
        }
    }
    settle()
}

/** What on screen can't be used now, though it could. */
internal fun Stage.disabled(): List<String> =
    top().filter { !it.enabled && (it.canTap || it.config.getOrNull(SemanticsProperties.Role) != null) }.map { "“${it.name()}”" }

private val versionOrAddress = Regex("""v?\d+\.\d+\.\d+.*|[a-z0-9-]+(\.[a-z0-9-]+)+(/\S*)?""")

/** What can't be used, but is a lone icon, drawn in the colour of what can, or a version or address. */
internal fun Stage.pretenders(): List<String> = top(merged = false).filter { n ->
    !n.canTap &&
        generateSequence(n.parent) { it.parent }.none { it.canTap }
}
    .mapNotNull { n ->
        val text = n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString { it.text }
        val icon = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString()
        when {
            icon.isNotBlank() -> "icon “$icon”"
            text.isBlank() || n.config.getOrNull(SemanticsActions.SetText) != null -> null
            versionOrAddress.matches(text) -> "“$text”"
            n.drawnIn(accent) -> "“$text”, in the colour of a button"
            else -> null
        }
    }.distinct()

private fun SemanticsNode.drawnIn(color: androidx.compose.ui.graphics.Color): Boolean {
    val layout = mutableListOf<TextLayoutResult>()
    config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layout)
    return layout.firstOrNull()?.layoutInput?.style?.color == color
}
