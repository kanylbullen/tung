package io.github.kanylbullen.tung.sync

import io.github.kanylbullen.tung.core.sync.DEVICE_HEADER
import io.github.kanylbullen.tung.core.sync.PUSH_ENDPOINTS_PATH
import io.github.kanylbullen.tung.core.sync.PushEndpoint
import io.github.kanylbullen.tung.core.sync.PushEndpointRequest
import io.github.kanylbullen.tung.core.sync.SYNC_PATH
import io.github.kanylbullen.tung.core.sync.SyncFailure
import io.github.kanylbullen.tung.core.sync.SyncLoop
import io.github.kanylbullen.tung.core.sync.SyncReply
import io.github.kanylbullen.tung.core.sync.SyncResponse
import io.github.kanylbullen.tung.core.sync.SyncResult
import io.github.kanylbullen.tung.core.sync.SyncSession
import io.github.kanylbullen.tung.core.sync.SyncTransport
import io.github.kanylbullen.tung.data.ioDispatcher
import io.github.kanylbullen.tung.data.systemMillis
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The JSON of the wire: full rows (nulls and defaults written), unknown keys from a newer server ignored. */
val SyncJson = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
}

/**
 * The app's HTTP client for tung-server: the platform's engine (OkHttp on
 * Android, NSURLSession on iOS), kotlinx JSON ([SyncJson]), statuses handled
 * by the caller; 15 s to connect, 60 s of silence, 120 s for a request.
 */
expect fun syncHttpClient(): HttpClient

sealed interface AuthResult {
    /** [googleLinked], [appleLinked]: the account has a Google account or an Apple ID linked (the server's `user.google_linked`, `user.apple_linked`). */
    data class Success(
        val token: String,
        val email: String,
        val googleLinked: Boolean = false,
        val appleLinked: Boolean = false,
        /** The server's id of the user, which decides whose data is on the device (issue #152); null from a server that leaves it out. */
        val userId: String? = null,
        /** The account has a password (the server's `user.has_password`), so "Change password" is offered. */
        val hasPassword: Boolean = true,
    ) : AuthResult
    data class Failed(val failure: AuthFailure, val status: Int? = null) : AuthResult
}

/**
 * `GET /api/v1/auth/methods`: password sign-in, Google's with the client id
 * to ask Google for, and Apple's with the web's Services ID; each null when
 * the server does not offer it. An app asks Apple with its own bundle id,
 * so for it [appleClientId] only says that Apple is offered.
 */
data class AuthMethods(val password: Boolean, val googleClientId: String?, val appleClientId: String? = null)

sealed interface AuthMethodsResult {
    data class Success(val methods: AuthMethods) : AuthMethodsResult
    data class Failed(val failure: AuthFailure) : AuthMethodsResult
}

/** `POST /api/v1/auth/google/nonce`: the single-use [nonce] a Google sign-in is bound to (issue #155). */
sealed interface GoogleNonceResult {
    data class Success(val nonce: String) : GoogleNonceResult
    data class Failed(val failure: AuthFailure) : GoogleNonceResult
}

/** What "Forgot password?" gave. [NOT_OFFERED]: the server sends no email (404), or predates the route. */
enum class ForgotOutcome { SENT, NOT_OFFERED, RATE_LIMITED, INVALID_EMAIL, NETWORK, FAILED }

/** What asking for a new confirmation link gave. */
enum class ResendOutcome { SENT, RATE_LIMITED, NETWORK, FAILED }

/** `GET /api/v1/me`: the signed-in account as the server has it. */
data class AccountInfo(val email: String, val hasPassword: Boolean, val googleLinked: Boolean, val appleLinked: Boolean = false, val userId: String? = null)

enum class AuthFailure {
    /** 401 on login. */
    INVALID_CREDENTIALS,

    /** 409 on register. */
    ACCOUNT_EXISTS,

    /** 400 `weak_password`: under 8 characters. */
    WEAK_PASSWORD,

    /** Another 400, most likely the email. */
    INVALID_REQUEST,

    /** 429. */
    RATE_LIMITED,

    /** 404 or 405: something answers, but not tung-server's API. */
    NOT_A_SERVER,

    /** 401 `invalid_google_token` on Google sign-in: the server did not accept Google's token. */
    GOOGLE_REJECTED,

    /** 401 `email_not_verified`: Google has not verified the account's email, and no account is linked to it. */
    GOOGLE_EMAIL_UNVERIFIED,

    /** 409 `google_account_mismatch`: the email's account is linked to another Google account. */
    GOOGLE_ACCOUNT_MISMATCH,

    /** 404 `not_configured`: this server does not offer Google sign-in. */
    GOOGLE_NOT_OFFERED,

    /** 401 `invalid_apple_token`: the server did not accept Apple's token (or not for this app's bundle id). */
    APPLE_REJECTED,

