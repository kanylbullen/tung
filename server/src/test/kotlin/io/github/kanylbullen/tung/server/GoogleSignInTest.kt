package io.github.kanylbullen.tung.server

import com.sun.net.httpserver.HttpServer
import io.github.kanylbullen.tung.core.sync.googleNonceClaim
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.FormDataContent
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.Url
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import io.github.kanylbullen.tung.server.auth.GoogleNonces
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.net.InetSocketAddress
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.util.Base64
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

internal const val CLIENT_ID = "1234-web.apps.googleusercontent.com"
private const val OTHER_CLIENT_ID = "5678-other.apps.googleusercontent.com"

/** The address the test server answers to: `publicBaseUrl` without `TUNG_PUBLIC_URL`. */
internal const val TEST_ORIGIN = "http://localhost"

/**
 * Signs in with Google the way a client does (issue #155): a nonce from the
 * server, the token made by [make] from the claim for [origin] and that nonce,
 * both sent. [nonce] replaces the one sent (a missing, wrong or reused one).
 */
internal suspend fun HttpClient.googleSignIn(
    language: String? = null,
    origin: String = TEST_ORIGIN,
    nonce: String? = null,
    make: (claim: String) -> String,
): HttpResponse {
    val issued = post("/api/v1/auth/google/nonce").json()["nonce"]!!.str
    val token = make(googleNonceClaim(origin, issued))
    return post("/api/v1/auth/google") {
        jsonBody(
            buildJsonObject {
                put("id_token", token)
                put("nonce", nonce ?: issued)
                if (language != null) put("language", language)
            }.toString(),
        )
    }
}

/**
 * Google, as far as tung-server can tell: an RSA key pair per `kid`, and a
 * JWK set served over HTTP on a free port, with the keys the test decides
 * to publish. [fetches] counts the requests for it.
 */
class FakeGoogle : AutoCloseable {
    private val b64 = Base64.getUrlEncoder().withoutPadding()
    val keys = mutableMapOf<String, KeyPair>()
    @Volatile var published: Set<String> = emptySet()
    val fetches = AtomicInteger()

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/certs") { exchange ->
            fetches.incrementAndGet()
            val body = buildJsonObject {
                putJsonArray("keys") {
                    published.forEach { kid ->
                        val pub = keys.getValue(kid).public as RSAPublicKey
                        add(
                            buildJsonObject {
                                put("kty", "RSA")
                                put("alg", "RS256")
                                put("use", "sig")
                                put("kid", kid)
                                put("n", b64.encodeToString(unsigned(pub.modulus.toByteArray())))
                                put("e", b64.encodeToString(unsigned(pub.publicExponent.toByteArray())))
                            },
                        )
                    }
                }
            }.toString().toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.responseHeaders.add("Cache-Control", "public, max-age=3600, must-revalidate, no-transform")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        start()
    }

    val jwksUrl = "http://127.0.0.1:${server.address.port}/certs"

    fun key(kid: String): KeyPair = keys.getOrPut(kid) { KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair() }

    /** Publishes [kid] (making its key on first use). */
    fun publish(vararg kids: String) {
        kids.forEach(::key)
        published = published + kids
    }

    /** An ID token as Google would issue it; every claim can be overridden or removed (JsonNull). */
    fun token(
        sub: String = UUID.randomUUID().toString(),
        email: String? = uniqueEmail(),
        verified: Boolean = true,
        kid: String = "k1",
        signWith: String = kid,
        alg: String = "RS256",
        nowSeconds: Long = System.currentTimeMillis() / 1000,
        claim: String? = null,
        overrides: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap(),
    ): String {
        val header = buildJsonObject {
            put("alg", alg)
            put("kid", kid)
            put("typ", "JWT")
        }
        val base = buildJsonObject {
            put("iss", "https://accounts.google.com")
            put("aud", CLIENT_ID)
            put("azp", "android-client.apps.googleusercontent.com")
            put("sub", sub)
            if (email != null) put("email", email)
            put("email_verified", verified)
            put("name", "Test Person")
            put("iat", nowSeconds)
            put("exp", nowSeconds + 3600)
        }
        val claims = JsonObject((base + (if (claim != null) mapOf("nonce" to JsonPrimitive(claim)) else emptyMap()) + overrides).filterValues { it != JsonNull })
        val signingInput = b64.encodeToString(header.toString().toByteArray()) + "." + b64.encodeToString(claims.toString().toByteArray())
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(key(signWith).private)
            update(signingInput.toByteArray())
            sign()
        }
        return signingInput + "." + b64.encodeToString(signature)
    }

    override fun close() = server.stop(0)

    private fun unsigned(bytes: ByteArray) = if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
}

