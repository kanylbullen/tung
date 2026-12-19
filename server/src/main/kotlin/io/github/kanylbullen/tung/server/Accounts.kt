package io.github.kanylbullen.tung.server

import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.exceptions.ExposedSQLException
import org.jetbrains.exposed.sql.SortOrder
import org.jetbrains.exposed.sql.SqlExpressionBuilder.eq
import org.jetbrains.exposed.sql.SqlExpressionBuilder.greater
import org.jetbrains.exposed.sql.SqlExpressionBuilder.isNull
import org.jetbrains.exposed.sql.SqlExpressionBuilder.less
import org.jetbrains.exposed.sql.Transaction
import org.jetbrains.exposed.sql.and
import org.jetbrains.exposed.sql.deleteWhere
import org.jetbrains.exposed.sql.insert
import org.jetbrains.exposed.sql.or
import org.jetbrains.exposed.sql.selectAll
import org.jetbrains.exposed.sql.update
import io.github.kanylbullen.tung.core.newId
import io.github.kanylbullen.tung.server.auth.IdIdentity
import io.github.kanylbullen.tung.server.auth.IdProvider
import io.github.kanylbullen.tung.server.auth.IdTokens
import io.github.kanylbullen.tung.server.oauth.GoogleConsent
import io.github.kanylbullen.tung.server.oauth.OAuthCodes
import io.github.kanylbullen.tung.server.oauth.OAuthRefreshTokens
import io.github.kanylbullen.tung.server.routes.LinkCodes
import io.github.kanylbullen.tung.server.routes.SlidingWindowLimiter
import io.github.kanylbullen.tung.server.routes.LINK_TOKEN_NAME
import io.github.kanylbullen.tung.server.routes.TesterSignups
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import org.jetbrains.exposed.sql.Column
import org.jetbrains.exposed.sql.Op
import org.jetbrains.exposed.sql.SqlExpressionBuilder.neq
import org.jetbrains.exposed.sql.ResultRow

private val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+$")
private const val MIN_PASSWORD = 8
private const val MAX_PASSWORD = 1024
private const val MAX_EVICTION_MARKS = 10_000

/** How long an emailed confirmation link works. */
const val EMAIL_CONFIRM_LIFETIME_MS = 7 * 24 * 60 * 60 * 1000L

/**
 * An address registered but never confirmed blocks a new registration of it
 * this long; after that the unconfirmed account (which holds nothing on the
 * server, as it could not sync) gives way, so nobody can hold an address
 * they do not own.
 */
const val UNCONFIRMED_HOLD_MS = 24 * 60 * 60 * 1000L

/** Confirmation emails one account may ask for again, per day (and each ask counts against the sign-in rate limit). */
const val CONFIRM_RESENDS_PER_DAY = 3

/** How long a link to choose a new password works. */
const val PASSWORD_RESET_LIFETIME_MS = 60 * 60 * 1000L

/**
 * Password-reset emails one account gets, per day, however often they are
 * asked for: someone who registered a stranger's address could otherwise
 * keep mailing them.
 */
const val RESET_MAILS_PER_DAY = 3

/** What choosing a new password by an emailed link gave. */
enum class ResetOutcome { DONE, WEAK_PASSWORD, INVALID_LINK }

/**
 * A sign-in session or a watch's token that nothing has used for this long
 * stops working, and the device signs in again: a token that leaked once is
 * not good for ever. API tokens a user made, and OAuth grants (which have
 * their own `expires_at`), are not affected.
 */
const val SESSION_IDLE_MS = 180L * 24 * 60 * 60 * 1000

/** last_used_at is written at most this often per token, so reads do not each cost a write. */
private const val LAST_USED_RESOLUTION_MS = 60_000L

/** The tokens [SESSION_IDLE_MS] ends: sign-ins and watches. */
private val IDLE_EXPIRING_TOKENS = setOf(Tokens.SESSION_NAME, LINK_TOKEN_NAME)

/**
 * Users, passwords, sign-in with Google and Apple, session tokens and API
 * tokens. One table holds both kinds of token. [google] is null when the
 * instance has no Google client id (`TUNG_GOOGLE_CLIENT_ID`), [apple] when it
 * has no Apple one (`TUNG_APPLE_CLIENT_ID`).
 */