    /** 401 `email_not_verified` from `/auth/apple`: Apple gave no address Tung can use. */
    APPLE_EMAIL_UNVERIFIED,

    /** 409 `apple_account_mismatch`: the email's account is linked to another Apple ID. */
    APPLE_ACCOUNT_MISMATCH,

    /** 404 `not_configured` from `/auth/apple`: this server does not offer Sign in with Apple. */
    APPLE_NOT_OFFERED,

    /** No connection, refused, timed out. */
    NETWORK,

    /** 5xx, or an answer that is not what the API returns. */
    SERVER,
}

/** What `POST /api/v1/link/start` gave: a six-digit [code] to show, valid until [expiresAt] (epoch millis). */
data class LinkCode(val code: String, val expiresAt: Long)

/** What `POST /api/v1/link/claim` gave: a token for [email]'s account, or why not. */
sealed interface LinkClaimResult {
    data class Success(val token: String, val email: String, val userId: String? = null) : LinkClaimResult
    data class Failed(val failure: LinkFailure) : LinkClaimResult
}

sealed interface LinkStartResult {
    data class Success(val code: LinkCode) : LinkStartResult
    data class Failed(val failure: LinkFailure) : LinkStartResult
}

enum class LinkFailure {
    /** 404 `invalid_code` on claim: unknown, expired or already used. */
    INVALID_CODE,

    /** No server or token on this device, so it cannot ask for a code. */
    NOT_SIGNED_IN,

    /** 401 on start: the token is no longer valid. */
    SIGNED_OUT,

    /** 429. */
    RATE_LIMITED,

    /** Another 404 or a 405: not tung-server, or one from before link codes. */
    NOT_A_SERVER,

    /** No connection, refused, timed out. */
    NETWORK,

    /** 5xx, another 4xx, or an answer that is not what the API returns. */
    SERVER,

    /**
     * The code was for another account than the one whose data is on this
     * device, and some of it was never synced (issue #152): the watch does
     * not ask, so it refuses rather than wipe it. The new token is revoked.
     */
    UNSYNCED_OTHER_ACCOUNT,
}

/** What sending feedback gave ([SyncClient.sendFeedback]). */
enum class FeedbackOutcome {
    SENT,

    /** No server or token on this device: feedback goes with an account. */
    NOT_SIGNED_IN,

    /** 401: the token is no longer valid. */
    SIGNED_OUT,

    /** 413: a screenshot, or all of them, too large. */
    TOO_LARGE,

    /** 429: the account's feedback for today is used up. */
    TOO_MANY_TODAY,

    /** 404 or 405: a server from before feedback. */
    NOT_A_SERVER,

    /** No connection, refused, timed out. */
    NETWORK,

    /** 5xx, another 4xx, or an answer that is not what the API returns. */
    SERVER,
}

/** What "Sign out other devices" gave ([SyncClient.signOutOthers]). */
sealed interface SignOutOthersOutcome {
    /** Every other token of the account was revoked; [revoked] of them. */
    data class Done(val revoked: Int) : SignOutOthersOutcome

    /** No server or token on this device. */
    data object NotSignedIn : SignOutOthersOutcome

    /** 401: the token is no longer valid. */
    data object SignedOut : SignOutOthersOutcome

    /** 404 or 405: a server from before the route. */
    data object NotAServer : SignOutOthersOutcome

    /** 429. */
    data object RateLimited : SignOutOthersOutcome

    /** No connection, refused, timed out. */
    data object Network : SignOutOthersOutcome

    /** 5xx, 403 `session_required`, another 4xx, or an answer that is not what the API returns. */
    data object Server : SignOutOthersOutcome
}

/** What changing the password gave ([SyncClient.changePassword]). */
enum class ChangePasswordOutcome {
    /** Changed; every other device was signed out, this one stays. */
    CHANGED,

    /** No server or token on this device. */
    NOT_SIGNED_IN,

    /** 403 `wrong_password`: the current password is not the account's. Not a sign-out. */
    WRONG_PASSWORD,

    /** 400 `weak_password`: the new one is not [MIN_PASSWORD_LENGTH] to [MAX_PASSWORD_LENGTH] characters. */
    WEAK_PASSWORD,

    /** 409 `no_password`: the account signs in only with Google or Apple. */
    NO_PASSWORD,

    /** 401: the token is no longer valid. */
    SIGNED_OUT,

    /** 429. */
    RATE_LIMITED,

    /** 404 or 405: a server from before the route. */
    NOT_A_SERVER,

    /** No connection, refused, timed out. */
    NETWORK,

    /** 5xx, another 4xx, or an answer that is not what the API returns. */
    SERVER,
}

/** The server's bounds for a password (`weak_password` outside them). */
const val MIN_PASSWORD_LENGTH = 8
const val MAX_PASSWORD_LENGTH = 1024

