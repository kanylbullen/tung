package io.github.kanylbullen.tung.server

import io.github.kanylbullen.tung.core.CoreCatalog
import io.github.kanylbullen.tung.server.auth.IdProvider
import io.github.kanylbullen.tung.server.auth.IdTokens
import io.github.kanylbullen.tung.server.command.CommandService
import io.github.kanylbullen.tung.server.command.ServerCatalogue
import io.github.kanylbullen.tung.server.mcp.McpReads
import io.github.kanylbullen.tung.server.mcp.TungMcp
import io.github.kanylbullen.tung.core.sync.DEVICE_HEADER
import io.github.kanylbullen.tung.core.sync.PushTransport
import io.github.kanylbullen.tung.server.oauth.OAuthStore
import io.github.kanylbullen.tung.server.routes.siteRoutes
import io.github.kanylbullen.tung.server.push.ApnsSender
import io.github.kanylbullen.tung.server.push.DisabledPushSender
import io.github.kanylbullen.tung.server.push.EndpointGuard
import io.github.kanylbullen.tung.server.push.FcmSender
import io.github.kanylbullen.tung.server.push.PushService
import io.github.kanylbullen.tung.server.push.PushStore
import io.github.kanylbullen.tung.server.push.UnifiedPushSender
import io.github.kanylbullen.tung.server.push.pushHttpClient
import io.github.kanylbullen.tung.server.routes.ExchangeTransport
import io.github.kanylbullen.tung.server.routes.McpSessions
import io.github.kanylbullen.tung.server.routes.commandRoutes
import io.github.kanylbullen.tung.server.routes.mcpRoutes
import io.github.kanylbullen.tung.server.routes.oauthRoutes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.ApplicationStopping
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.bearer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.plugins.forwardedheaders.XForwardedHeaders
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import io.ktor.server.routing.routing
import io.ktor.util.AttributeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.slf4j.event.Level
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes

fun main() {
    val config = try {
        ServerConfig.fromEnv()
    } catch (e: ConfigException) {
        System.err.println("tung-server: ${e.message}")
        exitProcess(1)
    }
    val db = try {
        Db.connect(config)
    } catch (e: ConfigException) {
        System.err.println("tung-server: ${e.message}")
        exitProcess(1)
    }
    embeddedServer(Netty, port = config.port, host = "0.0.0.0") { module(config, db) }.start(wait = true)
}

/** The application's [PushService], for tests that wait for pushes to settle. */
val PushServiceKey = AttributeKey<PushService>("PushService")

/**
 * The whole application. [db] is opened from [config] unless given; it is
 * closed when the application stops.
 */
