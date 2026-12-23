// The network the lab's app talks to. It takes the place of the HTTP engine the app finds on its own, so the real
// App runs on it unchanged, and nothing it asks leaves this machine.
package realm.desktop.lab

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientEngineContainer
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineDispatcher
import okhttp3.Interceptor
import okhttp3.Response
import java.net.UnknownHostException

/** Hands every request to [world]'s stand-ins once [join]ed; before that, HTTP clients get their usual engine, to reach only this machine with. */
internal object Wire : HttpClientEngineFactory<HttpClientEngineConfig> {
    @Volatile var world: World? = null

    /** What the stand-ins run on, and wait on. */
    lateinit var dispatcher: CoroutineDispatcher
        private set

    private var joined = false

    /** Takes over the network, answering on [on]; fails if HTTP clients would still reach the real one. */
    fun join(on: CoroutineDispatcher) {
        dispatcher = on
        joined = true
        HttpClient().use { check(it.engine is MockEngine) { "the lab isn't between the app and the network: ${it.engine}" } }
    }

    override fun create(block: HttpClientEngineConfig.() -> Unit): HttpClientEngine {
        if (!joined) return OkHttp.create { config { addInterceptor(::here) } }
        val config = MockEngineConfig().apply { dispatcher = Wire.dispatcher }
        config.addHandler { req -> checkNotNull(world) { "no scenario is open" }.answer(this, req) }
        return MockEngine(config)
    }

    private fun here(chain: Interceptor.Chain): Response {
        val host = chain.request().url.host
        if (host !in setOf("127.0.0.1", "localhost", "::1")) throw UnknownHostException("$host isn't this machine, and tests stay on it")
        return chain.proceed(chain.request())
    }
}

/** Puts [Wire] ahead of the engines HTTP clients find by themselves. */
class WireContainer : HttpClientEngineContainer {
    override val factory: HttpClientEngineFactory<*> = Wire
    override val priority = Double.MAX_VALUE
}