/** What deleting the account on the server gave ([SyncClient.deleteAccount]). */
enum class DeleteAccountOutcome {
    DELETED,

    /** No server or token on this device. */
    NOT_SIGNED_IN,

    /** 400 `email_mismatch`: the typed email is not the account's. */
    EMAIL_MISMATCH,

    /** 403 `session_required`: this device's token is not a sign-in session. */
    NOT_ALLOWED,

    /** 401: the token is no longer valid. */
    SIGNED_OUT,

    /** 404 or 405: a server from before account deletion. */
    NOT_A_SERVER,

    /** No connection, refused, timed out. */
    NETWORK,

    /** 5xx, another 4xx, or an answer that is not what the API returns. */
    SERVER,
}

/**
 * Talks to tung-server: sign in and out (`/api/v1/auth/…`) and [syncOnce]
 * (`POST /api/v1/sync`, the protocol in `core/sync/SyncProtocol.kt`). Every
 * call runs on [ioDispatcher]; one sync runs at a time.
 *
 * @param retryDelaysMillis the waits between attempts of one sync request
 *   that failed with a 5xx or an I/O error; a 4xx is never retried.
 * @param onSignedOut called after a 401 has cleared the token.
 * @param onPushed called after a sync that carried this device's changes up,
 *   also one that failed after some of them had gone up (issue #254),
 *   and awaited before [syncOnce] returns, so a WorkManager job keeps the
 *   process until it is done: a standalone watch nudges the paired phone
 *   there (issue #249). It should bound its own time; what it throws is
 *   dropped, since the sync itself has succeeded.
 */
