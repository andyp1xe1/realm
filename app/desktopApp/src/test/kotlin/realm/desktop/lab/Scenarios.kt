// Every state a person can meet installing, updating and setting up realm, each with the way through it.
package realm.desktop.lab

import realm.Api
import realm.Cloudflare
import realm.Remembered
import realm.Semver
import realm.UpdateAsked
import realm.desktop.FakeCloud

/** [start] sets the state up, [about] says what to try in it, and [walk] goes through it by what's on screen. */
internal class Scenario(val name: String, val title: String, val about: String, val start: () -> World, val walk: Stage.() -> Unit)

internal val scenarios = listOf(
    Scenario(
        "new-person",
        "New person, nothing deployed",
        "Log in with Cloudflare, allow it in the browser, then deploy realm to the account.",
        { fresh() },
    ) {
        shot("First run")
        logIn()
        sees("Room for a D1 database")
        shot("What deploying needs")
        deploys()
        inside()
        type("Dump something…", "first thing in here")
        tap("Send")
        sent()
        shot("A note sent")
        toSettings("Settings after deploying")
    },
    Scenario(
        "has-worker",
        "New person, realm on the account already",
        "Log in with Cloudflare: it finds the worker and signs in to it.",
        { World(FakeCloud(worker = runs("v0.1.0")), seed = NodeWorker::fewNotes) },
    ) {
        shot("First run")
        logIn()
        inside("Signed in to it")
        toSettings()
    },
    Scenario(
        "login-refused",
        "Login refused in the browser",
        "Refuse on Cloudflare's screen, or close its tab, then try again.",
        { fresh() },
    ) {
        tap("Log in with Cloudflare")
        settle()
        world.refuse()
        shot("Refused")
        tap("Log in with Cloudflare")
        settle()
        world.closePage()
        pass(60_000)
        shot("A minute after closing the tab")
        tap("Logging in…")
        settle()
        world.allow()
        sees("Room for a D1 database")
        shot("Allowed the second time")
    },
    Scenario(
        "several-accounts",
        "Several Cloudflare accounts",
        "The login covers three accounts, two of the same name, and realm runs on Jo's.",
        { World(FakeCloud(worker = runs("v0.1.0"), accounts = 3), seed = NodeWorker::fewNotes) },
    ) {
        logIn()
        sees("realm runs here")
        shot("Choosing an account")
        tap(nodes().last { "a2" in it.words })
        sees("Room for a D1 database")
        shot("One without realm")
        toSettings("Settings before deploying")
        tap("Back")
        tap("Use another")
        sees("realm runs here")
        tap(nodes().last { "realm runs here" in it.words })
        inside("Signed in to the one with realm")
        toSettings("Settings")
        tap("Use another Cloudflare account")
        sees("Choose an account")
        shot("After using another account")
    },
    Scenario(
        "r2-off",
        "R2 isn't turned on",
        "Open R2 from the list, turn it on in the browser, then check again and deploy.",
        { fresh(troubles = setOf(Trouble.R2Off)) },
    ) {
        logIn()
        sees("R2 isn't turned on")
        shot("R2 is off")
        tap("Open R2")
        settle()
        world.troubles -= Trouble.R2Off
        shot("Back from the dashboard")
        tap("Check again")
        sees("R2 is turned on")
        shot("Checked again")
        deploys()
        inside()
    },
    Scenario(
        "no-subdomain",
        "No workers.dev subdomain, D1 full",
        "The account has no workers.dev subdomain, and ten databases already. Type a subdomain, then deploy.",
        { fresh(FakeCloud(subdomain = null, databases = 10)) },
    ) {
        logIn()
        sees("No workers.dev subdomain")
        shot("What's missing")
        type("workers.dev subdomain", "Jo Smith")
        shot("A name that can't be one")
        type("workers.dev subdomain", "josmith")
        shot("One that can")
        tap("Deploy")
        sees("Retry")
        shot("D1 is full")
    },
    Scenario(
        "share-link",
        "Joining by a share link",
        "Continue without an account, then add the link Sam sent.",
        {
            World(FakeCloud(), friend = {
                note("shakshuka: 6 eggs, 2 tins tomatoes, cumin, feta")
                file("sunset.png", "image/png", Samples.sunset())
            })
        },
    ) {
        until("Sam's link") { world.sent != null }
        shot("First run")
        tap("Continue without an account")
        sees("Add a shared realm")
        shot("Without an account")
        tap(nodes().last { it.canTap && it.words.isBlank() })
        settle()
        shot("Adding a link")
        type("Share link", "realm.sam.workers.dev/s/nope")
        tap("Connect")
        until("an answer") { nodes().none { "Connecting…" in it.words } }
        shot("A link that doesn't work")
        type("nope", checkNotNull(world.sent))
        tap("Connect")
        sees("shakshuka")
        shot("In Sam's realm")
        toSettings("Settings without an account")
    },
    Scenario(
        "app-only",
        "App update out",
        "Update the app from settings, and restart into it.",
        { signedIn(releases = now + app3) },
    ) {
        inside("Something waits in settings")
        toSettings()
        appUpdates()
        toSettings("The new version")
    },
    Scenario(
        "worker-only",
        "Worker update out",
        "Update the worker from settings with the Cloudflare login there is.",
        { signedIn(releases = now + worker2) },
    ) {
        inside("Something waits in settings")
        toSettings()
        tap("Update")
        workerUpdates()
    },
    Scenario(
        "token-worker-update",
        "Signed in by token, worker update out",
        "There's no Cloudflare login yet, so updating asks for one first.",
        { World(FakeCloud(worker = runs("v0.1.0")), releases = now + worker2, prefs = { token() }, seed = NodeWorker::fewNotes) },
    ) {
        toSettings()
        tap("Update")
        shot("Waiting on the browser")
        world.allow()
        workerUpdates()
    },
    Scenario(
        "both",
        "App and worker updates out",
        "One Update does the app, then the worker once the app restarts.",
        { signedIn(releases = now + app3 + worker2) },
    ) {
        toSettings()
        appUpdates()
        sees("Your server runs v0.2.0 now.", within = 120_000)
        shot("The worker followed by itself")
        toSettings("Both done")
    },
    Scenario(
        "half-way",
        "Restarted half way through both",
        "The app was updated and closed before the worker was: opening it goes on.",
        {
            signedIn("0.3.0", now + app3 + worker2) {
                keptRealms()
                Remembered(this, "updating", UpdateAsked.serializer()).set(UpdateAsked(Semver(0, 3, 0)))
            }
        },
    ) {
        until("work under way") { nodes().any { "something is under way" in it.words } }
        shot("Opened again", moving = true)
        toSettings("Settings meanwhile")
        sees("Up to date.", within = 120_000)
        shot("Done")
    },
    Scenario(
        "needs-newer-app",
        "Worker needs a newer app, none out",
        "The newest worker speaks a protocol no released app does yet.",
        { signedIn(releases = now + LabRelease("worker/v0.3.0", Api.VERSION + 1)) },
    ) {
        inside("The feed")
        toSettings()
    },
    Scenario(
        "newer-app-out",
        "Worker needs a newer app, which is out",
        "Update the app, then restart. The lab ends there: this build can't become one that speaks the new protocol.",
        { signedIn(releases = now + LabRelease("app/v0.4.0", Api.VERSION + 1) + LabRelease("worker/v0.3.0", Api.VERSION + 1)) },
    ) {
        toSettings()
        tap("Update")
        sees("is installed.")
        shot("Installed")
    },
    Scenario(
        "server-newer",
        "Server newer than the app",
        "The worker was updated from another device, and no newer app is out.",
        { signedIn(worker = runs("v0.3.0", Api.VERSION + 1)) },
    ) {
        inside("The feed")
        toSettings()
    },
    Scenario(
        "other-fork",
        "A fork's worker",
        "The worker runs someone's fork, which this app doesn't update.",
        { signedIn(releases = now + worker2, worker = runs("v9.1.0", fork = "sam/realm-plus")) },
    ) {
        inside("The feed")
        toSettings()
    },
    Scenario(
        "current",
        "Everything up to date",
        "Check for updates, and change the addresses: jo.dev is on the account, with a DNS record in the way.",
        { signedIn() },
    ) {
        toSettings()
        tap("Check again")
        shot("Checked again")
        tap("Add a domain")
        sees("Subdomain")
        tap("jo.dev")
        shot("Adding a domain")
        tap("Add")
        sees("has DNS records already")
        shot("A record in the way")
        tap("Delete them")
        until("the domain") { nodes().any { it.says("realm.jo.dev") } && nodes().none { "Putting realm" in it.words } }
        shot("Two addresses")
        tap("Remove")
        shot("Asked before removing")
    },
    Scenario(
        "github-limited",
        "GitHub limits this network",
        "Nothing can be looked up until GitHub lets this network ask again.",
        { signedIn(releases = now + worker2, troubles = setOf(Trouble.GitHubLimited)) },
    ) {
        toSettings()
        world.troubles -= Trouble.GitHubLimited
        world.restart()
        toSettings("Opened again once the limit is over")
    },
    Scenario(
        "new-person-limited",
        "New person, GitHub limits this network",
        "Deploying needs a release from GitHub, which isn't answering this network.",
        { fresh(troubles = setOf(Trouble.GitHubLimited)) },
    ) {
        logIn()
        sees("Can't find a release")
        shot("No release to deploy")
        world.troubles -= Trouble.GitHubLimited
        tap("Check again")
        sees("A release to deploy")
        shot("Checked again")
    },
    Scenario(
        "offline",
        "Offline",
        "Opened with no network, from what was kept. Go back online in the panel, and check again.",
        { signedIn(releases = now + worker2, troubles = setOf(Trouble.Offline)) { keptBefore() } },
    ) {
        shot("Opened offline")
        toSettings()
        tap("Check again")
        shot("Checked while offline")
        world.troubles -= Trouble.Offline
        tap("Check again")
        sees("A newer version is out.")
        shot("Back online")
    },
    Scenario(
        "offline-nothing-kept",
        "Offline, with nothing kept",
        "The same, but this device has kept nothing about the server or the releases.",
        { signedIn(releases = now + worker2, troubles = setOf(Trouble.Offline)) },
    ) {
        shot("Opened offline")
        toSettings()
        pass(30_000)
        shot("Half a minute later")
        world.troubles -= Trouble.Offline
        pass(30_000)
        shot("Back online for half a minute")
        tap("Back")
        toSettings("Settings opened again")
    },
    Scenario(
        "new-person-offline",
        "New person, offline",
        "Try to log in with no network.",
        { fresh(troubles = setOf(Trouble.Offline)) },
    ) {
        logIn()
        shot("Logged in, and nothing answers")
    },
    Scenario(
        "upload-fails",
        "Deploying fails",
        "Cloudflare refuses the upload. Put it right in the panel, then retry.",
        { fresh(troubles = setOf(Trouble.UploadFails)) },
    ) {
        logIn()
        sees("Room for a D1 database")
        tap("Deploy")
        sees("Retry")
        shot("The deploy failed")
        world.troubles -= Trouble.UploadFails
        tap("Retry")
        inside("Retried")
    },
    Scenario(
        "sign-out-deploying",
        "Signing out while it deploys",
        "Deploy, then open settings and sign out before it's done.",
        { fresh(troubles = setOf(Trouble.SlowToAnswer)) },
    ) {
        logIn()
        sees("Room for a D1 database")
        tap("Deploy")
        sees("Uploading the worker")
        toSettings("Settings while it deploys")
        tap("Sign out")
        shot("Signed out", moving = true)
        pass(90_000)
        shot("Once the worker answers")
    },
    Scenario(
        "update-fails",
        "Updating the worker fails",
        "Cloudflare refuses the upload. Put it right in the panel, then update again.",
        { signedIn(releases = now + worker2, troubles = setOf(Trouble.UploadFails)) },
    ) {
        toSettings()
        tap("Update")
        sees("Uploading the script failed", within = 60_000)
        shot("The update failed")
        world.troubles -= Trouble.UploadFails
        tap("Update")
        workerUpdates()
    },
    Scenario(
        "download-fails",
        "Downloading the app fails",
        "The download breaks off. Put it right in the panel, then try again.",
        { signedIn(releases = now + app3, troubles = setOf(Trouble.DownloadFails)) },
    ) {
        toSettings()
        tap("Update")
        sees("Can't download")
        shot("The download failed")
        world.troubles -= Trouble.DownloadFails
        tap("Try again")
        sees("is installed.")
        shot("Installed")
    },
    Scenario(
        "slow-to-answer",
        "Deployed, but not answering yet",
        "A new address can take minutes. The app signs in as soon as it answers, 75 s here.",
        { fresh(troubles = setOf(Trouble.SlowToAnswer)) },
    ) {
        logIn()
        sees("Room for a D1 database")
        deploys()
        sees("Waiting for")
        pass(30_000)
        shot("Half a minute of waiting", moving = true)
        sees("is coming up", within = 90_000)
        shot("Deployed, and coming up")
        inside("Signed in once it answered")
    },
    Scenario(
        "update-slow-to-answer",
        "Updated, but still the old worker",
        "The new worker is uploaded, and the old one goes on answering for 75 s.",
        { signedIn(releases = now + worker2, troubles = setOf(Trouble.SlowToAnswer)) },
    ) {
        toSettings()
        tap("Update")
        sees("Waiting for")
        pass(10_000)
        shot("Waiting for it", moving = true)
        sees("is uploaded, but", within = 90_000)
        shot("Not running it yet")
        pass(30_000)
        shot("Half a minute later")
        tap("Update")
        settle()
        shot("Updating again")
    },
    Scenario(
        "using-it",
        "Using it",
        "Realms with every kind of item, on the real worker. Send text and files, share, search, rename and delete.",
        {
            World(FakeCloud(worker = runs("v0.1.0")), prefs = { cloudflare() }, seed = {
                realm("Lisbon trip").let {
                    note("flight TP1351 lands 9:40, taxi rank is left of arrivals", it)
                    file("boarding-pass.pdf", "application/pdf", Samples.page(), it)
                }
                realm("Ideas")
                note("https://developers.cloudflare.com/r2/", src = "cli")
                file("voice-memo.wav", "audio/wav", Samples.tone())
                file("ferry.mp4", "video/mp4", Samples.video())
                file("lease-draft.pdf", "application/pdf", Samples.page(), src = "cli")
                file("sunset.png", "image/png", Samples.sunset())
                note("buy oat milk, coffee beans\nand call the landlord about the heating")
            })
        },
    ) {
        sees("buy oat milk")
        until("the picture") { nodes().any { "sunset.png" in it.words } }
        until("a look inside the video and the sound") { listOf("0:04", "0:02").all { t -> nodes().any { t in it.words } } }
        shot("Every kind of item")
        type("Dump something…", "sent from the lab")
        tap("Send")
        sent()
        shot("A note sent")
        world.picks = { listOf(SampleFile("harbour.png", "image/png", Samples.sunset())) }
        tap("Attach files")
        settle()
        shot("A file staged")
        tap("Send")
        until("the file") { nodes().any { "harbour.png" in it.words } }
        sent()
        shot("The file sent")
        tap("${tabs()}")
        sees("Lisbon trip")
        shot("The realms")
        toSettings()
    },
)
