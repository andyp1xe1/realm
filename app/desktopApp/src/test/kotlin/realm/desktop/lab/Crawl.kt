// Tries every control on every screen the scenarios reach, each from a fresh copy of that screen, and writes down
// what came of it, with what does nothing, can't be left, or looks like a control and isn't one.
package realm.desktop.lab

import java.io.File
import kotlin.time.TimeSource

/** A screen: [scenario]'s step [shot], or what using [path] one after another there leads to, where [before] was there already. */
private class Spot(
    val scenario: Scenario,
    val shot: Int,
    val label: String,
    val path: List<Control>,
    val before: Set<Any>,
    val opened: Boolean,
) {
    val name = (listOf(label) + path.map { "${it.use.words} “${it.short}”" }).joinToString(" > ")
}

/** One line of the table: what came of [control] on [screen], and the [flags] it raised. */
internal class Finding(val scenario: String, val screen: String, val control: String, val effect: String, val flags: List<Flag>)

internal enum class Flag(val words: String, val fails: Boolean) {
    Nothing("does nothing", true),
    Throws("throws", true),
    Through("goes through what is over it", true),
    NoWayBack("Escape or Back doesn't leave it", true),
    Disabled("disabled", false),
    LooksActionable("looks like a control, isn't one", false),
    NoLabel("no label", false),
    Small("under 48dp", false),
    Covered("covered, but still read out", false),
}

private class Reached : Exception() {
    override fun fillInStackTrace() = this
}

private const val PACE = 80L
private const val DENSITY = 0.5f
private const val DEPTH = 2
private const val AFTER_MILLIS = 1_600L

/** Crawls each of [chosen], printing the table and writing each scenario's to [out]; false when something does nothing, throws, or can't be left. */
internal fun crawl(chosen: List<Scenario>, out: File): Boolean {
    out.mkdirs()
    val seen = mutableSetOf<Any>()
    val all = chosen.flatMap { s ->
        val start = TimeSource.Monotonic.markNow()
        val found = Crawl(s, seen).run()
        val table = (listOf("| Screen | Control | What it does | Flags |", "|---|---|---|---|") + found.map(::line)).joinToString("\n")
        File(out, "crawl-${s.name}.md").writeText("# ${s.name}: ${s.title}\n\n$table\n")
        println("\n## ${s.name}, ${found.size} rows in ${start.elapsedNow().inWholeSeconds} s\n\n$table")
        found
    }
    println("\n${all.size} rows")
    Flag.entries.forEach { f -> println("${all.count { f in it.flags }} ${f.words}") }
    val failing = all.filter { r -> r.flags.any { it.fails } }
    failing.forEach { println("FAILS ${it.scenario}: ${line(it)}") }
    return failing.isEmpty()
}

private fun line(f: Finding) = listOf(
    f.screen,
    f.control,
    f.effect,
    f.flags.joinToString(", ") {
        it.words
    },
).joinToString(" | ", "| ", " |") { it.replace("|", "/").replace("\n", " ") }

/** [seen] has the screens crawled already, here or in another scenario. */
private class Crawl(private val scenario: Scenario, private val seen: MutableSet<Any>) {
    private val found = mutableListOf<Finding>()
    private val spots = ArrayDeque<Spot>()

    fun run(): List<Finding> {
        Lab.open(scenario, PACE, DENSITY) { stage ->
            var n = 0
            stage.onShot = { label, moving -> visit(stage, Spot(scenario, n++, label, emptyList(), emptySet(), opened = false), moving) }
            val problem = runCatching { scenario.walk(stage) }.exceptionOrNull()
            if (problem != null) report(scenario.name, "the walk", problem.message.orEmpty(), Flag.Throws)
        }
        while (spots.isNotEmpty()) {
            val spot = spots.removeFirst()
            val start = TimeSource.Monotonic.markNow()
            crawl(spot)
            println("${scenario.name}: ${spot.name}, ${start.elapsedNow().inWholeMilliseconds} ms, ${spots.size} to go")
        }
        return found
    }

