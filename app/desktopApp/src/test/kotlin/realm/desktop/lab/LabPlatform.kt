// This device as the lab has it: its browser and files are the scenario's, and what the app asks of it is written down.
package realm.desktop.lab

import realm.AppVersion
import realm.LocalFile
import realm.Player
import realm.Recording
import realm.Releases
import realm.Semver
import realm.Updater
import realm.desktop.DesktopPlayer
import realm.desktop.DesktopUpdater
import realm.desktop.FakePlatform
import realm.desktop.FakeRecording
import realm.desktop.Ui
import realm.jvm.JFile
import realm.newerApp
import java.awt.GraphicsEnvironment
import java.io.File

/** One run of the app on this device, from what the run before [kept] and [cached]. */
internal class LabPlatform(private val world: World, kept: Map<String, String>, cached: Map<String, String>, private val home: File) :
    FakePlatform(*kept.toList().toTypedArray(), cached = cached, updater = LabUpdater(world, world.installed, home)) {
    override val isForeground = true
    override val canTakePhoto = false

    override suspend fun authorize(url: String, port: Int, path: String) = world.consent(url)

    override suspend fun pickFiles(): List<LocalFile> {
        world.wrote("asked for files")
        return world.picks()
    }

    override suspend fun startRecording(): Recording {
        world.wrote("started recording")
        return FakeRecording(JFile(File(home, "voice.wav").apply { writeBytes(Samples.tone()) }, "audio/wav"))
    }

    override fun copyText(text: String) = world.wrote("copied $text")

    override suspend fun save(url: String, auth: String?, name: String): String {
        world.wrote("saved $name")
        return "Saved to ~/Downloads/$name"
    }

    override suspend fun open(url: String, auth: String?, name: String, mime: String?, progress: (Float) -> Unit) =
        world.wrote("opened $name")

    override suspend fun open(file: LocalFile) = world.wrote("opened ${file.name}")

    override val player: Player by lazy {
        DesktopPlayer(File(home, "ffmpeg"), File(home, "fetched"), Ui, muted = GraphicsEnvironment.isHeadless())
    }
}

/** The real desktop updater on a stand-in file, taking releases signed with the lab's key; restarting starts the lab's app again. */
private class LabUpdater(private val world: World, version: AppVersion, home: File) : Updater {
    private val real = DesktopUpdater(version, File(home, "realm.AppImage"), DesktopUpdater.Kind.AppImage)
    private var placed: Semver? = null
    override val version = version

    override suspend fun newer(releases: Releases) = newerApp(version, real::file, releases, key = world.gitHub.key)

    override suspend fun install(update: realm.AppUpdate, progress: (Float) -> Unit, installing: () -> Unit): Boolean =
        real.install(update, progress, installing).also { if (it) placed = update.tag }

    override fun restart() {
        world.wrote("restarted into $placed")
        world.restart(placed)
    }
}