class GoogleSignInTest {

    private val google = FakeGoogle().apply { publish("k1") }

    @AfterTest
    fun stop() = google.close()

    private fun googleTest(clientIds: List<String> = listOf(CLIENT_ID, OTHER_CLIENT_ID), block: suspend ApplicationTestBuilder.() -> Unit) =
        testApplication {
            environment { config = MapApplicationConfig() }
            application { module(TestDatabase.config().copy(googleClientIds = clientIds, googleJwksUrl = google.jwksUrl, publicUrl = TEST_ORIGIN)) }
            block()
        }

    private suspend fun ApplicationTestBuilder.signIn(make: (claim: String) -> String): HttpResponse = client.googleSignIn(make = make)

    private suspend fun ApplicationTestBuilder.login(email: String, password: String): HttpResponse =
        client.post("/api/v1/auth/login") { jsonBody("""{"email": "$email", "password": "$password"}""") }

    private suspend fun ApplicationTestBuilder.me(token: String): JsonObject = client.get("/api/v1/me") { bearerAuth(token) }.json()

    @Test
    fun aNewGoogleUserIsCreatedWithoutAPasswordAndSignsInAgainAsTheSameUser() = googleTest {
        val email = uniqueEmail()
        val sub = UUID.randomUUID().toString()
        val first = signIn { google.token(sub = sub, email = "  ${email.uppercase()} ", claim = it) }
        assertEquals(HttpStatusCode.OK, first.status, first.bodyAsText())
        val body = first.json()
        val token = body["token"]!!.str
        assertTrue(token.startsWith("tung_"))
        val user = body["user"]!!.jsonObject
        assertEquals(email, user["email"]!!.str, "stored trimmed and lower-cased")
        assertFalse(user["has_password"]!!.jsonPrimitive.boolean)
        assertTrue(user["google_linked"]!!.jsonPrimitive.boolean)

        val me = me(token)
        assertEquals(user["id"]!!.str, me["id"]!!.str)
        assertFalse(me["has_password"]!!.jsonPrimitive.boolean)
        assertTrue(me["google_linked"]!!.jsonPrimitive.boolean)

        val again = signIn { google.token(sub = sub, email = email, claim = it) }
        assertEquals(HttpStatusCode.OK, again.status)
        assertEquals(user["id"]!!.str, again.json()["user"]!!.jsonObject["id"]!!.str)
        assertNotEquals(token, again.json()["token"]!!.str)
    }

    @Test
    fun aGoogleOnlyUserCannotLogInWithAPassword() = googleTest {
        val email = uniqueEmail()
        assertEquals(HttpStatusCode.OK, signIn { google.token(email = email, claim = it) }.status)
        // The dummy hash's own password, the one that would match if a null hash fell back to it.
        for (password in listOf("not a real password", "correct horse battery", "")) {
            val response = login(email, password)
            assertEquals(HttpStatusCode.Unauthorized, response.status, response.bodyAsText())
            assertEquals("invalid_credentials", response.errorCode())
        }
    }

