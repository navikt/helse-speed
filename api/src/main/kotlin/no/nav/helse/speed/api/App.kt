package no.nav.helse.speed.api

import com.auth0.jwk.JwkProviderBuilder
import com.github.navikt.tbd_libs.azure.createAzureTokenClientFromEnvironment
import com.github.navikt.tbd_libs.naisful.naisApp
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal
import io.ktor.server.request.header
import io.ktor.server.routing.routing
import io.micrometer.core.instrument.Clock
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import io.prometheus.metrics.model.registry.PrometheusRegistry
import no.nav.helse.speed.api.pdl.PdlClient
import no.nav.sykepenger.libs.logging.navngittLogger
import org.slf4j.LoggerFactory
import redis.clients.jedis.DefaultJedisClientConfig
import redis.clients.jedis.HostAndPort
import redis.clients.jedis.JedisPool
import redis.clients.jedis.JedisPoolConfig
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.net.URI
import java.time.Duration

// naisful logger exception-meldinger i meldingsteksten, så loggerne den får skal bare til Team Logs
private val naisfulApplicationLogger = LoggerFactory.getLogger("tjenestekall.speed-api")
private val naisfulCallLogger = LoggerFactory.getLogger("tjenestekall.speed-api.CallLogging")
private val logger = navngittLogger("no.nav.helse.speed.api.App")
private val sikkerlogg = navngittLogger("tjenestekall")
private val objectmapper = jacksonObjectMapper()

fun main() {
    Thread.currentThread().setUncaughtExceptionHandler { _, e ->
        logger.error("Ufanget exception", e)
    }

    launchApp(System.getenv())
}

fun launchApp(env: Map<String, String>) {
    val azureApp =
        AzureApp(
            jwkProvider = JwkProviderBuilder(URI(env.getValue("AZURE_OPENID_CONFIG_JWKS_URI")).toURL()).build(),
            issuer = env.getValue("AZURE_OPENID_CONFIG_ISSUER"),
            clientId = env.getValue("AZURE_APP_CLIENT_ID"),
        )

    val jedisPool = lagJedistilkobling(env)

    val azureClient = createAzureTokenClientFromEnvironment(env)

    val pdlClient =
        PdlClient(
            baseUrl = env.getValue("PDL_URL"),
            accessTokenClient = azureClient,
            accessTokenScope = env.getValue("PDL_SCOPE"),
            objectMapper = objectmapper,
        )

    val meterRegistry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT, PrometheusRegistry.defaultRegistry, Clock.SYSTEM)
    val identtjeneste = Identtjeneste(jedisPool, pdlClient, objectmapper, meterRegistry)
    val app =
        naisApp(
            meterRegistry = meterRegistry,
            objectMapper = objectmapper,
            applicationLogger = naisfulApplicationLogger,
            callLogger = naisfulCallLogger,
            timersConfig = { call, _ ->
                val headersAsString =
                    call.request.headers
                        .entries()
                        .filterNot { (key, _) -> key.lowercase() == "authorization" }
                        .joinToString("; ") { "${it.key}=${it.value}" }
                sikkerlogg.info("Headere for request", "headers" to headersAsString)
                this
                    .tag("azp_name", call.principal<JWTPrincipal>()?.get("azp_name") ?: "n/a")
                    // https://github.com/linkerd/polixy/blob/main/DESIGN.md#l5d-client-id-client-id
                    // eksempel: <APP>.<NAMESPACE>.serviceaccount.identity.linkerd.cluster.local
                    .tag("konsument", call.request.header("L5d-Client-Id") ?: "n/a")
            },
            mdcEntries =
                mapOf(
                    "azp_name" to { call: ApplicationCall -> call.principal<JWTPrincipal>()?.get("azp_name") },
                    "konsument" to { call: ApplicationCall -> call.request.header("L5d-Client-Id") },
                ),
        ) {
            authentication { azureApp.konfigurerJwtAuth(this) }
            routing {
                authenticate {
                    api(identtjeneste)
                }
            }
        }
    app.start(wait = true)
}

private fun lagJedistilkobling(env: Map<String, String>): JedisPool {
    val uri = URI(env.getValue("VALKEY_URI_MELLOMLAGER"))
    val config =
        DefaultJedisClientConfig
            .builder()
            .user(env.getValue("VALKEY_USERNAME_MELLOMLAGER"))
            .password(env.getValue("VALKEY_PASSWORD_MELLOMLAGER"))
            .ssl(true)
            .hostnameVerifier { hostname, _ ->
                val evaluering = hostname == uri.host
                logger.info("Verifiserer vertsnavn for Valkey", "vertsnavn" to hostname, "godkjent" to evaluering.toString())
                evaluering
            }.build()
    val poolConfig =
        JedisPoolConfig().apply {
            minIdle = 1 // minimum antall ledige tilkoblinger
            setMaxWait(Duration.ofSeconds(3)) // maksimal ventetid på tilkobling
            testOnBorrow = true // tester tilkoblingen før lån
            testWhileIdle = true // tester ledige tilkoblinger periodisk
        }
    return JedisPool(poolConfig, HostAndPort(uri.host, uri.port), config)
}
