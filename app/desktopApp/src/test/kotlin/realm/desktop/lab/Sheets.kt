// Walks scenarios headlessly and draws each as a contact sheet, a labelled picture for each step.
package realm.desktop.lab

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import realm.desktop.offscreen
import java.io.File
import kotlin.time.measureTimedValue

/** Walks each of [chosen], writing its sheet into [out] as <name>.png, or <name>-wide.png; gives how many got stuck. */
internal fun sheets(chosen: List<Scenario>, out: File): Int {
    out.mkdirs()
    val stuck = chosen.filter { s ->
        var frames = 0
        val (problem, took) = measureTimedValue {
            Lab.open(s) { stage ->
                val problem = runCatching { s.walk(stage) }.exceptionOrNull()
                if (problem != null) stage.shot("STUCK HERE", moving = true)
                frames = stage.frames
                draw(s, problem, stage.shots, sheet(s, out))
                problem
            }
        }
        println(
            "${if (problem == null) "ok   " else "STUCK"} ${s.name}, ${took.inWholeMilliseconds} ms, $frames frames: ${File(
                out,
                "${s.name}.png",
            )}",
        )
        problem?.let { if (it is Stuck) println("      ${it.message}") else it.printStackTrace(System.out) }
        problem != null
    }
    println("${chosen.size - stuck.size} of ${chosen.size} scenarios walked to the end")
    return stuck.size
}

private fun sheet(s: Scenario, out: File) = File(out, s.name + (if (Stage.width == Stage.WIDE) "-wide" else "") + ".png")

private val width get() = (Stage.width * Stage.DENSITY).toInt()
private const val HEIGHT = (Stage.HEIGHT * Stage.DENSITY).toInt()
private const val COLUMNS = 4
private const val GAP = 24
private const val HEAD = 110
private const val LABEL = 48

private fun draw(s: Scenario, problem: Throwable?, shots: List<Pair<String, Image>>, to: File) {
    val columns = shots.size.coerceIn(1, COLUMNS)
    val rows = (shots.size + COLUMNS - 1) / COLUMNS
    val across = maxOf(2, columns) * (width + GAP) + GAP
    val height = HEAD + rows * (HEIGHT + LABEL + GAP) + GAP
    val scene = offscreen(across, height, Density(1f)) { Sheet(s, problem, shots) }
    scene.render().use { sheet -> to.writeBytes(checkNotNull(sheet.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }) }
    scene.close()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sheet(s: Scenario, problem: Throwable?, shots: List<Pair<String, Image>>) {
    Column(Modifier.fillMaxSize().background(Color(0xFF3A3A44)).padding(start = GAP.dp, top = GAP.dp)) {
        Column(Modifier.height((HEAD - GAP).dp)) {
            Text("${s.name}: ${s.title}", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
            Text(problem?.let { "Stuck: ${it.message}" } ?: s.about, color = Color(0xFFCCCCD6), fontSize = 20.sp, maxLines = 1)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(GAP.dp), verticalArrangement = Arrangement.spacedBy(GAP.dp)) {
            shots.forEachIndexed { i, (label, image) ->
                Column(Modifier.width(width.dp)) {
                    Text(
                        "${i + 1}. $label",
                        Modifier.height(LABEL.dp),
                        color = Color.White,
                        fontSize = 26.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Image(image.toComposeImageBitmap(), null, Modifier.size(width.dp, HEIGHT.dp))
                }
            }
        }
    }
}