    @Test
    fun linkingAPasswordAccountHandsItToTheGoogleOwnerAndShutsOutThePassword() = googleTest {
        // Someone registers an address they do not own, with a password of theirs...
        val email = uniqueEmail()
        val squatter = client.register(email, "the squatter's password")
        val userId = me(squatter)["id"]!!.str
        assertFalse(me(squatter)["google_linked"]!!.jsonPrimitive.boolean)
        val apiToken = client.post("/api/v1/tokens") {
            bearerAuth(squatter)
            jsonBody("""{"name": "kept for later", "scope": "read"}""")
        }.json()["token"]!!.str
        val linkCode = client.post("/api/v1/link/start") { bearerAuth(squatter) }.json()["code"]!!.str

        // ...and the address's owner signs in with Google, which verified it.
        val sub = UUID.randomUUID().toString()
        val linked = signIn { google.token(sub = sub, email = email.uppercase(), claim = it) }
        assertEquals(HttpStatusCode.OK, linked.status, linked.bodyAsText())
        val user = linked.json()["user"]!!.jsonObject
        assertEquals(userId, user["id"]!!.str, "the same account, so data made before the link is kept")
        assertFalse(user["has_password"]!!.jsonPrimitive.boolean)
        assertTrue(user["google_linked"]!!.jsonPrimitive.boolean)
        val owner = linked.json()["token"]!!.str
        assertEquals(userId, me(owner)["id"]!!.str)

        // Every way in that did not come from Google is closed.
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(squatter) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me") { bearerAuth(apiToken) }.status)
        val password = login(email, "the squatter's password")
        assertEquals(HttpStatusCode.Unauthorized, password.status)
        assertEquals("invalid_credentials", password.errorCode())
        val claim = client.post("/api/v1/link/claim") { jsonBody("""{"code": "$linkCode"}""") }
        assertEquals(HttpStatusCode.NotFound, claim.status)

        // Linked by sub from now on: even an unverified token with another email reaches the account.
        val bySub = signIn { google.token(sub = sub, email = uniqueEmail(), verified = false, claim = it) }
        assertEquals(HttpStatusCode.OK, bySub.status)
        assertEquals(userId, bySub.json()["user"]!!.jsonObject["id"]!!.str)
        // Signing in again does not end the sessions the owner already has.
        assertEquals(userId, me(owner)["id"]!!.str)

        // Another Google account with the same verified email is not linked over the first.
        val other = signIn { google.token(email = email, claim = it) }
        assertEquals(HttpStatusCode.Conflict, other.status)
        assertEquals("google_account_mismatch", other.errorCode())
    }

    @Test
    fun aCredentialCheckedBeforeTheHandOverIsWorthNothingAfterIt() = googleTest {
        // The squatter's login and token request have passed their checks (Argon2 and the bearer token run
        // outside any transaction) when the owner signs in with Google; then they try to issue.
        val email = uniqueEmail()
        val squatter = client.register(email, "the squatter's password")
        val db = Db.connect(TestDatabase.config())
        val accounts = Accounts(db)
        val proof = assertNotNull(accounts.verifyCredentials(Credentials(email, "the squatter's password")))
        val principal = assertNotNull(accounts.authenticate(squatter))

        assertEquals(HttpStatusCode.OK, signIn { google.token(email = email, claim = it) }.status)

        val session = assertFailsWith<ApiException> { db.tx { with(accounts) { requirePassword(proof) } } }
        assertEquals(HttpStatusCode.Unauthorized, session.status)
        val token = assertFailsWith<ApiException> { accounts.createToken(principal, NewToken("later", "read")) }
        assertEquals(HttpStatusCode.Unauthorized, token.status)
        db.close()
    }

    @Test
    fun anAdminAddressRegisteredWithAPasswordIsNoAdminUntilGoogleVerifiesIt() = testApplication {
        val admin = uniqueEmail()
        environment { config = MapApplicationConfig() }
        application {
            module(TestDatabase.config().copy(googleClientIds = listOf(CLIENT_ID), googleJwksUrl = google.jwksUrl, publicUrl = TEST_ORIGIN, adminEmails = setOf(admin)))
        }
        val squatter = client.register(admin, "the squatter's password")
        assertFalse(me(squatter)["is_admin"]!!.jsonPrimitive.boolean)
        val refused = client.get("/api/v1/admin/users") { bearerAuth(squatter) }
        assertEquals(HttpStatusCode.Forbidden, refused.status)
        assertEquals("not_admin", refused.errorCode())

        val owner = signIn { google.token(email = admin, claim = it) }.json()["token"]!!.str
        assertTrue(me(owner)["is_admin"]!!.jsonPrimitive.boolean)
        assertEquals(HttpStatusCode.OK, client.get("/api/v1/admin/users") { bearerAuth(owner) }.status)
    }