    private fun report(screen: String, control: String, effect: String, vararg flags: Flag) {
        found += Finding(scenario.name, screen, control, effect, flags.toList())
    }

    private fun visit(stage: Stage, spot: Spot, moving: Boolean = false) {
        if (moving || !seen.add(stage.look().key)) return
        spots += spot
        stage.disabled().forEach { report(spot.name, it, "", Flag.Disabled) }
        stage.pretenders().filter { seen.add("pretends" to it) }.forEach { report(spot.name, it, "", Flag.LooksActionable) }
    }

    /** A fresh copy of [spot]'s screen for [use], or what it threw; a failure is tried once more, as answers come a little sooner or later. */
    private fun <T> at(spot: Spot, use: (Stage) -> T): Result<T> = reach(spot, use).let { if (it.isFailure) reach(spot, use) else it }

    private fun <T> reach(spot: Spot, use: (Stage) -> T): Result<T> = runCatching {
        Lab.open(spot.scenario, PACE, DENSITY) { stage ->
            var n = 0
            stage.onShot = { _, _ -> if (n++ == spot.shot) throw Reached() }
            try {
                spot.scenario.walk(stage)
            } catch (_: Reached) {
            }
            stage.onShot = { _, _ -> }
            spot.path.forEach { stage.use(it) }
            use(stage)
        }
    }

    private fun crawl(spot: Spot) {
        val controls = mutableListOf<Control>()
        val idle = at(spot) { stage ->
            controls += stage.controls().map { it.first }
            stage.after { }
        }.getOrElse { return report(spot.name, "getting there", "${it.message}", Flag.Throws) }
        controls.filter { if (it.covered) seen.add("covered" to it.key) else it.key !in spot.before }
            .forEach { c -> tryOut(spot, c, idle, controls.map { it.key }.toSet()) }
        if (spot.opened) {
            leaves(spot, "Escape", idle) { it.escape() }
            if (idle.now.layers == 1) leaves(spot, "Back", idle) { it.back() }
        }
    }

    private fun tryOut(spot: Spot, c: Control, idle: Change, here: Set<Any>) {
        val flags = if (c.covered) emptyList() else listOfNotNull(Flag.NoLabel.takeIf { c.label.isBlank() }, Flag.Small.takeIf { c.small })
        val name = "${c.use.words} “${c.short}”" + if (c.nth > 0) " (${c.nth + 1})" else ""
        if (c.covered && c.use != Use.Tap && c.use != Use.Hold) return report(spot.name, name, "not tried", Flag.Covered)
        val change = at(spot) { stage ->
            stage.after { stage.use(c) }.also { if (!c.covered && spot.path.size < DEPTH && it.opens(idle)) follow(stage, spot, c, here) }
        }.getOrElse {
            return report(spot.name, name, "${it::class.simpleName}: ${it.message}", *(flags + Flag.Throws).toTypedArray())
        }
        val effect = change.beyond(idle)
        val flag = when {
            c.covered -> if (change.shows(idle)) Flag.Through else Flag.Covered
            effect.isEmpty() && !c.chosen -> Flag.Nothing
            else -> null
        }
        report(spot.name, name, effect.ifEmpty { "nothing" }, *(flags + listOfNotNull(flag)).toTypedArray())
    }

    private fun follow(stage: Stage, from: Spot, by: Control, here: Set<Any>) =
        visit(stage, Spot(scenario, from.shot, from.label, from.path + by, here, opened = true))

    private fun leaves(spot: Spot, how: String, idle: Change, leave: (Stage) -> Unit) {
        val effect = at(spot) { stage -> stage.after { leave(stage) }.beyond(idle) }.getOrElse { "${it.message}" }
        if (effect.isEmpty()) report(spot.name, how, "nothing", Flag.NoWayBack) else report(spot.name, how, effect)
    }

    private fun Stage.after(act: () -> Unit): Change {
        val events = world.events.size
        act()
        pass(AFTER_MILLIS)
        settle()
        return Change(look(), world.events.drop(events))
    }
}
