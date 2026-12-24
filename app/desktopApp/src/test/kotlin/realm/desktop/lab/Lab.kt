// The lab: the real app on fakes, in any state a person can meet installing, updating and setting it up.
// `./gradlew :desktopApp:lab` opens it in a window, `:desktopApp:labSheets` walks every scenario into build/lab, and
// `:desktopApp:labCrawl` tries every control on the way. CONTRIBUTING.md says more.
package realm.desktop.lab

import realm.desktop.onAwt
import java.io.File
import kotlin.system.exitProcess

internal object Lab {
    /** Runs [work] on [scenario]'s app offscreen, from its start, a frame each [pace] ms at [density], and closes it after. */
    fun <T> open(scenario: Scenario, pace: Long = 32, density: Float = Stage.DENSITY, work: (Stage) -> T): T = onAwt {
        scenario.start().use { world ->
            Wire.world = world
            Stage(world, pace, density).use(work)
        }
    }

    /** The scenarios named in [args]; all of them when there are none. */
    fun chosen(args: Array<String>): List<Scenario> = if (args.isEmpty()) scenarios else args.map(::named)

    fun named(name: String): Scenario = scenarios.firstOrNull { it.name == name } ?: run {
        println("There's no scenario $name. There are:")
        scenarios.forEach { println("  ${it.name.padEnd(24)}${it.title}") }
        exitProcess(2)
    }
}

fun main(all: Array<String>) {
    val args = all.filter { it != "wide" }.toTypedArray()
    if (args.size < all.size) Stage.width = Stage.WIDE
    val out = File(System.getProperty("realm.lab", "build/lab"))
    when (val mode = System.getProperty("realm.lab.mode", "window")) {
        "window" -> window(args.firstOrNull()?.let(Lab::named) ?: scenarios.first())

        "sheets" -> {
            Stage.virtual()
            exitProcess(if (sheets(Lab.chosen(args), out) == 0) 0 else 1)
        }

        "crawl" -> {
            Stage.virtual()
            exitProcess(if (crawl(Lab.chosen(args), out)) 0 else 1)
        }

        else -> error("no lab mode $mode")
    }
}