    @Test
    fun anUnverifiedEmailIsRefusedAndLinksNothing() = googleTest {
        val email = uniqueEmail()
        val passwordToken = client.register(email, "the right password")
        val sub = UUID.randomUUID().toString()

        val refused = signIn { google.token(sub = sub, email = email, verified = false, claim = it) }
        assertEquals(HttpStatusCode.Unauthorized, refused.status)
        assertEquals("email_not_verified", refused.errorCode())
        assertFalse(me(passwordToken)["google_linked"]!!.jsonPrimitive.boolean)

        val noEmail = signIn { google.token(email = null, claim = it) }
        assertEquals(HttpStatusCode.Unauthorized, noEmail.status)

        // Nothing was stored for that sub: a later verified sign-in links the password account, not a new one.
        val userId = me(passwordToken)["id"]!!.str
        val verified = signIn { google.token(sub = sub, email = email, claim = it) }
        assertEquals(userId, verified.json()["user"]!!.jsonObject["id"]!!.str)
    }

    @Test
    fun tokensThatAreNotGoogleTokensForUsAreRejected() = googleTest {
        val now = System.currentTimeMillis() / 1000
        val cases = mapOf<String, (String) -> String>(
            "wrong audience" to { c -> google.token(overrides = mapOf("aud" to JsonPrimitive("someone-else.apps.googleusercontent.com")), claim = c) },
            "expired" to { c -> google.token(nowSeconds = now - 3600 - 120, claim = c) },
            "wrong issuer" to { c -> google.token(overrides = mapOf("iss" to JsonPrimitive("https://evil.example")), claim = c) },
            "no iat" to { c -> google.token(overrides = mapOf("iat" to JsonNull), claim = c) },
            "bad signature" to { c -> google.token(kid = "k1", signWith = "attacker", claim = c) },
            "HS256" to { c -> google.token(alg = "HS256", claim = c) },
            "not a JWT" to { _ -> "not.a-jwt" },
        )
        for ((what, token) in cases) {
            val response = signIn(token)
            assertEquals(HttpStatusCode.Unauthorized, response.status, "$what: ${response.bodyAsText()}")
            assertEquals("invalid_google_token", response.errorCode(), what)
        }

        // Inside the 60 s leeway, and for the second configured client id: accepted.
        assertEquals(HttpStatusCode.OK, signIn { google.token(nowSeconds = now - 3600 + 30 - 60, claim = it) }.status)
        assertEquals(HttpStatusCode.OK, signIn { google.token(overrides = mapOf("aud" to JsonPrimitive(OTHER_CLIENT_ID)), claim = it) }.status)

        val malformed = client.post("/api/v1/auth/google") { jsonBody("""{"id_token": """) }
        assertEquals(HttpStatusCode.BadRequest, malformed.status)
        val missing = client.post("/api/v1/auth/google") { jsonBody("""{}""") }
        assertEquals(HttpStatusCode.BadRequest, missing.status)
    }

    @Test
    fun theKeySetIsCachedAndAnUnknownKidRefetchesItOnce() = googleTest {
        assertEquals(HttpStatusCode.OK, signIn { google.token(claim = it) }.status)
        assertEquals(HttpStatusCode.OK, signIn { google.token(claim = it) }.status)
        assertEquals(1, google.fetches.get(), "max-age=3600 keeps the set")

        // Google rotates: a token with a kid the cached set lacks fetches the set again and finds it.
        google.publish("k2")
        assertEquals(HttpStatusCode.OK, signIn { google.token(kid = "k2", claim = it) }.status)
        assertEquals(2, google.fetches.get())

        // A kid Google never published: one refetch, then 401; another right after does not refetch.
        google.key("k3")
        val unknown = signIn { google.token(kid = "k3", claim = it) }
        assertEquals(HttpStatusCode.Unauthorized, unknown.status)
        assertEquals("invalid_google_token", unknown.errorCode())
        assertEquals(2, google.fetches.get(), "the refetch for k2 was under a minute ago")
    }

    @Test
    fun anUnknownKidRefetchesOnceThenFails() = googleTest {
        google.key("k9")
        val unknown = signIn { google.token(kid = "k9", claim = it) }
        assertEquals(HttpStatusCode.Unauthorized, unknown.status)
        assertEquals("invalid_google_token", unknown.errorCode())
        assertEquals(2, google.fetches.get(), "the first fetch and exactly one refetch")
    }

