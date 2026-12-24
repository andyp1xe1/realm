// Ways through the app that several scenarios share.
package realm.desktop.lab

internal fun Stage.settingsButton() = nodes().lastOrNull { it.canTap && it.words.startsWith("Settings") }

/** Opens settings, by way of the overview when the screen has no button for it. */
internal fun Stage.toSettings(first: String = "Settings opens") {
    until("the settings button at rest") {
        settle()
        val at = settingsButton()?.boundsInWindow
        if (at == null) nodes().lastOrNull { it.canTap && it.words.toIntOrNull() != null }?.let { tap(it) }
        settle()
        at != null && at == settingsButton()?.boundsInWindow
    }
    tap(checkNotNull(settingsButton()))
    sees("Versions")
    shot(first)
}

internal fun Stage.tabs() = nodes().mapNotNull { it.words.toIntOrNull() }.last()

internal fun Stage.logIn() {
    tap("Log in with Cloudflare")
    shot("Waiting on the browser")
    world.allow()
}

internal fun Stage.deploys() {
    tap("Deploy")
    sees("Uploading the worker")
    pass(1_000)
    shot("Deploying", moving = true)
}

internal fun Stage.inside(label: String = "In the new realm") {
    sees("Dump something…", within = 120_000)
    shot(label)
}

internal fun Stage.appUpdates() {
    tap("Update")
    until("half the download") { nodes().any { "Downloading" in it.words } }
    pass(1_500)
    shot("Downloading the app", moving = true)
    sees("is installed.")
    shot("Installed")
    tap("Restart")
}

internal fun Stage.workerUpdates() {
    sees("Uploading the worker", within = 60_000)
    pass(800)
    shot("Updating the worker", moving = true)
    sees("Up to date.", within = 120_000)
    shot("Updated")
}
