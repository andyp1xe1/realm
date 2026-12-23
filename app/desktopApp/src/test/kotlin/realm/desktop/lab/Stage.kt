// The app in one scenario, drawn offscreen on a virtual clock and driven through what's on screen: what it says, its
// buttons and its fields.
package realm.desktop.lab

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.setMain
import org.jetbrains.skia.Image
import realm.desktop.offscreen
import realm.ui.RealmTheme

/** What didn't happen in time, with what the screen said instead. */
internal class Stuck(message: String) : Exception(message)

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalComposeUiApi::class)
internal class Stage(val world: World, private val pace: Long = FRAME, val density: Float = DENSITY) : AutoCloseable {
    /** The steps [shot] so far, each with its picture. */
    val shots = mutableListOf<Pair<String, Image>>()

    /** Called as each step is shot, before it's drawn. */
    var onShot: (label: String, moving: Boolean) -> Unit = { _, _ -> }

    private val backs = DirectNavigationEventInput()
    private val navigation = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher().apply { addInput(backs) }
    }

    /** The colour the app draws what can be tapped in. */
    var accent by mutableStateOf(Color.Unspecified)
        private set

    private val scene = offscreen((width * density).toInt(), (HEIGHT * density).toInt(), Density(density), world, dispatcher) {
        RealmTheme { accent = MaterialTheme.colorScheme.primary }
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides navigation) { LabScreen(world) }
    }

    var frames = 0
        private set

    /** Draws the next frame, [millis] on. */
    fun frame(millis: Long = pace) = draw(millis).close()

    private fun draw(millis: Long): Image {
        clock.advanceTimeBy(millis)
        clock.runCurrent()
        frames++
        return scene.render(clock.currentTime * 1_000_000)
    }

    /** Lets [millis] pass. */
    fun pass(millis: Long) {
        repeat((millis / pace).toInt().coerceAtLeast(1)) { frame() }
    }

    /** Waits until [done], for at most [within] ms of the app's time, letting what runs on other threads keep up. */
    fun until(what: String, within: Long = 30_000, done: () -> Boolean) {
        val end = clock.currentTime + within
        while (!done()) {
            if (clock.currentTime > end) throw Stuck("$what never came; the screen says: ${said().joinToString(" | ")}")
            frame()
            Thread.sleep(1)
        }
    }

    /** Lets fades and quick answers finish. */
    fun settle() {
        repeat((SETTLE_MILLIS / pace).toInt()) {
            frame()
            Thread.sleep(1)
        }
    }

    /** Keeps a picture of the screen as [label], once it has settled, or, while it is [moving], once the step has faded in. */
    fun shot(label: String, moving: Boolean = false) {
        if (moving) pass(FADE_MILLIS) else settle()
        onShot(label, moving)
        shots += label to draw(pace)
    }

    /** Every node on screen, those of a dialog or menu over it last; [merged] as a screen reader hears them. */
    fun nodes(merged: Boolean = true): List<SemanticsNode> = scene.semanticsOwners.toList().flatMap { it.getAllSemanticsNodes(merged) }

    /** The dialogs, menus and screen open, as the number of layers. */
    val layers: Int get() = scene.semanticsOwners.size

    /** Everything the screen says. */
    fun said(): List<String> = nodes().map { it.words }.filter { it.isNotBlank() }.distinct()

    fun sees(text: String, within: Long = 30_000) = until("“$text”", within) { nodes().any { text in it.words } }

    fun gone(text: String) = until("the end of “$text”") { nodes().none { text in it.words } }

    /** Waits until nothing in the feed is on its way up. */
    fun sent() = until("the end of sending") {
        nodes(merged = false).none { it.config.getOrNull(SemanticsProperties.StateDescription) == "Sending" }
    }

    /** Taps what says exactly [text], or has it for a label, once it can be tapped. */
    fun tap(text: String) {
        settle()
        var at: SemanticsNode? = null
        until("a button “$text”") {
            at = nodes().lastOrNull { it.config.getOrNull(SemanticsActions.OnClick) != null && it.enabled && it.says(text) }
            at != null
        }
        tap(checkNotNull(at))
    }

    /** Where in [node] a tap reaches it, past what's in it and over it; null when all of it is taken. */
    fun reach(node: SemanticsNode): Offset? {
        val box = reveal(node)
        val all = nodes()
        val takers = all.dropWhile { it.id != node.id }.drop(1)
            .filter { it.root === node.root && (it.canTap || it.config.getOrNull(SemanticsActions.SetText) != null) }
            .map { it.boundsInWindow }
        return SPOTS.map { (x, y) ->
            Offset(box.left + box.width * x, box.top + box.height * y)
        }.firstOrNull { p -> takers.none { p in it } }
    }

    /** Taps [node] where a tap reaches it; [hold]s it as long as a long press. */
    fun tap(node: SemanticsNode, hold: Boolean = false) {
        val at = reach(node) ?: reveal(node).center
        pointer(PointerEventType.Move, at)
        pointer(PointerEventType.Press, at)
        frame()
        if (hold) pass(HOLD_MILLIS)
        pointer(PointerEventType.Release, at)
        frame()
        pointer(PointerEventType.Move, Offset(1f, 1f))
        frame()
    }

    /** Types [text] into the field labelled [label], in place of what's there. */
    fun type(label: String, text: String) {
        var field: SemanticsNode? = null
        until("a field “$label”") {
            field = nodes().lastOrNull { it.config.getOrNull(SemanticsActions.SetText) != null && label in it.words }
            field != null
        }
        checkNotNull(field).config[SemanticsActions.SetText].action?.invoke(AnnotatedString(text))
        frame()
    }

    /** How much of [node] is on screen, from 0 to 1. */
    fun shown(node: SemanticsNode): Float {
        val box = node.boundsInWindow
        val low = minOf(box.bottom, HEIGHT * density)
        return ((low - box.top).coerceAtLeast(0f) / node.size.height.coerceAtLeast(1)) * (box.width / node.size.width.coerceAtLeast(1))
    }

    /** Where [node] is once scrolled into view, whichever way its list runs. */
    fun reveal(node: SemanticsNode): Rect {
        if (shown(node) >= WHOLE) return node.boundsInWindow
        val list = generateSequence(node.parent) { it.parent }.firstOrNull { it.config.getOrNull(SemanticsActions.ScrollBy) != null }
        val view = list?.boundsInWindow ?: return node.boundsInWindow
        val at = node.positionInWindow
        val x = past(at.x, node.size.width, view.left, view.right)
        val y = past(at.y, node.size.height, view.top, view.bottom)
        fun scroll(times: Float) {
            list.config[SemanticsActions.ScrollBy].action?.invoke(x * times, y * times)
            settle()
        }
        val before = shown(node)
        scroll(1f)
        if (shown(node) <= before) scroll(-2f)
        return node.boundsInWindow
    }

    private fun past(start: Float, size: Int, from: Float, to: Float) = when {
        start < from -> start - from
        start + size > to -> start + size - to
        else -> 0f
    }

    /** Presses Escape, which goes back when nothing on screen takes it, as in the desktop app's window. */
    @OptIn(InternalComposeUiApi::class)
    fun escape() {
        val taken = scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyDown))
        frame()
        scene.sendKeyEvent(KeyEvent(Key.Escape, KeyEventType.KeyUp))
        if (!taken) back()
        frame()
    }

    /** Goes back, as Android's back gesture does. */
    fun back() {
        backs.backCompleted()
        frame()
    }

    fun pointer(type: PointerEventType, at: Offset) = scene.sendPointerEvent(type, at, timeMillis = clock.currentTime)

    override fun close() {
        shots.forEach { it.second.close() }
        scene.close()
        clock.runCurrent()
    }

    companion object {
        /** The desktop window's width, in dp. */
        const val WIDE = 880

        /** The screen's size, in dp: a phone's unless [width] is changed. */
        var width = 400
        const val HEIGHT = 820
        const val DENSITY = 1.5f
        private const val FRAME = 32L
        private const val SETTLE_MILLIS = 800L

        const val WHOLE = 0.9f
        private const val HOLD_MILLIS = 700L
        private const val FADE_MILLIS = 400L

        /** Where in a node to try tapping, as parts of its width and height. */
        private val SPOTS = listOf(0.5f to 0.5f, 0.92f to 0.5f, 0.08f to 0.5f, 0.5f to 0.85f, 0.5f to 0.15f, 0.97f to 0.93f, 0.03f to 0.07f)

        private val clock = TestCoroutineScheduler()

        /** What every stage runs on, on its virtual clock. */
        val dispatcher = StandardTestDispatcher(clock)

        /** Puts the app's network, waits and time limits on the virtual clock. Call before anything else starts a coroutine. */
        fun virtual() {
            System.setProperty("kotlinx.coroutines.main.delay", "true")
            Dispatchers.setMain(dispatcher)
            Wire.join(dispatcher)
        }
    }
}

/** What a node says: its text, what's typed in it, and its label. */
internal val SemanticsNode.words: String
    get() = (
        config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
            listOfNotNull(config.getOrNull(SemanticsProperties.EditableText)?.text) +
            config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        ).joinToString(" · ")

internal val SemanticsNode.canTap: Boolean get() = config.getOrNull(SemanticsActions.OnClick) != null

internal fun SemanticsNode.isUnder(other: SemanticsNode) = generateSequence(parent) { it.parent }.any { it.id == other.id }

internal val SemanticsNode.enabled: Boolean get() = config.getOrNull(SemanticsProperties.Disabled) == null

/** Whether [text] is all of one thing this node says. */
internal fun SemanticsNode.says(text: String) = config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text } ||
    config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == text }