    @Test
    fun withoutAClientIdGoogleIsAbsent() = tungTest {
        val response = client.post("/api/v1/auth/google") { jsonBody("""{"id_token": "${google.token()}"}""") }
        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals("not_configured", response.errorCode())

        val methods = client.get("/api/v1/auth/methods").json()
        assertTrue(methods["password"]!!.jsonPrimitive.boolean)
        assertEquals(JsonNull, methods["google"])

        val oauth = OAuthDriver(this)
        val page = oauth.http.get(oauth.authorizeUrl(oauth.registerClient(), Pkce())).bodyAsText()
        assertFalse("gsi/client" in page)
        assertFalse("g_id_onload" in page)
        assertEquals(HttpStatusCode.NotFound, oauth.http.post("/oauth/google").status)
    }

    @Test
    fun methodsNameTheFirstClientId() = googleTest {
        val methods = client.get("/api/v1/auth/methods").json()
        assertTrue(methods["password"]!!.jsonPrimitive.boolean)
        assertEquals(CLIENT_ID, methods["google"]!!.jsonObject["client_id"]!!.str)
    }

    @Test
    fun theConsentPageOffersGoogleAndItLeadsToTheSameCodeAsAPassword() = googleTest {
        val oauth = OAuthDriver(this)
        val clientId = oauth.registerClient()
        val pkce = Pkce()

        val page = oauth.http.get(oauth.authorizeUrl(clientId, pkce))
        assertEquals(HttpStatusCode.OK, page.status)
        val html = page.bodyAsText()
        assertTrue("""<script src="https://accounts.google.com/gsi/client" async></script>""" in html, html)
        assertTrue("""id="g_id_onload" data-client_id="$CLIENT_ID"""" in html)
        assertTrue("""data-login_uri="http://localhost/oauth/google"""" in html)
        assertTrue("""data-ux_mode="redirect"""" in html)
        assertTrue("""data-text="continue_with"""" in html)
        val csp = page.headers["Content-Security-Policy"]!!
        assertTrue("script-src https://accounts.google.com/gsi/client" in csp, csp)
        assertTrue("frame-src https://accounts.google.com/gsi/" in csp, csp)
        // The page's button carries a nonce claim for Google and the signed state carries the nonce (issue #155).
        fun attr(page: String, name: String) = Regex("""data-$name="([^"]+)"""").find(page)!!.groupValues[1].replace("&amp;", "&")
        var state = attr(html, "state")
        var claim = attr(html, "nonce")

        val email = uniqueEmail()
        val passwordUser = oauth.http.register(email, "the right password")
        val passwordUserId = me(passwordUser)["id"]!!.str

        suspend fun postGoogle(credential: String, csrfCookie: String = "gcsrf-1", csrfField: String = "gcsrf-1", state: String = "x") =
            oauth.http.post("/oauth/google") {
                header(HttpHeaders.Cookie, "g_csrf_token=$csrfCookie")
                setBody(
                    FormDataContent(
                        Parameters.build {
                            append("credential", credential)
                            append("g_csrf_token", csrfField)
                            append("select_by", "btn")
                            append("state", state)
                        },
                    ),
                )
            }

        // Google's double-submit cookie must match, and the state must be ours.
        assertEquals(HttpStatusCode.BadRequest, postGoogle(google.token(email = email, claim = claim), csrfField = "other", state = state).status)
        assertEquals(HttpStatusCode.BadRequest, postGoogle(google.token(email = email, claim = claim), state = state.dropLast(2) + "xx").status)
        // A token without the page's nonce claim, or with another one, is refused and the page shows again.
        for (bad in listOf(google.token(email = email), google.token(email = email, claim = googleNonceClaim(TEST_ORIGIN, "other")))) {
            val noNonce = postGoogle(bad, state = state)
            assertEquals(HttpStatusCode.OK, noNonce.status)
            assertTrue("g_id_onload" in noNonce.bodyAsText())
            assertFalse("Signed in with Google" in noNonce.bodyAsText())
        }
        // A rejected token shows the login page again with the reason, and a new button.
        val refused = postGoogle(google.token(email = email, verified = false, claim = claim), state = state)
        assertEquals(HttpStatusCode.OK, refused.status)
        val refusedPage = refused.bodyAsText()
        assertTrue("g_id_onload" in refusedPage, refusedPage)
        assertTrue("has not verified" in refusedPage, refusedPage)
        // That attempt used the nonce up: the same page cannot sign in again, the new one can.
        assertEquals(false, "Signed in with Google" in postGoogle(google.token(email = email, claim = claim), state = state).bodyAsText())
        state = attr(refusedPage, "state")
        claim = attr(refusedPage, "nonce")

        val signedIn = postGoogle(google.token(email = email, claim = claim), state = state)
        assertEquals(HttpStatusCode.OK, signedIn.status, signedIn.bodyAsText())
        val consent = signedIn.bodyAsText()
        assertTrue("Signed in with Google as <strong>$email</strong>" in consent, consent)
        assertFalse("name=\"password\"" in consent)
        val cookie = signedIn.headers.getAll(HttpHeaders.SetCookie).orEmpty().single { it.startsWith("tung_oauth_csrf=") }.substringBefore(';')
        fun hidden(name: String) = Regex("""name="$name" value="([^"]*)"""").find(consent)?.groupValues?.get(1)?.replace("&amp;", "&")
        suspend fun allow(ticket: String?) = oauth.http.post("/oauth/authorize") {
            header(HttpHeaders.Cookie, cookie)
            setBody(
                FormDataContent(
                    Parameters.build {
                        listOf("response_type", "client_id", "redirect_uri", "state", "scope", "code_challenge", "code_challenge_method", "resource", "csrf")
                            .forEach { key -> hidden(key)?.let { append(key, it) } }
                        if (ticket != null) append("google_ticket", ticket)
                        append("action", "allow")
                    },
                ),
            )
        }
        // A forged ticket does not stand in for the password.
        assertEquals(HttpStatusCode.BadRequest, allow(hidden("google_ticket")!!.dropLast(2) + "xx").status)

        val allowed = allow(hidden("google_ticket"))
        assertEquals(HttpStatusCode.Found, allowed.status, allowed.bodyAsText())
        val location = Url(allowed.headers[HttpHeaders.Location]!!)
        assertEquals(REDIRECT, location.toString().substringBefore('?'))
        assertEquals("st-123", location.parameters["state"])
        val code = assertNotNull(location.parameters["code"])

        val exchanged = oauth.exchange(clientId, code, pkce.verifier)
        assertEquals(HttpStatusCode.OK, exchanged.status, exchanged.bodyAsText())
        val access = exchanged.json()["access_token"]!!.str
        // The grant is the password user's account, now linked, and the password's session is over.
        val granted = oauth.http.get("/api/v1/me") { bearerAuth(access) }.json()
        assertEquals(passwordUserId, granted["id"]!!.str)
        assertTrue(granted["google_linked"]!!.jsonPrimitive.boolean)
        assertEquals(HttpStatusCode.Unauthorized, oauth.http.get("/api/v1/me") { bearerAuth(passwordUser) }.status)
    }

    @Test
    fun aTokenMustCarryTheClaimOfAFreshUnusedNonceForThisServer() = googleTest {
        val nonce = client.post("/api/v1/auth/google/nonce").json()
        assertTrue(nonce["expires_at"]!!.jsonPrimitive.long > System.currentTimeMillis())
        suspend fun post(idToken: String, nonce: String?) = client.post("/api/v1/auth/google") {
            jsonBody(buildJsonObject { put("id_token", idToken); if (nonce != null) put("nonce", nonce) }.toString())
        }
        val n = nonce["nonce"]!!.str

        // Missing: no nonce in the body, or none in the token.
        assertEquals("invalid_google_nonce", post(google.token(claim = googleNonceClaim(TEST_ORIGIN, n)), null).errorCode())
        assertEquals("invalid_google_token", post(google.token(), n).errorCode())
        // Wrong: a token made for another server's address (the replay of issue #155), another nonce, a nonce this server never issued.
        assertEquals("invalid_google_token", post(google.token(claim = googleNonceClaim("https://evil.example", n)), n).errorCode())
        val other = client.post("/api/v1/auth/google/nonce").json()["nonce"]!!.str
        assertEquals("invalid_google_token", post(google.token(claim = googleNonceClaim(TEST_ORIGIN, other)), n).errorCode())
        assertEquals("invalid_google_nonce", post(google.token(claim = googleNonceClaim(TEST_ORIGIN, "forged")), "forged").errorCode())
        val tampered = n.dropLast(2) + "xx"
        assertEquals("invalid_google_nonce", post(google.token(claim = googleNonceClaim(TEST_ORIGIN, tampered)), tampered).errorCode())
        // Right, once; then reused.
        val good = google.token(claim = googleNonceClaim(TEST_ORIGIN, n))
        assertEquals(HttpStatusCode.OK, post(good, n).status)
        val reused = post(good, n)
        assertEquals(HttpStatusCode.Unauthorized, reused.status)
        assertEquals("invalid_google_nonce", reused.errorCode())
    }

    @Test
    fun aNonceExpires() {
        var now = 1_000_000L
        val nonces = GoogleNonces { now }
        val (nonce, expires) = nonces.issue()
        assertEquals(now + GoogleNonces.TTL_MS, expires)
        assertTrue(nonces.valid(nonce))
        now = expires - 1
        assertTrue(nonces.valid(nonce))
        now = expires
        assertFalse(nonces.valid(nonce))
        assertFalse(nonces.consume(nonce))
        assertFalse(nonces.valid(null))
        assertFalse(nonces.valid("a.b.c"))
        assertFalse(GoogleNonces { now }.valid(nonce), "another process's key does not know it")
    }

    @Test
    fun withoutAClientIdThereIsNoNonce() = tungTest {
        assertEquals("not_configured", client.post("/api/v1/auth/google/nonce").errorCode())
    }

    @Test
    fun withAPublicUrlTheTokenMustBeBoundToThatAddressWhateverHostTheRequestNames() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(TestDatabase.config().copy(googleClientIds = listOf(CLIENT_ID), googleJwksUrl = google.jwksUrl, publicUrl = "https://tung.example.org"))
        }
        // The address the client typed is the public one: signs in. The request's own host (localhost) does not count.
        assertEquals(HttpStatusCode.OK, client.googleSignIn(origin = "https://tung.example.org") { google.token(claim = it) }.status)
        assertEquals("invalid_google_token", client.googleSignIn { google.token(claim = it) }.errorCode())
    }

    @Test
    fun aForgedHostOrForwardedHostCannotChooseTheAddressTheTokenIsBoundTo() = testApplication {
        environment { config = MapApplicationConfig() }
        application {
            module(TestDatabase.config().copy(googleClientIds = listOf(CLIENT_ID), googleJwksUrl = google.jwksUrl, publicUrl = "https://tung.example.org", trustProxy = true))
        }
        // The relay of issue #155: a nonce fetched from this server, a token made for the relay's own address.
        for (forged in listOf(HttpHeaders.Host, "X-Forwarded-Host")) {
            val nonce = client.post("/api/v1/auth/google/nonce").json()["nonce"]!!.str
            val token = google.token(claim = googleNonceClaim("https://evil.example", nonce))
            val replay = client.post("/api/v1/auth/google") {
                header(forged, "evil.example")
                jsonBody(buildJsonObject { put("id_token", token); put("nonce", nonce) }.toString())
            }
            assertEquals(HttpStatusCode.Unauthorized, replay.status, forged)
            assertEquals("invalid_google_token", replay.errorCode(), forged)
        }
    }

    @Test
    fun withoutAPublicUrlGoogleIsOffBecauseTheAddressWouldComeFromTheRequest() = testApplication {
        environment { config = MapApplicationConfig() }
        application { module(TestDatabase.config().copy(googleClientIds = listOf(CLIENT_ID), googleJwksUrl = google.jwksUrl)) }
        assertEquals(JsonNull, client.get("/api/v1/auth/methods").json()["google"])
        assertEquals("not_configured", client.post("/api/v1/auth/google/nonce").errorCode())
        val oauth = OAuthDriver(this)
        assertFalse("g_id_onload" in oauth.http.get(oauth.authorizeUrl(oauth.registerClient(), Pkce())).bodyAsText())
    }
}