fun Application.module(config: ServerConfig, db: Db = Db.connect(config)) {
    // Push (issue #34): an empty "sync now" to the user's other devices after every change.
    // Never to an internal address unless the instance allows it (TUNG_PUSH_ALLOW_PRIVATE): at registration and at every send.
    val pushGuard = EndpointGuard(config.pushAllowPrivate, config.pushResolver)
    val pushStore = PushStore(db, pushGuard)
    val pushHttp = pushHttpClient()
    val push = PushService(
        pushStore,
        listOf(
            UnifiedPushSender(pushHttp, pushGuard),
            config.fcmServiceAccount?.let { FcmSender(it, pushHttp, config.fcmBaseUrl) } ?: DisabledPushSender(PushTransport.FCM),
            config.apns?.let { ApnsSender(it, pushHttp, config.apnsBaseUrl ?: it.baseUrl) } ?: DisabledPushSender(PushTransport.APNS),
        ),
        config.pushDebounceMillis,
    )
    attributes.put(PushServiceKey, push)
    monitor.subscribe(ApplicationStopped) {
        push.close()
        db.close()
    }

    // Sign in with Google (issue #51), only with a client id.
    // Only with TUNG_PUBLIC_URL (issue #155): the nonce binds a token to the server's address, which must not come from the request's Host.
    if (config.googleClientIds.isNotEmpty() && config.publicUrl == null) {
        log.warn("TUNG_GOOGLE_CLIENT_ID is set without TUNG_PUBLIC_URL: Sign in with Google is off, because its tokens are bound to the public address.")
    }
    val google = config.googleClientIds.takeIf { it.isNotEmpty() && config.publicUrl != null }?.let { IdTokens(IdProvider.GOOGLE, it, config.googleJwksUrl, config.clock) }
    // Sign in with Apple, only with a Services ID (the web) or a bundle id (an iPhone app).
    val apple = config.appleClientIds.takeIf { it.isNotEmpty() }?.let { IdTokens(IdProvider.APPLE, it, config.appleJwksUrl, config.clock) }
    // Welcome emails (a new account, a test sign-up), only with TUNG_RESEND_API_KEY; sent on the application's scope.
    val welcome = WelcomeMail(config.mailer, config.publicUrl, this, testInvite = config.testerSignups, testerGroup = config.testerGroupUrl.takeIf { config.testerSignups })
    val accounts = Accounts(db, google, welcome, config.clock, apple)
    val exercises = ExerciseStore(db)
    val workouts = WorkoutStore(db, exercises)

    val catalogue = Application::class.java.getResourceAsStream("/catalog/core.json")
        ?.use { CoreCatalog.parse(it.readBytes().toString(Charsets.UTF_8)) }
        ?: error("catalog/core.json is missing from the classpath")
    exercises.seedCatalogue(db.database, catalogue)
    val routines = RoutineStore(db, exercises)
    val sync = SyncStore(db, catalogue, config.clock)

    // Commands, OAuth and MCP (issue #29): every change an assistant or a script makes goes through the one command handler.
    val serverCatalogue = ServerCatalogue.fromClasspath()
    val commands = CommandService(db, serverCatalogue, workouts, notifier = push)
    val oauth = OAuthStore(db)
    // Registration is open, so unused clients are deleted: once at start, then daily (OAuthStore.sweepUnusedClients).
    val oauthSweep = launch(Dispatchers.IO) {
        while (isActive) {
            try {
                val deleted = oauth.sweepUnusedClients()
                if (deleted > 0) log.info("Deleted {} OAuth client(s) unused for 90 days", deleted)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.warn("The sweep of unused OAuth clients failed; it runs again in 24 h", e)
            }
            delay(OAuthStore.CLIENT_SWEEP_INTERVAL_MS)
        }
    }
    monitor.subscribe(ApplicationStopping) { oauthSweep.cancel() }
    val admins = Admins(db, config.adminEmails, requireProof = accounts.google != null || accounts.apple != null)
    val feedback = FeedbackStore(db, admins, config.clock)
    val mcp = TungMcp(commands, McpReads(db, serverCatalogue, workouts, routines), feedback)
    val mcpTransport = ExchangeTransport().also { runBlocking { mcp.server.connect(it) } }
    val mcpSessions = McpSessions()

    install(ContentNegotiation) { json(ApiJson) }
    if (config.trustProxy) {
        // The last hop is the address our proxy saw; earlier entries come from the client and can be forged.
        // Only X-Forwarded-For: the proxies in front (Traefik, cloudflared, Caddy) append to it, but pass an
        // RFC 7239 `Forwarded` header from the client through untouched. Ktor's ForwardedHeaders, installed
        // after this one, would take the address from that header instead, and a client could pick a new
        // address for every request and walk past every per-address rate limit.
        //
        // With TUNG_CLIENT_IP_HEADER (CF-Connecting-IP behind Cloudflare) that one header replaces
        // X-Forwarded-For: behind a tunnel, X-Forwarded-For's last hop is the tunnel's own address,
        // which every client would share. A request without the header keeps the connection's address.
        install(XForwardedHeaders) {
            config.clientIpHeader?.let { header ->
                forHeaders.clear()
                forHeaders.add(header)
            }
            useLastProxy()
        }
    }
    install(CallLogging) {
        level = Level.INFO
        filter { it.request.path() != "/healthz" }
        // `DELETE /api/v1/testers/{email}` carries an address in the path: never log it.
        format { call ->
            val path = call.request.path()
            val shown = if (path.startsWith("/api/v1/testers/")) "/api/v1/testers/{email}" else path
            "${call.response.status()}: ${call.request.httpMethod.value} - $shown"
        }
    }
    // Bearer tokens, no cookies: any origin may call the API with a token it holds.
    install(CORS) {
        anyHost()
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        // The device id every sync and push registration carries. A browser
        // client (web/) sends it too, and the preflight refuses a header that
        // is not listed, which the phone never notices.
        allowHeader(DEVICE_HEADER)
        // Streamable HTTP, for MCP clients that run in a browser.
        allowHeader("Mcp-Session-Id")
        allowHeader("MCP-Protocol-Version")
        exposeHeader("Mcp-Session-Id")
        exposeHeader(HttpHeaders.WWWAuthenticate)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
    }
    // The CSP and the other browser headers, by page group (issue #157).
    install(SecurityHeaders) { publicUrl = config.publicUrl }
    install(RateLimit) {
        register(AUTH_RATE_LIMIT) {
            rateLimiter(limit = config.authRequestsPerMinute, refillPeriod = 1.minutes)
            requestKey { call -> clientKey(call) }
        }
        register(OAUTH_TOKEN_RATE_LIMIT) {
            rateLimiter(limit = config.tokenRequestsPerMinute, refillPeriod = 1.minutes)
            requestKey { call -> clientKey(call) }
        }
    }
    install(Authentication) {
        bearer(BEARER) {
            realm = "tung"
            authenticate { credential -> accounts.authenticate(credential.token) }
        }
    }
    installErrorPages()

    // Every request body is capped (issue #149); routes that take more or less say so with bodyLimit.
    routing { install(RequestBodyLimit) { maxBytes = DEFAULT_MAX_BODY_BYTES } }
    routing { apiRoutes(config, db, accounts, exercises, workouts, routines, sync, pushStore, push, commands, admins, feedback, welcome) }
    routing { siteRoutes(config, accounts) }
    routing {
        commandRoutes(commands)
        oauthRoutes(config, accounts, oauth)
        mcpRoutes(config, accounts, mcp, mcpTransport, mcpSessions)
    }

    log.info("tung-server ready{}", config.publicUrl?.let { " at $it" } ?: "")
}
