// What scenarios start from: what Jo keeps on this device, what the worker runs, and what is out.
package realm.desktop.lab

import kotlinx.serialization.builtins.ListSerializer
import realm.Account
import realm.Addresses
import realm.Api
import realm.Cloudflare
import realm.CloudflareLogin
import realm.Connection
import realm.Daily
import realm.Info
import realm.Listed
import realm.Manifest
import realm.Prefs
import realm.Realm
import realm.Releases
import realm.Remembered
import realm.Secret
import realm.Semver
import realm.ServerFacts
import realm.Zone
import realm.desktop.FakeCloud
import realm.saveOwn

private const val HOME = "https://realm.jo.workers.dev"

internal fun login() = CloudflareLogin(Secret("cf"), Secret("r"), Cloudflare.now() + 3600, "a1")

internal fun Prefs.cloudflare() = saveOwn(Connection.ByCloudflare(HOME, login()))

internal fun Prefs.token() = saveOwn(Connection.ByToken(HOME, Secret("dev")))

internal fun Prefs.keptRealms() =
    Remembered(this, "realms", ListSerializer(Realm.serializer())).set(listOf(Realm("main", "Main", count = 2)))

/** What a run before kept of the server and the releases, when nothing was new. */
internal fun Prefs.keptBefore() {
    val jo = Account("a1", "Jo's account")
    val info = Info(version = Api.VERSION, scope = "owner", build = "v0.1.0")
    val facts =
        ServerFacts(HOME, info, Addresses(jo, HOME, workersDevOn = true, domains = emptyList(), zones = listOf(Zone("z1", "jo.dev"))))
    Remembered(this, "server-facts/$HOME", ServerFacts.serializer()).set(facts)
    keptRealms()
    val manifest = Manifest(version = Api.VERSION, name = "realm", mainModule = "worker.js", sha256 = "", compatibilityDate = "2026-10-01")
    val worker = Listed("worker/v0.1.0", Semver(0, 1, 0), mapOf("worker.js" to ""), manifest)
    Daily(this, "releases", Releases.serializer()).set(Releases(listOf(Listed("app/v0.2.0", Semver(0, 2, 0), emptyMap())), listOf(worker)))
}

/** What Jo's worker says it runs: release [build], speaking [protocol]. */
internal fun runs(build: String, protocol: Int = Api.VERSION, fork: String? = null) =
    """{"version":$protocol,"scope":"owner","build":"$build"${fork?.let { ""","fork":"$it"""" }.orEmpty()}}"""

internal val app3 = LabRelease("app/v0.3.0", Api.VERSION)
internal val worker2 = LabRelease("worker/v0.2.0", Api.VERSION)
internal val now = World.NOTHING_NEW

internal fun NodeWorker.fewNotes() {
    note("buy oat milk, coffee beans\nand call the landlord about the heating")
    note("https://developers.cloudflare.com/r2/", src = "cli")
}

/** Jo's app, signed in with Cloudflare to a worker that runs v0.1.0 unless [worker] says otherwise. */
internal fun signedIn(
    installed: String = "0.2.0",
    releases: List<LabRelease> = now,
    troubles: Set<Trouble> = emptySet(),
    worker: String = runs("v0.1.0"),
    prefs: Prefs.() -> Unit = {},
) = World(
    FakeCloud(worker = worker),
    installed,
    releases,
    troubles,
    {
        cloudflare()
        prefs()
    },
    NodeWorker::fewNotes,
)

internal fun fresh(cloud: FakeCloud = FakeCloud(), troubles: Set<Trouble> = emptySet()) = World(cloud, troubles = troubles)