class Accounts(
    private val db: Db,
    val google: IdTokens? = null,
    private val welcome: WelcomeMail? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    val apple: IdTokens? = null,
) {

    /**
     * Whether a new password account must confirm its email before it may
     * sync: only when this server can send the link (`TUNG_RESEND_API_KEY`).
     * Without mail every account counts as confirmed, as before.
     */
    val verifiesEmail: Boolean get() = welcome?.canSend == true

    private val resends = SlidingWindowLimiter(CONFIRM_RESENDS_PER_DAY, 24 * 60 * 60 * 1000L, clock)
    private val resetMails = SlidingWindowLimiter(RESET_MAILS_PER_DAY, 24 * 60 * 60 * 1000L, clock)
    private val evictionSeq = AtomicLong(0L)
    private val lastEvictionSeq = ConcurrentHashMap<String, EvictionMark>()

    suspend fun register(credentials: Credentials): SessionDto {
        val email = normalizeEmail(credentials.email)
        val password = credentials.password
        if (password.length !in MIN_PASSWORD..MAX_PASSWORD) {
            throw badRequest("The password must be $MIN_PASSWORD to $MAX_PASSWORD characters.", "weak_password")
        }
        val hash = withContext(Dispatchers.Default) { Passwords.hash(password) }
        val now = clock()
        val confirming = verifiesEmail
        return try {
            val (session, confirmToken) = db.tx {
                Users.selectAll().where { Users.email eq email }.singleOrNull()?.let { held ->
                    // An address someone registered and never confirmed gives way after a day: see UNCONFIRMED_HOLD_MS.
                    val unconfirmed = held[Users.emailVerifiedAt] == null && !held.providerLinked()
                    if (!(confirming && unconfirmed && held[Users.createdAt] <= now - UNCONFIRMED_HOLD_MS)) throw emailTaken()
                    // Under its lock and only if it is still unconfirmed: a confirmation or a Google or Apple link
                    // may have committed since the read.
                    lockUser(held[Users.id])
                    val gone = Users.deleteWhere {
                        (Users.id eq held[Users.id]) and Users.emailVerifiedAt.isNull() and Users.googleSub.isNull() and
                            Users.appleSub.isNull()
                    }
                    if (gone != 1) throw emailTaken()
                }
                val userId = newId()
                Users.insert {
                    it[id] = userId
                    it[Users.email] = email
                    it[passwordHash] = hash
                    it[createdAt] = now
                    // Without mail nothing is confirmed: 0 counts for syncing and proves nothing (V14).
                    it[emailVerifiedAt] = if (confirming) null else 0L
                }
                SessionDto(
                    insertToken(userId, Tokens.SESSION_NAME, Tokens.SCOPE_WRITE, now).token,
                    UserDto(userId, email, now, hasPassword = true, googleLinked = false, emailVerified = !confirming),
                ) to (if (confirming) newConfirmToken(userId, now) else null)
            }
            welcome?.account(email, credentials.language, confirmToken)
            session
        } catch (e: ExposedSQLException) {
            if (e.sqlState == "23505") throw emailTaken() else throw e
        }
    }

    suspend fun login(credentials: Credentials): SessionDto {
        val proof = verifyCredentials(credentials) ?: throw unauthorized("invalid_credentials", "Wrong email or password.")
        return session(proof.user) { requirePassword(proof) }
    }

    /**
     * `POST /auth/google` and `/auth/apple`: verifies the ID token, finds or
     * links or creates the user ([providerUser]) and answers what [login] answers.
     */
    suspend fun signInWith(provider: IdProvider, idToken: String, language: String? = null): SessionDto {
        val identity = verify(provider, idToken)
        repeat(2) { attempt ->
            try {
                val (session, created) = db.tx {
                    val (user, created) = resolveProviderUser(identity)
                    if (!created) requireProvider(user.id, identity.provider, identity.sub)
                    val token = insertToken(user.id, Tokens.SESSION_NAME, Tokens.SCOPE_WRITE, System.currentTimeMillis())
                    SessionDto(token.token, user) to created
                }
                if (created) welcome?.account(session.user.email, language)
                return session
            } catch (e: ExposedSQLException) {
                if (e.sqlState != "23505" || attempt == 1) throw e
            }
        }
        error("unreachable")
    }

    /**
     * A new session token for [user]: the one way login and sign-in with
     * Google or Apple end. [guard] runs first in the same transaction (see [requirePassword]).
     */
    private suspend fun session(user: UserDto, guard: Transaction.() -> Unit = { lockUser(user.id) }): SessionDto {
        val token = db.tx {
            guard()
            insertToken(user.id, Tokens.SESSION_NAME, Tokens.SCOPE_WRITE, System.currentTimeMillis())
        }
        return SessionDto(token.token, user)
    }

    /**
     * Inside a transaction that is about to issue a credential on the
     * strength of [proof]: takes [lockUser] and refuses unless the account
     * still has the password that was checked. Argon2 runs outside any
     * transaction, so without this a login that checked the password just
     * before the account was handed to its Google or Apple owner
     * ([evictUnverifiedHolders], under the same lock) would get a session
     * after the eviction, and keep it.
     */
    fun Transaction.requirePassword(proof: PasswordProof) {
        lockUser(proof.user.id)
        val current = Users.selectAll().where { Users.id eq proof.user.id }.singleOrNull()?.get(Users.passwordHash)
        if (current == null || current != proof.hash) throw unauthorized("invalid_credentials", "Wrong email or password.")
    }

    /**
     * Inside a transaction about to issue a credential for a provider sign-in:
     * takes [lockUser], verifies the account still exists with [provider] linked
     * to [sub], and when [evictionGen] is given refuses if access was evicted
     * since that generation.
     */
    fun Transaction.requireProvider(
        userId: String,
        provider: IdProvider,
        sub: String,
        evictionGen: Long? = null,
    ) {
        lockUser(userId)
        val row = Users.selectAll().where { Users.id eq userId }.singleOrNull()
        val linked = row?.get(provider.column)
        val evictedAfter = evictionGen != null && (lastEvictionSeq[userId]?.seq ?: 0L) > evictionGen
        if (row == null || linked != sub || evictedAfter) {
            throw unauthorized("invalid_${provider.code}_token", "Sign in with ${provider.label} again.")
        }
    }

    /** The identity in [provider]'s ID token; 404 `not_configured` when the instance has no client id for it. */
    suspend fun verify(provider: IdProvider, idToken: String): IdIdentity {
        val verifier = when (provider) {
            IdProvider.GOOGLE -> google
            IdProvider.APPLE -> apple
        } ?: throw ApiException(
            HttpStatusCode.NotFound,
            "not_configured",
            "Sign in with ${provider.label} is not set up on this server.",
        )
        return verifier.verify(idToken)
    }

    /**
     * The user a verified Google or Apple identity signs in as. By its sub
     * (`google_sub`, `apple_sub`) first; else, when the provider says the
     * email is verified, the account with that email, which gets the sub
     * (the link); else a new account without a password.
     *
     * A password account may have been registered by anyone, with someone
     * else's address, and waited for its owner to sign in with Google or Apple; even a
     * confirmed one, since confirming proves only that someone at the inbox
     * pressed a button. So the link hands the account to the verified owner and
     * shuts out whoever else may hold it: the password is removed, and every
     * token, OAuth grant and link code of the account is revoked
     * ([evictUnverifiedHolders]). The owner signs in with the provider from then
     * on, and signs the other devices in again. An account already linked to the
     * other provider is handed over the same way: a link proves only that its
     * provider vouches for the address now, so a second provider never joins
     * an account silently (an Apple ID made with someone's address would
     * otherwise be a lasting way into their Google account that nobody sees).
     * An unverified email that matches no linked account is refused: it proves
     * nothing about who owns the address. The consent page, `POST /auth/google`
     * and `POST /auth/apple` use it.
     */
    suspend fun providerSignIn(identity: IdIdentity, language: String? = null): ProviderSignIn {
        repeat(2) { attempt ->
            try {
                val (signIn, created) = db.tx {
                    val (user, created) = resolveProviderUser(identity)
                    if (!created) requireProvider(user.id, identity.provider, identity.sub)
                    ProviderSignIn(user, evictionSeq.get()) to created
                }
                // A new account, after its commit: the welcome email, as after registering.
                if (created) welcome?.account(signIn.user.email, language)
                return signIn
            } catch (e: ExposedSQLException) {
                // Two first sign-ins at once: the loser hits the unique index and finds the winner's row next time.
                if (e.sqlState != "23505" || attempt == 1) throw e
            }
        }
        error("unreachable")
    }

    suspend fun providerUser(identity: IdIdentity, language: String? = null): UserDto =
        providerSignIn(identity, language).user

    /** The user, and whether this call created it. */
    private fun Transaction.resolveProviderUser(identity: IdIdentity): Pair<UserDto, Boolean> {
        val provider = identity.provider
        val column = provider.column
        val label = provider.label
        Users.selectAll().where { column eq identity.sub }.singleOrNull()?.let { row ->
            // The provider verified the address when it was linked: an account confirmed by nothing else is confirmed now.
            if (!proven(row[Users.emailVerifiedAt])) {
                val userId = row[Users.id]
                lockUser(userId)
                val current = Users.selectAll().where { (Users.id eq userId) and (column eq identity.sub) }.singleOrNull()
                    ?: throw unauthorized("invalid_${provider.code}_token", "Sign in with $label again.")
                if (!proven(current[Users.emailVerifiedAt])) {
                    Users.update({ Users.id eq userId }) { it[emailVerifiedAt] = clock() }
                }
                return user(userId) to false
            }
            return row.toUserDto() to false
        }
        val email = identity.email
        if (email == null) {
            throw unauthorized(
                "email_not_verified",
                "$label shared no email address, so Tung cannot find or make the account. Share your email when you sign in, or use your password.",
            )
        }
        if (!identity.emailVerified) {
            throw unauthorized(
                "email_not_verified",
                "$label has not verified this account's email address, so it cannot sign in to Tung. Use your password, or a $label account with a verified email.",
            )
        }
        val found = Users.selectAll().where { Users.email eq email }.singleOrNull()
        if (found != null) {
            // Under the user's lock, so no credential is issued half-way through the hand-over, and read again
            // under it: a concurrent first sign-in may have linked the account meanwhile.
            val userId = found[Users.id]
            lockUser(userId)
            val current = Users.selectAll().where { Users.id eq userId }.singleOrNull()
            if (current != null) {
                val linked = current[column]
                if (linked == identity.sub) return user(userId) to false
                if (linked != null) {
                    throw conflict(
                        "${provider.code}_account_mismatch",
                        "This email belongs to an account linked to another $label account. Sign in with that one or with your password.",
                    )
                }
                val now = clock()
                Users.update({ (Users.id eq userId) and column.isNull() }) {
                    it[column] = identity.sub
                    it[passwordHash] = null
                    it[emailVerifiedAt] = now
                }
                evictUnverifiedHolders(userId, now)
                return user(userId) to false
            }
        }
        if (email.length > 254 || !EMAIL_PATTERN.matches(email)) {
            throw unauthorized("invalid_${provider.code}_token", "The $label account has no usable email address.")
        }
        val userId = newId()
        val now = System.currentTimeMillis()
        Users.insert {
            it[id] = userId
            it[Users.email] = email
            it[passwordHash] = null
            it[column] = identity.sub
            it[createdAt] = now
            it[emailVerifiedAt] = now
        }
        return UserDto(
            userId,
            email,
            now,
            hasPassword = false,
            googleLinked = provider == IdProvider.GOOGLE,
            appleLinked = provider == IdProvider.APPLE,
        ) to true
    }

    /**
     * Ends every way into [userId] that did not come from the address's
     * proven owner (a Google link, or a password chosen by an emailed link):
     * its API and session tokens (OAuth access tokens are API tokens, and a
     * refresh token of a revoked one is refused), its refresh tokens, its
     * unused OAuth codes, its link codes and its push endpoints. The session the caller is about
     * to create comes after this. The caller holds [lockUser], which every path that issues a
     * credential takes too, so nothing issued on an older password or token outlives this.
     */
    private fun Transaction.evictUnverifiedHolders(userId: String, now: Long) = endAccess(userId, now)

    /**
     * Revokes every token of [userId] but [keepToken], its refresh tokens,
     * unused OAuth codes and link codes, and the push endpoints of every
     * device but [keepDevice] (their devices would otherwise still hear when
     * the account changes). The caller holds [lockUser].
     */
    private fun Transaction.endAccess(userId: String, now: Long, keepToken: String? = null, keepDevice: String? = null) {
        ApiTokens.update({
            (ApiTokens.userId eq userId) and ApiTokens.revokedAt.isNull() and
                (if (keepToken == null) Op.TRUE else ApiTokens.id neq keepToken)
        }) { it[revokedAt] = now }
        OAuthRefreshTokens.update({ (OAuthRefreshTokens.userId eq userId) and OAuthRefreshTokens.revokedAt.isNull() }) {
            it[revokedAt] = now
        }
        OAuthCodes.deleteWhere { (OAuthCodes.userId eq userId) and OAuthCodes.usedAt.isNull() }
        LinkCodes.deleteWhere { LinkCodes.userId eq userId }
        PushEndpoints.update({
            (PushEndpoints.userId eq userId) and PushEndpoints.revokedAt.isNull() and
                (if (keepDevice == null) Op.TRUE else PushEndpoints.deviceId neq keepDevice)
        }) { it[revokedAt] = now }
        val seq = evictionSeq.incrementAndGet()
        lastEvictionSeq[userId] = EvictionMark(seq, now)
        if (lastEvictionSeq.size > MAX_EVICTION_MARKS) {
            lastEvictionSeq.entries.removeIf { (_, mark) -> now - mark.at > GoogleConsent.TICKET_TTL_MS }
        }
    }

    /**
     * The user with these credentials, or null. Takes as long for an unknown
     * email as for a wrong password. Login and the OAuth consent page use it.
     */
    suspend fun verifyCredentials(credentials: Credentials): PasswordProof? {
        val email = credentials.email.trim().lowercase()
        val user = db.tx { Users.selectAll().where { Users.email eq email }.singleOrNull() }
        // A user without a password (Google or Apple only) is refused like a wrong password, after the same work.
        val hash = user?.get(Users.passwordHash)
        val ok = withContext(Dispatchers.Default) { Passwords.verify(credentials.password, hash ?: Passwords.dummyHash) && hash != null }
        if (!ok || user == null || hash == null) return null
        return PasswordProof(user.toUserDto(), hash)
    }

    /** The principal for a bearer token, or null when it is unknown, revoked or expired. */
    suspend fun authenticate(token: String): TokenPrincipal? {
        if (!token.startsWith(Tokens.PREFIX)) return null
        val hash = Tokens.hash(token)
        val now = System.currentTimeMillis()
        return db.tx {
            val row = ApiTokens.selectAll()
                .where {
                    (ApiTokens.tokenHash eq hash) and ApiTokens.revokedAt.isNull() and
                        (ApiTokens.expiresAt.isNull() or (ApiTokens.expiresAt greater now))
                }
                .singleOrNull() ?: return@tx null
            val tokenId = row[ApiTokens.id]
            if (!row.works(now)) {
                // Revoked as well, so the list of tokens no longer shows it as working.
                ApiTokens.update({ ApiTokens.id eq tokenId }) { it[revokedAt] = now }
                return@tx null
            }
            ApiTokens.update({
                (ApiTokens.id eq tokenId) and
                    (ApiTokens.lastUsedAt.isNull() or (ApiTokens.lastUsedAt less now - LAST_USED_RESOLUTION_MS))
            }) { it[lastUsedAt] = now }
            // A server that stopped sending mail cannot confirm anyone: its unconfirmed accounts count as confirmed.
            val verified = !verifiesEmail ||
                Users.select(Users.emailVerifiedAt).where { Users.id eq row[ApiTokens.userId] }.single()[Users.emailVerifiedAt] != null
            TokenPrincipal(row[ApiTokens.userId], tokenId, row[ApiTokens.scope], emailVerified = verified)
        }
    }

    /**
     * `POST /verify-email` (the button on the link's page): the account of
     * an unexpired confirmation link is confirmed. False for a link that is
     * unknown, expired, or replaced by a newer one. Opening the link (a GET,
     * which mail scanners do by themselves) only shows the button: it is the
     * press that confirms. The link keeps working until it expires, so a
     * second press still says "confirmed".
     */
    suspend fun confirmEmail(token: String): Boolean {
        val now = clock()
        return db.tx {
            val row = EmailTokens.selectAll().where {
                (EmailTokens.tokenHash eq Tokens.hash(token)) and (EmailTokens.kind eq EmailTokens.KIND_VERIFY)
            }.singleOrNull() ?: return@tx false
            val userId = row[EmailTokens.userId]
            if (row[EmailTokens.expiresAt] <= now) return@tx false
            Users.update({ (Users.id eq userId) and Users.emailVerifiedAt.isNull() }) { it[emailVerifiedAt] = now }
            true
        }
    }

    /**
     * `POST /auth/verify/resend`: a new confirmation link to [principal]'s
     * address, the earlier ones spent. Nothing for an account already
     * confirmed. [CONFIRM_RESENDS_PER_DAY] per account; 404
     * `not_configured` on a server that sends no mail.
     */
    suspend fun resendConfirmation(principal: TokenPrincipal, language: String?) {
        val welcome = welcome?.takeIf { verifiesEmail } ?: throw ApiException(
            HttpStatusCode.NotFound,
            "not_configured",
            "This server sends no email, so there is nothing to confirm.",
        )
        val now = clock()
        val (email, token) = db.tx {
            val row = Users.selectAll().where { Users.id eq principal.userId }.single()
            if (row[Users.emailVerifiedAt] != null) return@tx null
            if (!resends.tryAcquire(principal.userId)) throw rateLimited()
            EmailTokens.deleteWhere { (EmailTokens.userId eq principal.userId) and (EmailTokens.kind eq EmailTokens.KIND_VERIFY) }
            row[Users.email] to newConfirmToken(principal.userId, now)
        } ?: return
        welcome.confirmAgain(email, language, token)
    }

    /**
     * `POST /auth/password/forgot`: a link to choose a new password, to
     * [email] if an account has it. The answer is the same whether or not
     * one does, so nobody learns who has an account; at most
     * [RESET_MAILS_PER_DAY] mails an account a day, more asks are
     * dropped silently. A Google-only account may set a password this way
     * too: the link proves the inbox. 404 `not_configured` on a server that
     * sends no mail.
     */
    suspend fun forgotPassword(email: String, language: String?) {
        val welcome = welcome?.takeIf { verifiesEmail } ?: throw ApiException(
            HttpStatusCode.NotFound,
            "not_configured",
            "This server sends no email, so it cannot reset a password. Ask its owner.",
        )
        val address = normalizeEmail(email)
        val now = clock()
        val token = db.tx {
            val userId = Users.select(Users.id).where { Users.email eq address }.singleOrNull()?.get(Users.id) ?: return@tx null
            if (!resetMails.tryAcquire(userId)) return@tx null
            EmailTokens.deleteWhere { (EmailTokens.userId eq userId) and (EmailTokens.kind eq EmailTokens.KIND_RESET) }
            newEmailToken(userId, EmailTokens.KIND_RESET, now, PASSWORD_RESET_LIFETIME_MS)
        } ?: return
        welcome.passwordReset(address, language, token)
    }

    /** Whether [token] is a reset link that still works: the page shows the form only then. */
    suspend fun resetLinkWorks(token: String): Boolean = db.tx { resetRow(token, clock()) != null }

    /**
     * The new password of a reset link's account. The link is spent, the
     * address counts as proven (the link came to its inbox), and every way
     * into the account is ended, as when Google takes an account over: its
     * tokens, sessions, OAuth grants, link codes and push endpoints, so
     * whoever knew the old password is out. The person signs in again.
     */
    suspend fun resetPassword(token: String, password: String): ResetOutcome {
        if (password.length !in MIN_PASSWORD..MAX_PASSWORD) return ResetOutcome.WEAK_PASSWORD
        if (!resetLinkWorks(token)) return ResetOutcome.INVALID_LINK
        val hash = withContext(Dispatchers.Default) { Passwords.hash(password) }
        return db.tx {
            val now = clock()
            val userId = resetRow(token, now)?.get(EmailTokens.userId) ?: return@tx ResetOutcome.INVALID_LINK
            lockUser(userId)
            // Read again under the lock: a second submit of the same form waited here, and finds the link spent.
            if (resetRow(token, now) == null) return@tx ResetOutcome.INVALID_LINK
            EmailTokens.deleteWhere { (EmailTokens.userId eq userId) and (EmailTokens.kind eq EmailTokens.KIND_RESET) }
            val proven = proven(Users.select(Users.emailVerifiedAt).where { Users.id eq userId }.single()[Users.emailVerifiedAt])
            Users.update({ Users.id eq userId }) {
                it[passwordHash] = hash
                if (!proven) it[emailVerifiedAt] = now
            }
            evictUnverifiedHolders(userId, now)
            ResetOutcome.DONE
        }
    }

    private fun Transaction.resetRow(token: String, now: Long): ResultRow? =
        EmailTokens.selectAll().where {
            (EmailTokens.tokenHash eq Tokens.hash(token)) and (EmailTokens.kind eq EmailTokens.KIND_RESET) and (EmailTokens.expiresAt greater now)
        }.singleOrNull()

    /** Whether [token] is a confirmation link that still works: its page shows the button only then. */
    suspend fun confirmLinkWorks(token: String): Boolean = db.tx {
        EmailTokens.selectAll().where {
            (EmailTokens.tokenHash eq Tokens.hash(token)) and (EmailTokens.kind eq EmailTokens.KIND_VERIFY) and (EmailTokens.expiresAt greater clock())
        }.empty().not()
    }

    /** A fresh confirmation link's token for [userId]; only its hash is stored. */
    private fun Transaction.newConfirmToken(userId: String, now: Long): String =
        newEmailToken(userId, EmailTokens.KIND_VERIFY, now, EMAIL_CONFIRM_LIFETIME_MS)

    /** A fresh one-use link's token of [kind] for [userId], working [lifetime]; only its hash is stored. */
    private fun Transaction.newEmailToken(userId: String, kind: String, now: Long, lifetime: Long): String {
        val token = Tokens.generate()
        EmailTokens.insert {
            it[tokenHash] = Tokens.hash(token)
            it[EmailTokens.userId] = userId
            it[EmailTokens.kind] = kind
            it[createdAt] = now
            it[expiresAt] = now + lifetime
        }
        return token
    }

    suspend fun me(userId: String): UserDto = db.tx { user(userId) }

    fun Transaction.user(userId: String): UserDto {
        return Users.selectAll().where { Users.id eq userId }.single().toUserDto()
    }

    private fun ResultRow.toUserDto() = UserDto(
        id = this[Users.id],
        email = this[Users.email],
        createdAt = this[Users.createdAt],
        hasPassword = this[Users.passwordHash] != null,
        googleLinked = this[Users.googleSub] != null,
        appleLinked = this[Users.appleSub] != null,
        emailVerified = this[Users.emailVerifiedAt] != null,
    )

    /**
     * When the token stops working: its `expires_at` (OAuth), or for a
     * session or watch [SESSION_IDLE_MS] after its last use; null for a
     * token that never expires.
     */
    private fun ResultRow.expiry(): Long? =
        this[ApiTokens.expiresAt]
            ?: if (this[ApiTokens.name] in IDLE_EXPIRING_TOKENS) (this[ApiTokens.lastUsedAt] ?: this[ApiTokens.createdAt]) + SESSION_IDLE_MS else null

    /** Whether an unrevoked token row still works at [now]. */
    private fun ResultRow.works(now: Long): Boolean = expiry()?.let { it > now } ?: true

    suspend fun listTokens(principal: TokenPrincipal): TokenList = db.tx {
        val tokens = ApiTokens.selectAll()
            .where { (ApiTokens.userId eq principal.userId) and ApiTokens.revokedAt.isNull() }
            .orderBy(ApiTokens.createdAt, SortOrder.DESC)
            .map {
                TokenDto(
                    id = it[ApiTokens.id],
                    name = it[ApiTokens.name],
                    scope = it[ApiTokens.scope],
                    createdAt = it[ApiTokens.createdAt],
                    lastUsedAt = it[ApiTokens.lastUsedAt],
                    expiresAt = it.expiry(),
                    current = it[ApiTokens.id] == principal.tokenId,
                )
            }
        TokenList(tokens)
    }

    suspend fun createToken(principal: TokenPrincipal, request: NewToken): CreatedToken {
        val name = validName(request.name)
        // The names the server gives its own tokens: a made token never passes for a sign-in (account deletion
        // trusts "session"), a watch or an OAuth grant.
        if (name.equals(Tokens.SESSION_NAME, ignoreCase = true) || name.equals("watch", ignoreCase = true) || name.startsWith("mcp:", ignoreCase = true)) {
            throw badRequest("'$name' is a name the server keeps for its own tokens. Choose another.", "reserved_name")
        }
        val scope = request.scope.trim().lowercase()
        if (scope != Tokens.SCOPE_READ && scope != Tokens.SCOPE_WRITE) {
            throw badRequest("scope must be 'read' or 'write', got '${request.scope}'.", "invalid_scope")
        }
        return db.tx {
            lockUser(principal.userId)
            requireSession(principal, "Create API tokens from the app or the web, signed in with your password, Google or Apple.")
            insertToken(principal.userId, name, scope, System.currentTimeMillis())
        }
    }

    /** `POST /auth/logout`: revokes only the caller's own token, whatever kind it is. */
    suspend fun logout(principal: TokenPrincipal) {
        val changed = db.tx {
            lockUser(principal.userId)
            ApiTokens.update({
                (ApiTokens.id eq principal.tokenId) and (ApiTokens.userId eq principal.userId) and ApiTokens.revokedAt.isNull()
            }) { it[revokedAt] = System.currentTimeMillis() }
        }
        if (changed == 0) throw notFound("Token")
    }

    /** Revokes one of the user's tokens; only from a sign-in session. A token of another user, or one already revoked, is not found. */
    suspend fun revokeToken(principal: TokenPrincipal, tokenId: String) {
        val changed = db.tx {
            lockUser(principal.userId)
            requireSession(principal, "Revoke tokens from the app or the web, signed in with your password, Google or Apple.")
            ApiTokens.update({
                (ApiTokens.id eq tokenId) and (ApiTokens.userId eq principal.userId) and ApiTokens.revokedAt.isNull()
            }) { it[revokedAt] = System.currentTimeMillis() }
        }
        if (changed == 0) throw notFound("Token")
    }

    /**
     * Deletes the account of [principal] and everything that is the user's:
     * training data, tokens, link codes, push endpoints, OAuth grants and
     * feedback, all through `ON DELETE CASCADE` from `users`. Only a
     * session token (a sign-in from an app or the web) may, never an API,
     * watch or OAuth token, and [confirmEmail] must be the account's email.
     * Under [lockUser], so no sync of the user's is half-way when the rows go.
     */
    suspend fun deleteAccount(principal: TokenPrincipal, confirmEmail: String) {
        db.tx {
            lockUser(principal.userId)
            requireSession(principal, "Delete the account from the app or the web, signed in with your password, Google or Apple.")
            val email = Users.selectAll().where { Users.id eq principal.userId }.single()[Users.email]
            if (!email.equals(confirmEmail.trim(), ignoreCase = true)) {
                throw badRequest("Type the account's email to confirm.", code = "email_mismatch")
            }
            deleteUserRows(principal.userId, email)
        }
    }

    /**
     * `DELETE /admin/users/{id}`: an admin deletes someone else's account,
     * exactly as [deleteAccount] deletes one's own (everything goes by
     * `ON DELETE CASCADE`). Only from an admin's sign-in session, never an
     * API or OAuth token, and [confirmEmail] must be the target's email, so a
     * wrong row in the list is not one tap away. An admin's account, the
     * caller's own included, is never deleted this way (409 `cannot_delete_admin`):
     * an admin leaves through Settings like anyone else.
     */
    suspend fun deleteAccountAsAdmin(principal: TokenPrincipal, admins: Admins, userId: String, confirmEmail: String) {
        admins.require(principal)
        db.tx {
            listOf(principal.userId, userId).distinct().sorted().forEach { lockUser(it) }
            requireSession(principal, "Delete accounts from Server admin, signed in with your password, Google or Apple.")
            val adminRow = Users.selectAll().where { Users.id eq principal.userId }.singleOrNull()
                ?: throw unauthorized("unauthorized", "This token was revoked. Sign in again.")
            if (!admins.isAdmin(adminRow[Users.email], adminRow.providerLinked(), adminRow[Users.emailVerifiedAt])) {
                throw forbidden("not_admin", "Only the server's admins may see this.")
            }
            val row = Users.selectAll().where { Users.id eq userId }.singleOrNull() ?: throw notFound("Account")
            val email = row[Users.email]
            if (!email.equals(confirmEmail.trim(), ignoreCase = true)) {
                throw badRequest("Type the account's email to confirm.", code = "email_mismatch")
            }
            if (userId == principal.userId || admins.isAdmin(email, row.providerLinked(), row[Users.emailVerifiedAt])) {
                throw conflict("cannot_delete_admin", "An admin's account is not deleted from Server admin.")
            }
            deleteUserRows(userId, email)
        }
    }

    private fun deleteUserRows(userId: String, email: String) {
        Users.deleteWhere { Users.id eq userId }
        // The Play test sign-up is linked to no account, only to the address: it goes with the account too.
        TesterSignups.deleteWhere { TesterSignups.email eq email.lowercase() }
    }

    /**
     * `POST /auth/logout/others`: every other way into the account ends (see
     * [endAccess]), and the caller's session and its device's push endpoint
     * ([device], the `X-Tung-Device` header) stay. Only a session token may,
     * so an API token or an assistant cannot sign its owner out. Answers how
     * many tokens it revoked.
     */
    suspend fun signOutOthers(principal: TokenPrincipal, device: String?): SignedOutOthers = db.tx {
        lockUser(principal.userId)
        requireSession(principal, "Sign out other devices from the app or the web.")
        val now = clock()
        // Only tokens that still work count: an expired grant or an idle session signed nothing out.
        val others = ApiTokens.selectAll().where {
            (ApiTokens.userId eq principal.userId) and ApiTokens.revokedAt.isNull() and (ApiTokens.id neq principal.tokenId)
        }.count { it.works(now) }
        endAccess(principal.userId, now, keepToken = principal.tokenId, keepDevice = device)
        SignedOutOthers(others)
    }

    /**
     * `POST /auth/password`: a new password for an account that has one,
     * given the current one, which a session token that leaked does not
     * know. 403 `wrong_password` (not 401, which clients read as signed
     * out), 409 `no_password` for an account that signs in only with Google
     * or Apple (it sets one by an emailed link, [forgotPassword]). Then, as
     * after a reset, every other way in ends; the caller stays signed in.
     */
    suspend fun changePassword(principal: TokenPrincipal, change: PasswordChange, device: String?) {
        if (change.newPassword.length !in MIN_PASSWORD..MAX_PASSWORD) {
            throw badRequest("The password must be $MIN_PASSWORD to $MAX_PASSWORD characters.", "weak_password")
        }
        val current = db.tx {
            lockUser(principal.userId)
            requireSession(principal, "Change the password from the app or the web.")
            Users.select(Users.passwordHash).where { Users.id eq principal.userId }.singleOrNull()?.get(Users.passwordHash)
        } ?: throw conflict("no_password", "This account signs in with Google or Apple. Choose a password with 'Forgot password' instead.")
        val hash = withContext(Dispatchers.Default) {
            if (!Passwords.verify(change.currentPassword, current)) throw forbidden("wrong_password", "That is not the current password.")
            Passwords.hash(change.newPassword)
        }
        db.tx {
            lockUser(principal.userId)
            requireSession(principal, "Change the password from the app or the web.")
            // Read again under the lock: a reset or another change in between wins, and this one is refused.
            val stored = Users.select(Users.passwordHash).where { Users.id eq principal.userId }.singleOrNull()?.get(Users.passwordHash)
            if (stored != current) throw forbidden("wrong_password", "That is not the current password.")
            Users.update({ Users.id eq principal.userId }) { it[passwordHash] = hash }
            // A reset link mailed before the change would otherwise still choose another password.
            EmailTokens.deleteWhere { (EmailTokens.userId eq principal.userId) and (EmailTokens.kind eq EmailTokens.KIND_RESET) }
            endAccess(principal.userId, clock(), keepToken = principal.tokenId, keepDevice = device)
        }
    }

    /**
     * 401 `unauthorized` when [principal]'s token is gone, revoked or expired;
     * 403 `session_required` unless it is a sign-in session (never an API, watch or OAuth token).
     * Callers hold [lockUser] for [principal.userId].
     */
    internal fun Transaction.requireSession(principal: TokenPrincipal, message: String) {
        val row = ApiTokens.selectAll().where {
            (ApiTokens.id eq principal.tokenId) and (ApiTokens.userId eq principal.userId)
        }.singleOrNull()
        val now = System.currentTimeMillis()
        if (row == null || row[ApiTokens.revokedAt] != null || !row.works(now)) {
            throw unauthorized("unauthorized", "This token was revoked. Sign in again.")
        }
        if (row[ApiTokens.name] != Tokens.SESSION_NAME) throw forbidden("session_required", message)
    }

    suspend fun exportTokens(userId: String): List<ExportTokenDto> = db.tx {
        ApiTokens.selectAll()
            .where { (ApiTokens.userId eq userId) and ApiTokens.revokedAt.isNull() }
            .orderBy(ApiTokens.createdAt, SortOrder.ASC)
            .map { ExportTokenDto(it[ApiTokens.name], it[ApiTokens.scope], it[ApiTokens.createdAt]) }
    }

    private fun Transaction.insertToken(userId: String, name: String, scope: String, now: Long): CreatedToken {
        val token = Tokens.generate()
        val tokenId = newId()
        ApiTokens.insert {
            it[id] = tokenId
            it[ApiTokens.userId] = userId
            it[ApiTokens.name] = name
            it[tokenHash] = Tokens.hash(token)
            it[ApiTokens.scope] = scope
            it[createdAt] = now
        }
        return CreatedToken(tokenId, name, scope, now, token)
    }

    private fun normalizeEmail(raw: String): String {
        val email = raw.trim().lowercase()
        if (email.length > 254 || !EMAIL_PATTERN.matches(email)) throw badRequest("That is not an email address.", "invalid_email")
        return email
    }

    private fun emailTaken() = conflict("email_taken", "An account with that email already exists. Log in instead.")
}

private data class EvictionMark(val seq: Long, val at: Long)

/** A resolved provider sign-in and the eviction sequence observed in the same transaction. */
data class ProviderSignIn(val user: UserDto, val evictionGen: Long)

/**
 * A password that was checked, and the hash it was checked against: what
 * [Accounts.requirePassword] compares with the account before anything is
 * issued on it.
 */
class PasswordProof(val user: UserDto, internal val hash: String)

/**
 * Whether `email_verified_at` proves the address: the link or Google, not
 * null (unconfirmed) and not 0 (an account from before verification, which
 * counts as confirmed for syncing but proves nothing; see V14).
 */
internal fun proven(emailVerifiedAt: Long?): Boolean = emailVerifiedAt != null && emailVerifiedAt > 0

/** The column that holds this provider's sub. */
private val IdProvider.column: Column<String?>
    get() = when (this) {
        IdProvider.GOOGLE -> Users.googleSub
        IdProvider.APPLE -> Users.appleSub
    }

/** The account is linked to Google or Apple, whose owner proved the address. */
fun ResultRow.providerLinked(): Boolean = this[Users.googleSub] != null || this[Users.appleSub] != null
