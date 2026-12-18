package io.github.kanylbullen.tung.server

import io.github.kanylbullen.tung.server.push.EndpointGuard
import io.github.kanylbullen.tung.server.push.FcmSender
import io.github.kanylbullen.tung.server.push.FcmServiceAccount
import io.github.kanylbullen.tung.server.push.HostResolver
import io.github.kanylbullen.tung.server.push.PushOutcome
import io.github.kanylbullen.tung.server.push.UnifiedPushSender
import io.github.kanylbullen.tung.server.push.isInternal
import io.github.kanylbullen.tung.server.push.pushHttpClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The two senders' answers to what FCM and a distributor can say, and the FCM configuration. No database. */
class PushSenderTest {

    @Test
    fun unifiedPushOutcomes() = FakeHttp().use { distributor ->
        distributor.respond = { request ->
            when (request.path) {
                "/ok" -> 201 to ""
                "/gone" -> 410 to ""
                "/missing" -> 404 to ""
                "/moved" -> 302 to ""
                else -> 503 to ""
            }
        }
        val sender = UnifiedPushSender(pushHttpClient(), EndpointGuard(allowPrivate = true))
        runBlocking {
            assertEquals(PushOutcome.Sent, sender.send("${distributor.url}/ok"))
            assertEquals(PushOutcome.Gone, sender.send("${distributor.url}/gone"))
            assertEquals(PushOutcome.Gone, sender.send("${distributor.url}/missing"))
            assertIs<PushOutcome.Failed>(sender.send("${distributor.url}/moved"), "redirects are not followed")
            assertIs<PushOutcome.Failed>(sender.send("${distributor.url}/down"))
            val closedPort = ServerSocket(0).use { it.localPort }
            val unreachable = sender.send("http://127.0.0.1:$closedPort/up/secret-capability")
            assertIs<PushOutcome.Failed>(unreachable)
            assertTrue("secret-capability" !in unreachable.reason, unreachable.reason)
        }
    }

    @Test
    fun aRedirectIsNotFollowedAndOnlyTheFixedBodyIsSent() = FakeHttp().use { distributor ->
        distributor.respond = { request -> if (request.path == "/moved") 307 to "" else 200 to "" }
        distributor.responseHeaders = { request -> if (request.path == "/moved") mapOf("Location" to "${distributor.url}/target") else emptyMap() }
        val sender = UnifiedPushSender(pushHttpClient(), EndpointGuard(allowPrivate = true))
        runBlocking { assertIs<PushOutcome.Failed>(sender.send("${distributor.url}/moved")) }
        assertEquals(1, distributor.to("/moved").size)
        assertEquals("""{"type":"sync"}""", distributor.to("/moved").single().body)
        assertEquals(emptyList(), distributor.to("/target"), "the redirect was followed")
    }

    @Test
    fun aLongAnswerIsNotReadToTheEnd() = FakeHttp().use { distributor ->
        distributor.respond = { 200 to "x".repeat(4 * 1024 * 1024) }
        val sender = UnifiedPushSender(pushHttpClient(), EndpointGuard(allowPrivate = true))
        runBlocking { assertEquals(PushOutcome.Sent, sender.send("${distributor.url}/big")) }
    }

    @Test
    fun theGuardIsCheckedAgainAtSendTime() = FakeHttp().use { distributor ->
        // Registered while it was allowed (or resolved elsewhere); now the instance refuses private addresses.
        val sender = UnifiedPushSender(pushHttpClient(), EndpointGuard(allowPrivate = false, resolver = TestResolver))
        runBlocking {
            val outcome = sender.send("${distributor.url}/up/secret")
            assertIs<PushOutcome.Failed>(outcome)
            assertTrue("secret" !in outcome.reason, outcome.reason)
            assertIs<PushOutcome.Failed>(sender.send("https://internal.example.org/up/secret"))
        }
        assertEquals(emptyList(), distributor.requests, "nothing reached the internal address")
    }

