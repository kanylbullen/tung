package io.github.kanylbullen.tung.server

import io.github.kanylbullen.tung.server.auth.APPLE_JWKS_URL
import io.github.kanylbullen.tung.server.auth.GOOGLE_JWKS_URL
import io.github.kanylbullen.tung.server.push.ApnsConfig
import io.github.kanylbullen.tung.server.push.DEFAULT_APNS_TOPIC
import io.github.kanylbullen.tung.server.push.FCM_BASE_URL
import io.github.kanylbullen.tung.server.push.FcmServiceAccount
import io.github.kanylbullen.tung.server.push.HostResolver
import java.io.File

/** A configuration problem the operator has to fix; main prints the message and exits. */
class ConfigException(message: String) : RuntimeException(message)

/**
 * Everything the server reads from its environment. See server/README.md for
 * the variables.
 */
data class ServerConfig(
    /** JDBC URL, `jdbc:postgresql://host:5432/db`. */
    val databaseUrl: String,
    val databaseUser: String? = null,
    val databasePassword: String? = null,
    val port: Int = DEFAULT_PORT,
    /** The public base URL (`https://tung.example.org`); the served OpenAPI spec names it as its server. */
    val publicUrl: String? = null,
    /**
     * The web app's built site (`web/`'s `jsBrowserDistribution`), served at
     * `/app/`; null serves no app (`/app` is then a 404, as in the tests).
     * The Docker image sets `TUNG_WEB_DIR=/app/web`.
     */
    val webDir: File? = null,
    /** Accounts (by email, lower case) that are the server's admins (`TUNG_ADMIN_EMAILS`): they see every account, and the test sign-ups when those are on. */
    val adminEmails: Set<String> = emptySet(),
    /**
     * `TUNG_TESTER_SIGNUPS`: `/api/v1/testers` takes addresses to invite to
     * the Android app's test on Google Play, and the admins list them. Only
     * the instance that runs a Play test wants it; off, `/api/v1/testers` is
     * 404 `not_configured`. The landing page has no form since the app is
     * public on Google Play.
     */
    val testerSignups: Boolean = false,
    /**
     * `TUNG_TESTER_GROUP_URL`: the Google group whose members are the Play
     * test's testers. With [testerSignups] the sign-up email points there
     * and to Play's opt-in page, so a tester gets in at
     * once instead of waiting to be added by hand. https only.
     */
    val testerGroupUrl: String? = null,
    /** Behind a reverse proxy: take the client address from the last X-Forwarded-For entry, for the rate limit and the log. The RFC 7239 `Forwarded` header is ignored: proxies pass a client's copy through. */
    val trustProxy: Boolean = false,
    /**
     * `TUNG_CLIENT_IP_HEADER`, only with [trustProxy]: take the client
     * address from this one single-valued header (`CF-Connecting-IP` behind
     * Cloudflare) instead of X-Forwarded-For. A request without it counts
     * under the connection's own address, never under X-Forwarded-For. Set it
     * only when the origin is reachable through that proxy alone: a client
     * that reaches the next proxy directly can write the header itself.
     */
    val clientIpHeader: String? = null,
    /** Requests per minute and client address to register and login. */
    val authRequestsPerMinute: Int = DEFAULT_AUTH_REQUESTS_PER_MINUTE,
    /** Requests per minute and client address to `POST /oauth/token` (code exchanges and refreshes). */
    val tokenRequestsPerMinute: Int = DEFAULT_TOKEN_REQUESTS_PER_MINUTE,
    /** The Firebase service account for FCM push (`TUNG_FCM_SERVICE_ACCOUNT_JSON`); null turns FCM off. */
    val fcmServiceAccount: FcmServiceAccount? = null,
    /** FCM's API base. Not an environment variable: only tests point it elsewhere. */
    val fcmBaseUrl: String = FCM_BASE_URL,
    /**
     * APNs push to iPhones (`TUNG_APNS_KEY`, `TUNG_APNS_KEY_ID`,
     * `TUNG_APNS_TEAM_ID`, `TUNG_APNS_TOPIC`, `TUNG_APNS_SANDBOX`); null
     * turns APNs off.
     */
    val apns: ApnsConfig? = null,
    /** APNs' base URL instead of the one [apns] names. Not an environment variable: only tests point it elsewhere. */
    val apnsBaseUrl: String? = null,
    /** How long changes are collected before one push goes out per user. Not an environment variable: tests shorten it. */
    val pushDebounceMillis: Long = DEFAULT_PUSH_DEBOUNCE_MILLIS,
    /**
     * `TUNG_PUSH_ALLOW_PRIVATE`: UnifiedPush endpoints may be plain http and
     * private, loopback or link-local addresses (a distributor on the LAN of a
     * self-hosted instance). Off by default: the server never calls inward.
     */
    val pushAllowPrivate: Boolean = false,
    /** How endpoint host names are resolved for that check. Not an environment variable: tests hand in a table. */
    val pushResolver: HostResolver = HostResolver.SYSTEM,
    /**
     * `TUNG_GOOGLE_CLIENT_ID`: the OAuth client ids whose Google ID tokens
     * sign users in (comma-separated; the first is the one `/auth/methods`
     * hands to clients). Empty turns Sign in with Google off.
     */
    val googleClientIds: List<String> = emptyList(),
    /** Google's JWK set. Not an environment variable: only tests point it elsewhere. */
    val googleJwksUrl: String = GOOGLE_JWKS_URL,
    /**
     * `TUNG_APPLE_CLIENT_ID`: the client ids whose Apple ID tokens sign users
     * in (comma-separated): the web's Services ID first, the one
     * `/auth/methods` hands out, then the iPhone app's bundle id. Empty turns
     * Sign in with Apple off.
     */
    val appleClientIds: List<String> = emptyList(),
    /** Apple's JWK set. Not an environment variable: only tests point it elsewhere. */
    val appleJwksUrl: String = APPLE_JWKS_URL,
    /** The time for Google token expiry. Not an environment variable: tests set it. */
    val clock: () -> Long = System::currentTimeMillis,
    /**
     * Sends the welcome emails (`TUNG_RESEND_API_KEY` with `TUNG_MAIL_FROM`,
     * through Resend); null sends none. Tests hand in their own.
     */
    val mailer: Mailer? = null,
    /**
     * `TUNG_ANALYTICS_SCRIPT_URL` with `TUNG_ANALYTICS_WEBSITE_ID`: visit
     * counting on the site's plain pages with the operator's own tracker
     * (Tianji or a compatible one). Null, the default, loads nothing.
     */
    val analytics: AnalyticsConfig? = null,
) {
    init {
        if (clientIpHeader != null) {
            if (clientIpHeader.isEmpty() || !clientIpHeader.all { it in HEADER_TOKEN_CHARS }) {
                throw ConfigException("TUNG_CLIENT_IP_HEADER must be a header name such as CF-Connecting-IP, got '$clientIpHeader'.")
            }
            if (!trustProxy) {
                throw ConfigException(
                    "TUNG_CLIENT_IP_HEADER needs TUNG_TRUST_PROXY=true: the header is only believed from a proxy in front.",
                )
            }
        }
    }

    companion object {
        /** RFC 9110's token characters, the ones a header name may have. */
        private val HEADER_TOKEN_CHARS = ('a'..'z').toSet() + ('A'..'Z') + ('0'..'9') + "!#$%&'*+-.^_`|~".toSet()

        const val DEFAULT_PORT = 8080
        const val DEFAULT_AUTH_REQUESTS_PER_MINUTE = 10
        const val DEFAULT_TOKEN_REQUESTS_PER_MINUTE = 60
        const val DEFAULT_PUSH_DEBOUNCE_MILLIS = 2_000L

        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig {
            fun value(name: String): String? = env[name]?.trim()?.takeIf { it.isNotEmpty() }

            val url = value("DATABASE_URL") ?: throw ConfigException(
                "DATABASE_URL is not set. tung-server needs Postgres: set DATABASE_URL to a JDBC URL such as " +
                    "jdbc:postgresql://localhost:5432/tung, plus DATABASE_USER and DATABASE_PASSWORD.",
            )
            if (!url.startsWith("jdbc:postgresql:")) {
                throw ConfigException("DATABASE_URL must be a Postgres JDBC URL starting with jdbc:postgresql:, got '$url'.")
            }
            val port = value("PORT")?.let {
                it.toIntOrNull()?.takeIf { p -> p in 1..65535 } ?: throw ConfigException("PORT must be a port number, got '$it'.")
            } ?: DEFAULT_PORT
            val publicUrl = value("TUNG_PUBLIC_URL")?.trimEnd('/')
            val trustProxy = when (val raw = value("TUNG_TRUST_PROXY")?.lowercase()) {
                null, "false", "0", "no" -> false
                "true", "1", "yes" -> true
                else -> throw ConfigException("TUNG_TRUST_PROXY must be true or false, got '$raw'.")
            }
            val pushAllowPrivate = when (val raw = value("TUNG_PUSH_ALLOW_PRIVATE")?.lowercase()) {
                null, "false", "0", "no" -> false
                "true", "1", "yes" -> true
                else -> throw ConfigException("TUNG_PUSH_ALLOW_PRIVATE must be true or false, got '$raw'.")
            }
            val testerSignups = when (val raw = value("TUNG_TESTER_SIGNUPS")?.lowercase()) {
                null, "false", "0", "no" -> false
                "true", "1", "yes" -> true
                else -> throw ConfigException("TUNG_TESTER_SIGNUPS must be true or false, got '$raw'.")
            }
            val apnsSandbox = when (val raw = value("TUNG_APNS_SANDBOX")?.lowercase()) {
                null, "false", "0", "no" -> false
                "true", "1", "yes" -> true
                else -> throw ConfigException("TUNG_APNS_SANDBOX must be true or false, got '$raw'.")
            }
            val apns = apnsConfig(value(APNS_KEY_ENV), value("TUNG_APNS_KEY_ID"), value("TUNG_APNS_TEAM_ID"), value("TUNG_APNS_TOPIC"), apnsSandbox)
            val resendKey = value("TUNG_RESEND_API_KEY")
            val mailFrom = value("TUNG_MAIL_FROM")
            if (resendKey != null && (mailFrom == null || publicUrl == null)) {
                throw ConfigException(
                    "TUNG_RESEND_API_KEY needs TUNG_MAIL_FROM (a sender on a domain verified in Resend, such as " +
                        "'Tung <tung@example.org>') and TUNG_PUBLIC_URL (for the links in the email).",
                )
            }
            return ServerConfig(
                databaseUrl = url,
                analytics = AnalyticsConfig.of(value("TUNG_ANALYTICS_SCRIPT_URL"), value("TUNG_ANALYTICS_WEBSITE_ID")),
                mailer = resendKey?.let { ResendMailer(it, checkNotNull(mailFrom)) },
                databaseUser = value("DATABASE_USER"),
                databasePassword = env["DATABASE_PASSWORD"],
                port = port,
                publicUrl = publicUrl,
                trustProxy = trustProxy,
                clientIpHeader = value("TUNG_CLIENT_IP_HEADER"),
                fcmServiceAccount = value(FCM_ENV)?.let(::fcmServiceAccount),
                apns = apns,
                pushAllowPrivate = pushAllowPrivate,
                webDir = value("TUNG_WEB_DIR")?.let(::File)?.also {
                    if (!it.resolve("index.html").isFile) throw ConfigException("TUNG_WEB_DIR has no index.html: ${it.path}")
                },
                adminEmails = value("TUNG_ADMIN_EMAILS")
                    ?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.toSet().orEmpty(),
                testerSignups = testerSignups,
                testerGroupUrl = value("TUNG_TESTER_GROUP_URL")?.trim()?.takeIf { it.isNotEmpty() }?.also { url ->
                    if (!url.startsWith("https://") || url.any { it.isWhitespace() || it in "\"'<>" }) {
                        throw ConfigException("TUNG_TESTER_GROUP_URL must be an https URL, got '$url'.")
                    }
                },
                googleClientIds = value("TUNG_GOOGLE_CLIENT_ID")
                    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
                appleClientIds = value("TUNG_APPLE_CLIENT_ID")
                    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
            )
        }

        private const val FCM_ENV = "TUNG_FCM_SERVICE_ACCOUNT_JSON"
        private const val APNS_KEY_ENV = "TUNG_APNS_KEY"

        /**
         * APNs is on with the key, its id and the team id; none of them is
         * off, and some but not all is a mistake the operator hears about.
         * The key is the `.p8`'s contents when it holds a PEM, else a path to
         * the file.
         */
        private fun apnsConfig(key: String?, keyId: String?, teamId: String?, topic: String?, sandbox: Boolean): ApnsConfig? {
            if (key == null && keyId == null && teamId == null) return null
            if (key == null || keyId == null || teamId == null) {
                val missing = listOfNotNull(
                    APNS_KEY_ENV.takeIf { key == null },
                    "TUNG_APNS_KEY_ID".takeIf { keyId == null },
                    "TUNG_APNS_TEAM_ID".takeIf { teamId == null },
                )
                throw ConfigException("APNs needs TUNG_APNS_KEY, TUNG_APNS_KEY_ID and TUNG_APNS_TEAM_ID together; ${missing.joinToString()} is not set.")
            }
            val pem = if (key.contains("-----BEGIN")) {
                key
            } else {
                try {
                    File(key).readText()
                } catch (e: Exception) {
                    throw ConfigException(
                        "$APNS_KEY_ENV is '$key', which cannot be read (${e.javaClass.simpleName}). " +
                            "Set it to the path of the APNs auth key (.p8) inside the container, or to its contents.",
                    )
                }
            }
            val source = if (pem === key) APNS_KEY_ENV else "$APNS_KEY_ENV ($key)"
            return ApnsConfig(keyId, teamId, ApnsConfig.parseKey(pem, source), topic ?: DEFAULT_APNS_TOPIC, sandbox)
        }

        /** [raw] is the JSON itself when it starts with `{`, else a path to the file. */
        private fun fcmServiceAccount(raw: String): FcmServiceAccount {
            if (raw.startsWith("{")) return FcmServiceAccount.parse(raw, FCM_ENV)
            val file = File(raw)
            val text = try {
                file.readText()
            } catch (e: Exception) {
                throw ConfigException(
                    "$FCM_ENV is '$raw', which cannot be read (${e.javaClass.simpleName}). " +
                        "Set it to the path of the Firebase service-account JSON inside the container, or to the JSON itself.",
                )
            }
            return FcmServiceAccount.parse(text, "$FCM_ENV ($raw)")
        }
    }
}