class SyncClient(
    private val store: SyncStore,
    private val settings: SyncSettings,
    private val tokens: TokenStore,
    private val http: HttpClient,
    private val clock: () -> Long = ::systemMillis,
    private val retryDelaysMillis: List<Long> = listOf(2_000L, 8_000L),
    private val onSignedOut: suspend () -> Unit = {},
    /** The language the app shows (`en`, `sv`), sent when an account is made, for the server's welcome email. */
    private val language: () -> String? = { null },
    private val onPushed: suspend () -> Unit = {},
) {
    /** Sync itself is core's [SyncLoop]; this class gives it Room, the settings and Ktor. */
    private val loop = SyncLoop(
        local = store,
        session = object : SyncSession {
            override suspend fun serverUrl() = settings.serverUrl()
            override suspend fun token() = tokens.read()
            override suspend fun deviceId() = settings.deviceId()
            override suspend fun cursor() = settings.cursor()
            override suspend fun setCursor(cursor: Long) { settings.setCursor(cursor) }
            override suspend fun recordSuccess(at: Long) { settings.recordSuccess(at) }
            override suspend fun recordFailure(failure: SyncFailure) { settings.recordFailure(failure) }
            override suspend fun signedOutByServer() {
                tokens.write(null)
                settings.signedOut(SyncFailure.SIGNED_OUT)
            }
        },
        transport = SyncTransport { baseUrl, token, deviceId, request ->
            try {
                val response = http.post(baseUrl + SYNC_PATH) {
                    bearerAuth(token)
                    header(DEVICE_HEADER, deviceId)
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
                if (!response.status.isSuccess()) {
                    SyncReply.Status(response.status.value, runCatching { response.body<ErrorBody>().error.code }.getOrNull())
                } else {
                    try {
                        SyncReply.Answer(response.body<SyncResponse>())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        SyncReply.Unreadable
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                SyncReply.Unreachable
            } catch (e: Exception) {
                // Anything else from the client is the answer's fault, as before: a server error, retried.
                SyncReply.Unreadable
            }
        },
        clock = clock,
        retryDelaysMillis = retryDelaysMillis,
        onSignedOut = onSignedOut,
    )

    /** True while a sync is in progress, for the settings screen. */
    val running: StateFlow<Boolean> = loop.running

    /**
     * One full sync, core's [SyncLoop]: plan, POST each chunk with the
     * latest cursor, apply each response in one Room transaction, store the
     * cursor, pull again while a response is full. Success and failure are
     * recorded in [SyncSettings]; a 401 signs the device out.
     */
    suspend fun syncOnce(): SyncResult = withContext(ioDispatcher) {
        loop.syncOnce().also { result ->
            // A sync that failed after a chunk went up counts too: its retry has nothing left to push (issue #254).
            val pushed = when (result) {
                is SyncResult.Success -> result.pushed
                is SyncResult.Failed -> result.pushed
                SyncResult.NotSignedIn -> 0
            }
            if (pushed > 0) afterPush()
        }
    }

    private suspend fun afterPush() {
        try {
            onPushed()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The rows went up and came back applied; a failed follow-up must not report the sync as failed.
        }
    }

    /**
     * `POST /api/v1/auth/password/forgot` at [baseUrl]: a link to choose a
     * new password, mailed to [email] if an account has it (the answer is the
     * same either way). Stores nothing.
     */
    suspend fun forgotPassword(baseUrl: String, email: String): ForgotOutcome = withContext(ioDispatcher) {
        try {
            val response = http.post(baseUrl + FORGOT_PASSWORD_PATH) {
                contentType(ContentType.Application.Json)
                setBody(ForgotBody(email, language()))
            }
            when {
                response.status.isSuccess() -> ForgotOutcome.SENT
                response.status.value == 404 -> ForgotOutcome.NOT_OFFERED
                response.status.value == 429 -> ForgotOutcome.RATE_LIMITED
                response.status.value == 400 -> ForgotOutcome.INVALID_EMAIL
                else -> ForgotOutcome.FAILED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ForgotOutcome.NETWORK
        }
    }

    /** `POST /api/v1/auth/login`, or `/register` when [create]. Stores nothing; [SyncAccount] does. */
    suspend fun authenticate(baseUrl: String, email: String, password: String, create: Boolean): AuthResult =
        withContext(ioDispatcher) {
            try {
                val response = http.post(baseUrl + if (create) REGISTER_PATH else LOGIN_PATH) {
                    contentType(ContentType.Application.Json)
                    setBody(Credentials(email, password, if (create) language() else null))
                }
                if (response.status.isSuccess()) {
                    val session = response.body<Session>()
                    AuthResult.Success(
                        session.token,
                        session.user?.email ?: email,
                        session.user?.googleLinked == true,
                        session.user?.appleLinked == true,
                        session.user?.id,
                        hasPassword = session.user?.hasPassword ?: true,
                    )
                } else {
                    AuthResult.Failed(authFailure(response), response.status.value)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                AuthResult.Failed(AuthFailure.NETWORK)
            } catch (e: Exception) {
                AuthResult.Failed(AuthFailure.SERVER)
            }
        }

    /**
     * `GET /api/v1/auth/methods` at [baseUrl]: whether the server offers Google
     * and Apple sign-in, and with which client ids. A server from before the route (404)
     * offers the password only.
     */
    suspend fun authMethods(baseUrl: String): AuthMethodsResult = withContext(ioDispatcher) {
        try {
            val response = http.get(baseUrl + METHODS_PATH)
            when {
                response.status.isSuccess() -> {
                    val body = response.body<MethodsBody>()
                    AuthMethodsResult.Success(
                        AuthMethods(
                            body.password,
                            body.google?.clientId?.takeIf { it.isNotBlank() },
                            body.apple?.clientId?.takeIf { it.isNotBlank() },
                        ),
                    )
                }
                response.status.value == 404 -> AuthMethodsResult.Success(AuthMethods(password = true, googleClientId = null))
                response.status.value == 405 -> AuthMethodsResult.Failed(AuthFailure.NOT_A_SERVER)
                response.status.value == 429 -> AuthMethodsResult.Failed(AuthFailure.RATE_LIMITED)
                else -> AuthMethodsResult.Failed(AuthFailure.SERVER)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AuthMethodsResult.Failed(AuthFailure.NETWORK)
        } catch (e: Exception) {
            AuthMethodsResult.Failed(AuthFailure.SERVER)
        }
    }

    /**
     * `POST /api/v1/auth/google/nonce` at [baseUrl] (issue #155): the nonce the
     * Google token must be bound to, through `core.sync.googleNonceClaim`. A
     * server without the route (404) is never signed in to without one: a
     * server that merely claimed to be older would get an unbound token.
     */
    suspend fun googleNonce(baseUrl: String): GoogleNonceResult = withContext(ioDispatcher) {
        try {
            val response = http.post(baseUrl + GOOGLE_NONCE_PATH)
            when {
                response.status.isSuccess() -> response.body<NonceBody>().nonce.takeIf { it.isNotBlank() }
                    ?.let { GoogleNonceResult.Success(it) } ?: GoogleNonceResult.Failed(AuthFailure.SERVER)
                response.status.value == 404 -> GoogleNonceResult.Failed(AuthFailure.GOOGLE_NOT_OFFERED)
                response.status.value == 429 -> GoogleNonceResult.Failed(AuthFailure.RATE_LIMITED)
                else -> GoogleNonceResult.Failed(AuthFailure.SERVER)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            GoogleNonceResult.Failed(AuthFailure.NETWORK)
        } catch (e: Exception) {
            GoogleNonceResult.Failed(AuthFailure.SERVER)
        }
    }

    /**
     * `POST /api/v1/auth/google {id_token, nonce}` at [baseUrl]: a Google ID
     * token for the server's client id, made with the claim for [nonce] (from
     * [googleNonce]), traded for a session token as `/login` answers. Stores
     * nothing; [SyncAccount] does.
     */
    suspend fun loginWithGoogle(baseUrl: String, idToken: String, nonce: String): AuthResult =
        idTokenLogin(baseUrl + GOOGLE_PATH, idToken, rejected = AuthFailure.GOOGLE_REJECTED, nonce = nonce) { code ->
            when (code) {
                "email_not_verified" -> AuthFailure.GOOGLE_EMAIL_UNVERIFIED
                "google_account_mismatch" -> AuthFailure.GOOGLE_ACCOUNT_MISMATCH
                "not_configured" -> AuthFailure.GOOGLE_NOT_OFFERED
                else -> null
            }
        }

    /**
     * `POST /api/v1/auth/apple {id_token}` at [baseUrl]: an ID token from
     * Sign in with Apple, whose audience is this app's bundle id (which the
     * server must list in `TUNG_APPLE_CLIENT_ID`), traded for a session as
     * Google's is. Stores nothing; [SyncAccount] does.
     */
    suspend fun loginWithApple(baseUrl: String, idToken: String): AuthResult =
        idTokenLogin(baseUrl + APPLE_PATH, idToken, rejected = AuthFailure.APPLE_REJECTED) { code ->
            when (code) {
                "email_not_verified" -> AuthFailure.APPLE_EMAIL_UNVERIFIED
                "apple_account_mismatch" -> AuthFailure.APPLE_ACCOUNT_MISMATCH
                "not_configured" -> AuthFailure.APPLE_NOT_OFFERED
                else -> null
            }
        }

    /**
     * An identity provider's ID token for a session at [url]. [failure] names
     * the provider's error codes; another 401 is [rejected], a 400 a
     * malformed request, anything else as `/login`.
     */
    private suspend fun idTokenLogin(
        url: String,
        idToken: String,
        rejected: AuthFailure,
        nonce: String? = null,
        failure: (code: String?) -> AuthFailure?,
    ): AuthResult =
        withContext(ioDispatcher) {
            try {
                val response = http.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(IdTokenBody(idToken, nonce, language()))
                }
                if (response.status.isSuccess()) {
                    val session = response.body<Session>()
                    val user = session.user
                    AuthResult.Success(
                        session.token,
                        user?.email.orEmpty(),
                        // An older server leaves a flag out: the provider just signed in with is linked.
                        googleLinked = user?.googleLinked ?: (rejected == AuthFailure.GOOGLE_REJECTED),
                        appleLinked = user?.appleLinked ?: (rejected == AuthFailure.APPLE_REJECTED),
                        userId = user?.id,
                        // An older server leaves it out: an account met through a provider may have none.
                        hasPassword = user?.hasPassword ?: false,
                    )
                } else {
                    val code = runCatching { response.body<ErrorBody>().error.code }.getOrNull()
                    AuthResult.Failed(
                        failure(code) ?: when (response.status.value) {
                            401 -> rejected
                            400 -> AuthFailure.INVALID_REQUEST
                            else -> authFailure(response)
                        },
                        response.status.value,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                AuthResult.Failed(AuthFailure.NETWORK)
            } catch (e: Exception) {
                AuthResult.Failed(AuthFailure.SERVER)
            }
        }

    /**
     * `POST /api/v1/auth/verify/resend`: a new link to confirm the account's
     * email, in the app's language. Stores nothing.
     */
    suspend fun resendConfirmation(): ResendOutcome = withContext(ioDispatcher) {
        val baseUrl = settings.serverUrl() ?: return@withContext ResendOutcome.FAILED
        val token = tokens.read() ?: return@withContext ResendOutcome.FAILED
        try {
            val response = http.post(baseUrl + RESEND_CONFIRMATION_PATH) {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(ResendBody(language()))
            }
            when {
                response.status.isSuccess() -> ResendOutcome.SENT
                response.status.value == 429 -> ResendOutcome.RATE_LIMITED
                else -> ResendOutcome.FAILED
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ResendOutcome.NETWORK
        }
    }

    /** `GET /api/v1/me` with this device's token; null when signed out, offline or refused. */
    suspend fun me(): AccountInfo? = withContext(ioDispatcher) {
        val baseUrl = settings.serverUrl() ?: return@withContext null
        val token = tokens.read() ?: return@withContext null
        try {
            val response = http.get(baseUrl + ME_PATH) { bearerAuth(token) }
            if (!response.status.isSuccess()) return@withContext null
            val user = response.body<SessionUser>()
            AccountInfo(user.email.orEmpty(), user.hasPassword ?: true, user.googleLinked ?: false, user.appleLinked ?: false, user.id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * `POST /api/v1/auth/logout/others` with this device's token and its
     * `X-Tung-Device` (so its own push endpoint stays): every other token of
     * the account stops working. Stores nothing.
     */
    suspend fun signOutOthers(): SignOutOthersOutcome = withContext(ioDispatcher) {
        val baseUrl = settings.serverUrl() ?: return@withContext SignOutOthersOutcome.NotSignedIn
        val token = tokens.read() ?: return@withContext SignOutOthersOutcome.NotSignedIn
        try {
            val response = http.post(baseUrl + LOGOUT_OTHERS_PATH) {
                bearerAuth(token)
                header(DEVICE_HEADER, settings.deviceId())
            }
            when {
                response.status.isSuccess() -> SignOutOthersOutcome.Done(response.body<SignedOutOthersBody>().revokedTokens)
                response.status.value == 401 -> SignOutOthersOutcome.SignedOut
                response.status.value == 429 -> SignOutOthersOutcome.RateLimited
                response.status.value == 404 || response.status.value == 405 -> SignOutOthersOutcome.NotAServer
                else -> SignOutOthersOutcome.Server
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            SignOutOthersOutcome.Network
        } catch (e: Exception) {
            SignOutOthersOutcome.Server
        }
    }

    /**
     * `POST /api/v1/auth/password {current_password, new_password}` with this
     * device's token and `X-Tung-Device`: the server changes the password and
     * signs every other device out. A 403 `wrong_password` is not a sign-out.
     * Stores nothing.
     */
    suspend fun changePassword(current: String, new: String): ChangePasswordOutcome = withContext(ioDispatcher) {
        val baseUrl = settings.serverUrl() ?: return@withContext ChangePasswordOutcome.NOT_SIGNED_IN
        val token = tokens.read() ?: return@withContext ChangePasswordOutcome.NOT_SIGNED_IN
        try {
            val response = http.post(baseUrl + CHANGE_PASSWORD_PATH) {
                bearerAuth(token)
                header(DEVICE_HEADER, settings.deviceId())
                contentType(ContentType.Application.Json)
                setBody(PasswordChangeBody(current, new))
            }
            val code = if (response.status.isSuccess()) null else runCatching { response.body<ErrorBody>().error.code }.getOrNull()
            when {
                response.status.isSuccess() -> ChangePasswordOutcome.CHANGED
                response.status.value == 401 -> ChangePasswordOutcome.SIGNED_OUT
                code == "wrong_password" -> ChangePasswordOutcome.WRONG_PASSWORD
                code == "weak_password" -> ChangePasswordOutcome.WEAK_PASSWORD
                code == "no_password" -> ChangePasswordOutcome.NO_PASSWORD
                response.status.value == 429 -> ChangePasswordOutcome.RATE_LIMITED
                response.status.value == 404 || response.status.value == 405 -> ChangePasswordOutcome.NOT_A_SERVER
                else -> ChangePasswordOutcome.SERVER
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ChangePasswordOutcome.NETWORK
        } catch (e: Exception) {
            ChangePasswordOutcome.SERVER
        }
    }

    /**
     * `POST /api/v1/link/start` with this device's token: a code another
     * device (a watch) can trade for a token of the same account. Stores nothing.
     */
    suspend fun startLink(): LinkStartResult = withContext(ioDispatcher) {
        val baseUrl = settings.serverUrl() ?: return@withContext LinkStartResult.Failed(LinkFailure.NOT_SIGNED_IN)
        val token = tokens.read() ?: return@withContext LinkStartResult.Failed(LinkFailure.NOT_SIGNED_IN)
        try {
            val response = http.post(baseUrl + LINK_START_PATH) { bearerAuth(token) }
            if (response.status.isSuccess()) {
                val body = response.body<LinkCodeBody>()
                LinkStartResult.Success(LinkCode(body.code, body.expiresAt))
            } else {
                LinkStartResult.Failed(
                    when (response.status.value) {
                        401 -> LinkFailure.SIGNED_OUT
                        429 -> LinkFailure.RATE_LIMITED
                        404, 405 -> LinkFailure.NOT_A_SERVER
                        else -> LinkFailure.SERVER
                    },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            LinkStartResult.Failed(LinkFailure.NETWORK)
        } catch (e: Exception) {
            LinkStartResult.Failed(LinkFailure.SERVER)
        }
    }

    /**
     * `POST /api/v1/feedback` with this device's token: a bug or an idea and
     * up to three screenshots, as the server's admins read them. [images]
     * are the files' bytes (PNG, JPEG or WebP), sent as base64.
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    suspend fun sendFeedback(kind: String, message: String, images: List<ByteArray>, platform: String, appVersion: String?): FeedbackOutcome =
        withContext(ioDispatcher) {
            val baseUrl = settings.serverUrl() ?: return@withContext FeedbackOutcome.NOT_SIGNED_IN
            val token = tokens.read() ?: return@withContext FeedbackOutcome.NOT_SIGNED_IN
            val body = FeedbackBody(kind, message.trim(), platform, appVersion, images.map { kotlin.io.encoding.Base64.Default.encode(it) })
            try {
                val response = http.post(baseUrl + FEEDBACK_PATH) {
                    bearerAuth(token)
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
                when {
                    response.status.isSuccess() -> FeedbackOutcome.SENT
                    response.status.value == 401 -> FeedbackOutcome.SIGNED_OUT
                    response.status.value == 413 -> FeedbackOutcome.TOO_LARGE
                    response.status.value == 429 -> FeedbackOutcome.TOO_MANY_TODAY
                    response.status.value == 404 || response.status.value == 405 -> FeedbackOutcome.NOT_A_SERVER
                    else -> FeedbackOutcome.SERVER
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                FeedbackOutcome.NETWORK
            } catch (e: Exception) {
                FeedbackOutcome.SERVER
            }
        }

    /**
     * `DELETE /api/v1/me {email}` with this device's token: the server deletes
     * the account and everything of it. Stores nothing; [SyncAccount] signs out.
     */
    suspend fun deleteAccount(email: String): DeleteAccountOutcome = withContext(ioDispatcher) {
        val baseUrl = settings.serverUrl() ?: return@withContext DeleteAccountOutcome.NOT_SIGNED_IN
        val token = tokens.read() ?: return@withContext DeleteAccountOutcome.NOT_SIGNED_IN
        try {
            val response = http.delete(baseUrl + ME_PATH) {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(DeleteAccountBody(email.trim()))
            }
            val code = if (response.status.isSuccess()) null else runCatching { response.body<ErrorBody>().error.code }.getOrNull()
            when {
                response.status.isSuccess() -> DeleteAccountOutcome.DELETED
                response.status.value == 401 -> DeleteAccountOutcome.SIGNED_OUT
                code == "email_mismatch" -> DeleteAccountOutcome.EMAIL_MISMATCH
                code == "session_required" -> DeleteAccountOutcome.NOT_ALLOWED
                response.status.value == 404 || response.status.value == 405 -> DeleteAccountOutcome.NOT_A_SERVER
                else -> DeleteAccountOutcome.SERVER
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            DeleteAccountOutcome.NETWORK
        } catch (e: Exception) {
            DeleteAccountOutcome.SERVER
        }
    }

    /**
     * `POST /api/v1/link/claim {code}` at [baseUrl], without a token: a valid
     * code comes back as a token for its account. Stores nothing; [SyncAccount] does.
     */
    suspend fun claimLink(baseUrl: String, code: String): LinkClaimResult = withContext(ioDispatcher) {
        try {
            val response = http.post(baseUrl + LINK_CLAIM_PATH) {
                contentType(ContentType.Application.Json)
                setBody(LinkClaimBody(code))
            }
            if (response.status.isSuccess()) {
                val session = response.body<Session>()
                LinkClaimResult.Success(session.token, session.user?.email.orEmpty(), session.user?.id)
            } else {
                val errorCode = runCatching { response.body<ErrorBody>().error.code }.getOrNull()
                LinkClaimResult.Failed(
                    when {
                        errorCode == "invalid_code" -> LinkFailure.INVALID_CODE
                        response.status.value == 429 -> LinkFailure.RATE_LIMITED
                        response.status.value == 404 || response.status.value == 405 -> LinkFailure.NOT_A_SERVER
                        else -> LinkFailure.SERVER
                    },
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            LinkClaimResult.Failed(LinkFailure.NETWORK)
        } catch (e: Exception) {
            LinkClaimResult.Failed(LinkFailure.SERVER)
        }
    }

    /**
     * `POST /api/v1/push/endpoints`: tells the server where to wake this
     * device ([transport] and [endpoint]: an FCM token or a UnifiedPush URL),
     * under this device's id; the server replaces an earlier one of the same
     * device. The endpoint's server id, or null when it did not take it.
     */
    suspend fun registerPushEndpoint(transport: String, endpoint: String): String? = withContext(ioDispatcher) {
        val baseUrl = settings.serverUrl() ?: return@withContext null
        val token = tokens.read() ?: return@withContext null
        try {
            val response = http.post(baseUrl + PUSH_ENDPOINTS_PATH) {
                bearerAuth(token)
                header(DEVICE_HEADER, settings.deviceId())
                contentType(ContentType.Application.Json)
                setBody(PushEndpointRequest(settings.deviceId(), transport, endpoint))
            }
            if (response.status.isSuccess()) response.body<PushEndpoint>().id else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /** `DELETE /api/v1/push/endpoints/{id}` while signed in: the device has no push transport any more. Best effort. */
    suspend fun deletePushEndpoint(id: String) {
        val baseUrl = settings.serverUrl() ?: return
        val token = tokens.read() ?: return
        deletePushEndpoint(baseUrl, token, id)
    }

    /** `DELETE /api/v1/push/endpoints/{id}` with [token] at [baseUrl], before signing out. Best effort. */
    suspend fun deletePushEndpoint(baseUrl: String, token: String, id: String) {
        withContext(ioDispatcher) {
            try {
                http.delete("$baseUrl$PUSH_ENDPOINTS_PATH/$id") { bearerAuth(token) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Offline: the server drops it when its transport answers 404/410, or keeps waking a signed-out app, which then does nothing.
            }
        }
    }

    /** `POST /api/v1/auth/logout`: revokes the token on the server. Best effort; signing out locally never waits on it. */
    suspend fun logout(baseUrl: String, token: String) {
        withContext(ioDispatcher) {
            try {
                http.post(baseUrl + LOGOUT_PATH) { bearerAuth(token) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Offline or gone: the token stays valid on the server until revoked from another device.
            }
        }
    }

    private suspend fun authFailure(response: HttpResponse): AuthFailure = when (response.status.value) {
        401 -> AuthFailure.INVALID_CREDENTIALS
        409 -> AuthFailure.ACCOUNT_EXISTS
        429 -> AuthFailure.RATE_LIMITED
        404, 405 -> AuthFailure.NOT_A_SERVER
        400 -> {
            val code = runCatching { response.body<ErrorBody>().error.code }.getOrNull()
            if (code == "weak_password") AuthFailure.WEAK_PASSWORD else AuthFailure.INVALID_REQUEST
        }
        in 400..499 -> AuthFailure.INVALID_REQUEST
        else -> AuthFailure.SERVER
    }

    private class SyncFailedException(val failure: SyncFailure) : Exception(failure.key)

    @Serializable
    private data class Credentials(val email: String, val password: String, val language: String? = null)

    @Serializable
    private data class FeedbackBody(
        val kind: String,
        val message: String,
        val platform: String,
        @SerialName("app_version") val appVersion: String?,
        val images: List<String>,
    )

    @Serializable
    private data class LinkCodeBody(val code: String, @SerialName("expires_at") val expiresAt: Long)

    @Serializable
    private data class LinkClaimBody(val code: String)

    @Serializable
    private data class Session(val token: String, val user: SessionUser? = null)

    /** The server's user; the flags are null from a server from before Google sign-in. */
    @Serializable
    private data class SessionUser(
        val id: String? = null,
        val email: String? = null,
        @SerialName("has_password") val hasPassword: Boolean? = null,
        @SerialName("google_linked") val googleLinked: Boolean? = null,
        @SerialName("apple_linked") val appleLinked: Boolean? = null,
    )

    @Serializable
    private data class IdTokenBody(@SerialName("id_token") val idToken: String, val nonce: String? = null, val language: String? = null)

    @Serializable
    private data class NonceBody(val nonce: String = "")

    @Serializable
    private data class ResendBody(val language: String? = null)

    @Serializable
    private data class ForgotBody(val email: String, val language: String? = null)

    @Serializable
    private data class MethodsBody(val password: Boolean = true, val google: MethodBody? = null, val apple: MethodBody? = null)

    @Serializable
    private data class MethodBody(@SerialName("client_id") val clientId: String)

    @Serializable
    private data class DeleteAccountBody(val email: String)

    @Serializable
    private data class PasswordChangeBody(
        @SerialName("current_password") val currentPassword: String,
        @SerialName("new_password") val newPassword: String,
    )

    @Serializable
    private data class SignedOutOthersBody(@SerialName("revoked_tokens") val revokedTokens: Int = 0)

    @Serializable
    private data class ErrorBody(val error: ErrorDetail)

    @Serializable
    private data class ErrorDetail(val code: String, val message: String = "")

    private companion object {
        const val LOGIN_PATH = "/api/v1/auth/login"
        const val REGISTER_PATH = "/api/v1/auth/register"
        const val LOGOUT_PATH = "/api/v1/auth/logout"
        const val LOGOUT_OTHERS_PATH = "/api/v1/auth/logout/others"
        const val CHANGE_PASSWORD_PATH = "/api/v1/auth/password"
        const val GOOGLE_PATH = "/api/v1/auth/google"
        const val GOOGLE_NONCE_PATH = "/api/v1/auth/google/nonce"
        const val APPLE_PATH = "/api/v1/auth/apple"
        const val METHODS_PATH = "/api/v1/auth/methods"
        const val ME_PATH = "/api/v1/me"
        const val RESEND_CONFIRMATION_PATH = "/api/v1/auth/verify/resend"
        const val FORGOT_PASSWORD_PATH = "/api/v1/auth/password/forgot"
        const val LINK_START_PATH = "/api/v1/link/start"
        const val FEEDBACK_PATH = "/api/v1/feedback"
        const val LINK_CLAIM_PATH = "/api/v1/link/claim"
    }
}