    @Test
    fun internalAddresses() {
        val internal = listOf(
            "0.0.0.0", "10.1.2.3", "127.0.0.1", "100.64.0.1", "100.127.255.254", "169.254.169.254", "172.16.0.1",
            "172.31.255.255", "192.168.0.1", "224.0.0.251", "255.255.255.255", "::", "::1", "fe80::1", "fc00::1",
            "fd12:3456::1", "fec0::1", "ff02::1", "::ffff:10.0.0.1", "::10.0.0.1",
        )
        val public = listOf("8.8.8.8", "100.63.255.255", "100.128.0.1", "172.15.0.1", "172.32.0.1", "192.169.0.1", "2606:4700::1111")
        internal.forEach { assertTrue(isInternal(InetAddress.getByName(it)), "$it is internal") }
        public.forEach { assertTrue(!isInternal(InetAddress.getByName(it)), "$it is public") }
    }

    @Test
    fun fcmOutcomesAndTokenRefreshAfter401() = FakeHttp().use { google ->
        var sendStatus = 200 to "{}"
        google.respond = { request ->
            if (request.path == "/token") 200 to """{"access_token": "tok-${google.to("/token").size}", "expires_in": 3600}""" else sendStatus
        }
        val account = FcmServiceAccount.parse(serviceAccountJson(rsaKeyPair(), "${google.url}/token", projectId = "p"))
        val sender = FcmSender(account, pushHttpClient(), google.url)
        runBlocking {
            assertEquals(PushOutcome.Sent, sender.send("t"))
            sendStatus = 400 to """{"error": {"status": "INVALID_ARGUMENT", "details": [{"errorCode": "UNREGISTERED"}]}}"""
            assertEquals(PushOutcome.Gone, sender.send("t"))
            sendStatus = 400 to """{"error": {"status": "INVALID_ARGUMENT"}}"""
            assertIs<PushOutcome.Failed>(sender.send("t"))
            sendStatus = 404 to ""
            assertEquals(PushOutcome.Gone, sender.send("t"))
            sendStatus = 500 to ""
            assertIs<PushOutcome.Failed>(sender.send("t"))
            assertEquals(1, google.to("/token").size, "one token for all of these")

            sendStatus = 401 to """{"error": {"status": "UNAUTHENTICATED"}}"""
            assertIs<PushOutcome.Failed>(sender.send("t"))
            sendStatus = 200 to "{}"
            assertEquals(PushOutcome.Sent, sender.send("t"))
            assertEquals(2, google.to("/token").size, "a 401 drops the cached token")
            assertEquals("Bearer tok-2", google.to("/v1/projects/p/messages:send").last().headers["authorization"])
        }
    }

    @Test
    fun aFailingTokenEndpointIsAFailedPush() = FakeHttp().use { google ->
        google.respond = { 400 to """{"error": "invalid_grant"}""" }
        val account = FcmServiceAccount.parse(serviceAccountJson(rsaKeyPair(), "${google.url}/token"))
        val outcome = runBlocking { FcmSender(account, pushHttpClient(), google.url).send("t") }
        assertIs<PushOutcome.Failed>(outcome)
        assertTrue(google.to("/v1/projects/tung-test/messages:send").isEmpty())
    }

    @Test
    fun theServiceAccountComesInlineOrFromAFile() {
        val json = serviceAccountJson(rsaKeyPair(), "https://oauth2.googleapis.com/token")
        val base = mapOf("DATABASE_URL" to "jdbc:postgresql://x/y")
        assertNull(ServerConfig.fromEnv(base).fcmServiceAccount, "absent: FCM off")
        assertNull(ServerConfig.fromEnv(base + ("TUNG_FCM_SERVICE_ACCOUNT_JSON" to " ")).fcmServiceAccount, "empty: FCM off")

        val inline = assertNotNull(ServerConfig.fromEnv(base + ("TUNG_FCM_SERVICE_ACCOUNT_JSON" to json)).fcmServiceAccount)
        assertEquals("tung-test", inline.projectId)
        assertEquals("push@tung-test.iam.gserviceaccount.com", inline.clientEmail)
        assertTrue("PRIVATE" !in inline.toString() && "PRIVATE" !in ServerConfig.fromEnv(base + ("TUNG_FCM_SERVICE_ACCOUNT_JSON" to json)).toString())

        val file = File.createTempFile("tung-sa", ".json").apply { deleteOnExit(); writeText(json) }
        val fromFile = assertNotNull(ServerConfig.fromEnv(base + ("TUNG_FCM_SERVICE_ACCOUNT_JSON" to file.path)).fcmServiceAccount)
        assertEquals("tung-test", fromFile.projectId)
    }

    @Test
    fun aBrokenServiceAccountStopsTheServer() {
        val base = mapOf("DATABASE_URL" to "jdbc:postgresql://x/y")
        fun config(value: String) = ServerConfig.fromEnv(base + ("TUNG_FCM_SERVICE_ACCOUNT_JSON" to value))
        val missing = assertFailsWith<ConfigException> { config("/no/such/service-account.json") }
        assertTrue("/no/such/service-account.json" in missing.message.orEmpty(), missing.message)
        assertFailsWith<ConfigException> { config("{not json") }
        assertFailsWith<ConfigException> { config("""{"type": "service_account", "project_id": "p", "client_email": "e"}""") }
        val badKey = assertFailsWith<ConfigException> {
            config("""{"type": "service_account", "project_id": "p", "client_email": "e", "private_key": "-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n"}""")
        }
        assertTrue("AAAA" !in badKey.message.orEmpty(), "the key never appears in a message")
        assertFailsWith<ConfigException> { config("""{"type": "authorized_user", "project_id": "p"}""") }
    }

    @Test
    fun slowAndSaturatedDnsIsBoundedAndIsolatedFromDispatchersIo() = runBlocking {
        val started = CountDownLatch(2)
        val release = CountDownLatch(1)
        val hangingResolver = HostResolver { host ->
            when (host) {
                "slow.example.org", "slow2.example.org" -> {
                    started.countDown()
                    try {
                        release.await(5, TimeUnit.SECONDS)
                    } catch (_: InterruptedException) {
                        // cancelled on timeout or guard.close()
                    }
                    listOf(InetAddress.getByName("159.203.148.75"))
                }
                "fast.example.org" -> listOf(InetAddress.getByName("159.203.148.75"))
                else -> throw UnknownHostException(host)
            }
        }

        // 1. Timeout in EndpointGuard.check and UnifiedPushSender.send
        EndpointGuard(
            allowPrivate = false,
            resolver = HostResolver {
                Thread.sleep(500)
                listOf(InetAddress.getByName("159.203.148.75"))
            },
            lookupTimeout = Duration.ofMillis(80),
            maxConcurrentLookups = 2,
            maxLookupsPerOwner = 1,
        ).use { timedOutGuard ->
            val checkReason = assertNotNull(timedOutGuard.check("https://timeout.example.org/up", ownerKey = "alice"))
            assertTrue("too long" in checkReason, checkReason)
            val senderOutcome = UnifiedPushSender(pushHttpClient(), timedOutGuard).send("https://timeout.example.org/up")
            assertIs<PushOutcome.Failed>(senderOutcome)
            assertTrue("too long" in senderOutcome.reason, senderOutcome.reason)
        }

        // 2. Per-owner cap + global pool cap + Dispatchers.IO non-starvation
        EndpointGuard(
            allowPrivate = false,
            resolver = hangingResolver,
            lookupTimeout = Duration.ofSeconds(3),
            maxConcurrentLookups = 2,
            maxLookupsPerOwner = 1,
        ).use { guard ->
            val slow1 = async { guard.check("https://slow.example.org/up", ownerKey = "alice") }
            assertTrue(withContext(Dispatchers.Default) {
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
                while (started.count > 1 && System.nanoTime() < deadline) Thread.sleep(5)
                started.count <= 1
            })

            // Same owner cannot start a second concurrent lookup, while another owner succeeds cleanly.
            val ownerBusy = assertNotNull(guard.check("https://fast.example.org/up", ownerKey = "alice"))
            assertTrue("already in progress" in ownerBusy, ownerBusy)
            assertNull(guard.check("https://fast.example.org/up", ownerKey = "bob"))

            // Saturate the second global slot too with bob.
            val slow2 = async { guard.check("https://slow2.example.org/up", ownerKey = "bob") }
            assertTrue(withContext(Dispatchers.Default) {
                started.await(2, TimeUnit.SECONDS)
            })

            // Global pool full: third owner fails fast, while Dispatchers.IO remains free.
            val globalBusy = assertNotNull(guard.check("https://fast.example.org/up", ownerKey = "carol"))
            assertTrue("already in progress" in globalBusy, globalBusy)
            val ioRan = withTimeoutOrNull(500) { withContext(Dispatchers.IO) { "ok" } }
            assertEquals("ok", ioRan, "Dispatchers.IO must not be starved by saturated DNS lookups")

            release.countDown()
            assertNull(slow1.await())
            assertNull(slow2.await())
        }
    }
}
