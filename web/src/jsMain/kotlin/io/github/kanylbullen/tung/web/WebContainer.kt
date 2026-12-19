package io.github.kanylbullen.tung.web

import io.github.kanylbullen.tung.web.i18n.Swedish
import io.github.kanylbullen.tung.core.CoreCatalog
import io.github.kanylbullen.tung.core.ExtendedCatalog
import io.github.kanylbullen.tung.core.StartedBy
import io.github.kanylbullen.tung.core.WeightUnit
import io.github.kanylbullen.tung.web.ui.volumeText
import io.github.kanylbullen.tung.web.ui.weightText
import io.github.kanylbullen.tung.core.command.Command
import io.github.kanylbullen.tung.core.command.CommandExecutor
import io.github.kanylbullen.tung.core.command.CommandHandler
import io.github.kanylbullen.tung.core.command.CommandResult
import io.github.kanylbullen.tung.core.sync.SyncFailure
import io.github.kanylbullen.tung.web.admin.WebAdmin
import io.github.kanylbullen.tung.web.ai.WebAi
import io.github.kanylbullen.tung.web.ai.WebAiSettings
import io.github.kanylbullen.tung.web.catalog.WebCatalogue
import io.github.kanylbullen.tung.web.feedback.WebFeedback
import io.github.kanylbullen.tung.web.i18n.Strings
import io.github.kanylbullen.tung.web.importing.WebImporter
import io.github.kanylbullen.tung.web.settings.WebPreferences
import io.github.kanylbullen.tung.web.store.IndexedDbStore
import io.github.kanylbullen.tung.web.store.TungStore
import io.github.kanylbullen.tung.web.store.WebCommandStore
import io.github.kanylbullen.tung.web.store.WebExerciseResolver
import io.github.kanylbullen.tung.web.store.Write
import io.github.kanylbullen.tung.web.sync.AuthResult
import io.github.kanylbullen.tung.web.sync.ChangePasswordResult
import io.github.kanylbullen.tung.web.sync.DeleteAccountResult
import io.github.kanylbullen.tung.web.sync.SignOutOthersResult
import io.github.kanylbullen.tung.web.sync.ForgotResult
import io.github.kanylbullen.tung.web.sync.ResendResult
import io.github.kanylbullen.tung.web.sync.PeriodicSync
import io.github.kanylbullen.tung.web.sync.WebAuth
import io.github.kanylbullen.tung.web.sync.WebSettings
import io.github.kanylbullen.tung.web.sync.WebSync
import io.github.kanylbullen.tung.core.sync.OtherAccountChoice
import io.github.kanylbullen.tung.web.sync.WebSignIn
import kotlin.js.Date
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import io.github.kanylbullen.tung.core.sync.DEFAULT_SERVER_URL

/**
 * The server to offer: the page's own origin when a tung-server serves the
 * app (under `/app/`, `SiteRoutes.kt`), so a self-hosted instance signs in
 * to itself, else core's [DEFAULT_SERVER_URL] (GitHub Pages, a dev server).
 */
fun defaultServerUrl(): String =
    if (window.location.pathname.startsWith("/app/")) window.location.origin else DEFAULT_SERVER_URL

/**
 * The web's `TungContainer`: the store, IndexedDB, the settings, sign-in and
 * sync, built once by `main` and handed to the screens. [start] opens the
 * database and reads everything into memory; until then [phase] is
 * [Phase.Loading].
 */
class WebContainer(
    val strings: Strings,
    /** The browser's locale tag, for dates and numbers. */
    val locale: String,
    private val scope: CoroutineScope,
) {
    sealed interface Phase {
        data object Loading : Phase
        data object Ready : Phase
        data class Failed(val message: String) : Phase
    }

    val store = TungStore()
    val auth = WebAuth()

    /** The server-admin reads, for Settings → Server admin. */
    val admin = WebAdmin()

    /** Feedback with screenshots, from Settings → Send feedback. */
    val feedback = WebFeedback()

    /** The browser's own settings: the default rest and "My equipment". */
    val preferences = WebPreferences()

    /** The unit weights are shown in (display only; everything stored is kilos). */
    val weightUnit: WeightUnit get() = preferences.weightUnit.value

    /** "kg" or "lb". */
    val unitSymbol: String get() = weightUnit.key

    /** A weight as written in the shown unit. */
    fun weight(kg: Double): String = weightText(kg, locale, weightUnit)

    /** A volume in whole shown units. */
    fun volume(kg: Double): String = volumeText(kg, locale, weightUnit)

    private val _phase = MutableStateFlow<Phase>(Phase.Loading)
    val phase: StateFlow<Phase> = _phase.asStateFlow()

    lateinit var db: IndexedDbStore
        private set
    lateinit var settings: WebSettings
        private set
    lateinit var sync: WebSync
        private set

    /** Whose data is in this browser, and the question when another account signs in (issue #152). */
    lateinit var signIns: WebSignIn
        private set

    /** The assistant's settings and key in localStorage; the key is forgotten on sign-out. */
    val aiSettings = WebAiSettings()

    /**
     * Every change to training data, core's [CommandExecutor] over the
     * browser's store ([WebCommandStore]), as on the phone and the server;
     * a `Done` asks for a sync.
     */
    lateinit var commands: CommandHandler
        private set

    /** The exercises by name and reference, the commands' and the import's resolver. */
    lateinit var resolver: WebExerciseResolver
        private set

    /** The assistant with the user's own key (CLAUDE.md, "In-app AI (BYOK)"). */
    lateinit var ai: WebAi
        private set

    /** The import's one bulk write (CLAUDE.md, "Import"). */
    lateinit var importer: WebImporter
        private set

    /** The core catalogue's names by key and language, for the exercise names on screen. */
    var catalogueNames: Map<String, Map<String, String>> = emptyMap()
        private set

    private val _catalogue = MutableStateFlow(WebCatalogue.EMPTY)

    /** Both catalogue files, for muscles and exercise pages; the extended one arrives after start. */
    val catalogue: StateFlow<WebCatalogue> = _catalogue.asStateFlow()

    /** Opens IndexedDB, loads the log, seeds the catalogue and, when signed in, starts a sync. */
    suspend fun start() {
        try {
            db = IndexedDbStore.open()
            settings = WebSettings(db).also { it.load() }
            db.loadInto(store)
            sync = WebSync(store, db, settings)
            signIns = WebSignIn(store, db, settings, revoke = { url, token -> auth.signOut(url, token) })
            resolver = WebExerciseResolver(store, { catalogueNames }) { _catalogue.value.extended }
            importer = WebImporter(store, persist = { db.write(it) }, extended = { _catalogue.value.extended }, clock = { Date.now().toLong() })
            val executor = CommandExecutor(
                WebCommandStore(store, persist = { db.write(it) }, clock = { Date.now().toLong() }),
                resolver,
                startedBy = StartedBy.WEB,
            )
            ai = WebAi(
                store, aiSettings, resolver,
                catalogueKeys = { catalogueNames.keys },
                commands = object : CommandHandler {
                    override suspend fun execute(command: Command): CommandResult = commands.execute(command)
                },
                now = { Date.now().toLong() },
                zone = { TimeZone.currentSystemDefault() },
                equipment = { preferences.equipment.value },
            )
            commands = object : CommandHandler {
                override suspend fun execute(command: Command): CommandResult =
                    executor.execute(command).also { if (it is CommandResult.Done) syncInBackground() }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            console.error("Tung could not start", e)
            _phase.value = Phase.Failed(e.message ?: e.toString())
            return
        }
        // The catalogue is a resource the service worker caches; should it
        // still be missing (its cache evicted, no network), the log already
        // loaded is shown with the stored English names and the seed waits
        // for the next start.
        try {
            val catalogue = CoreCatalog.parse(window.fetch("catalog/core.json").await().text().await())
            catalogueNames = catalogue.associate { it.key to it.name }
            _catalogue.value = WebCatalogue(catalogue, emptyList())
            val journal = ArrayList<Write>()
            store.seedCatalogue(catalogue, journal)
            db.write(journal)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            console.warn("The catalogue could not be read; exercise names are the stored ones", e)
        }
        store.bump()
        _phase.value = Phase.Ready
        if (settings.account.value != null) syncInBackground()
        scope.launch { loadExtendedCatalogue() }
        // The phone syncs when it comes to the foreground; the browser when
        // the page is shown again or the connection comes back.
        window.addEventListener("online", { syncInBackground() })
        // A sign-in still waiting for the question's answer: its token is revoked as the page goes.
        window.addEventListener("pagehide", { scope.launch { signIns.abandon() } })
        window.addEventListener("visibilitychange", { if (window.document.asDynamic().visibilityState == "visible") syncInBackground() })
        // And every few minutes while it stays open and shown: a page gets no push.
        PeriodicSync(
            isVisible = { window.document.asDynamic().visibilityState == "visible" },
            isSignedIn = { settings.account.value != null },
            sync = { sync.syncOnce() },
        ).start(scope)
    }

    /**
     * The extended catalogue (~600 exercises, 110 kB compressed), read after
     * the log is on screen. Without it the muscles of the extended entries
     * already picked are unknown and their sets count as uncounted.
     */
    private suspend fun loadExtendedCatalogue() {
        try {
            val extended = ExtendedCatalog.parse(window.fetch("catalog/extended.json").await().text().await())
            _catalogue.value = WebCatalogue(_catalogue.value.core, extended)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            console.warn("The extended catalogue could not be read", e)
        }
    }

    /** Signs in and, on success, pulls the account's log. */
    suspend fun signIn(serverUrl: String, email: String, password: String): AuthResult =
        signedIn(serverUrl, auth.signIn(serverUrl, email, password))

    /** Creates an account and, on success, signs in as [signIn] does; the welcome email is in the app's language. */
    suspend fun register(serverUrl: String, email: String, password: String): AuthResult =
        signedIn(serverUrl, auth.register(serverUrl, email, password, languageTag()))

    /** Signs in with Google's ID token for [serverUrl]'s client and, on success, pulls the account's log. */
    suspend fun signInWithGoogle(serverUrl: String, idToken: String, nonce: String): AuthResult =
        signedIn(serverUrl, auth.signInWithGoogle(serverUrl, idToken, nonce, languageTag()))

    /** Signs in with Apple's ID token for [serverUrl]'s Services ID and, on success, pulls the account's log. */
    suspend fun signInWithApple(serverUrl: String, idToken: String): AuthResult =
        signedIn(serverUrl, auth.signInWithApple(serverUrl, idToken, languageTag()))

    /** The app's language for the server's welcome email: `sv` or `en`. */
    private fun languageTag(): String = if (strings === Swedish) "sv" else "en"

    /**
     * The server accepted the sign-in: stored, unless this browser holds
     * another account's data, when [WebSignIn.pending] asks first and
     * [resolveOtherAccountData] answers (issue #152).
     */
    private suspend fun signedIn(serverUrl: String, result: AuthResult): AuthResult {
        if (result is AuthResult.Success && signIns.accept(serverUrl, result)) syncInBackground()
        return result
    }

    /** "Delete them", "Add them to <email>", or null: the question dismissed, nothing changes and nobody is signed in. */
    suspend fun resolveOtherAccountData(choice: OtherAccountChoice?) {
        if (signIns.resolve(choice)) syncInBackground()
    }

    /**
     * Forgets the token here and on the server, and the assistant's API key
     * in localStorage (the next person at this browser must not spend it);
     * the log stays in this browser, as on the phone, and a different
     * account signing in next is asked about it first.
     */
    suspend fun signOut() {
        val account = settings.account.value
        val token = settings.token
        settings.signedOut(failure = null)
        aiSettings.removeKey()
        if (account != null && token != null) auth.signOut(account.serverUrl, token)
    }

    /** "Forgot password?": a reset link mailed to [email] at [serverUrl], in the app's language. */
    suspend fun forgotPassword(serverUrl: String, email: String): ForgotResult =
        auth.forgotPassword(serverUrl, email, languageTag())

    /** A new link to confirm the account's email, in the app's language. */
    suspend fun resendConfirmation(): ResendResult {
        val account = settings.account.value ?: return ResendResult.FAILED
        val token = settings.token ?: return ResendResult.FAILED
        return auth.resendConfirmation(account.serverUrl, token, languageTag())
    }

    /**
     * "Sign out other devices": every other token of the account stops
     * working; this browser stays signed in and nothing local changes. A 401
     * signs out as a sync's does.
     */
    suspend fun signOutOthers(): SignOutOthersResult {
        val account = settings.account.value ?: return SignOutOthersResult.SignedOut
        val token = settings.token ?: return SignOutOthersResult.SignedOut
        val result = auth.signOutOthers(account.serverUrl, token, settings.deviceId())
        if (result == SignOutOthersResult.SignedOut) settings.signedOut(SyncFailure.SIGNED_OUT)
        return result
    }

    /**
     * "Change password": the server changes it given the current one and
     * signs every other device out; this browser stays. Only a 401 signs out
     * here, never a wrong current password.
     */
    suspend fun changePassword(current: String, new: String): ChangePasswordResult {
        val account = settings.account.value ?: return ChangePasswordResult.SIGNED_OUT
        val token = settings.token ?: return ChangePasswordResult.SIGNED_OUT
        val result = auth.changePassword(account.serverUrl, token, settings.deviceId(), current, new)
        if (result == ChangePasswordResult.SIGNED_OUT) settings.signedOut(SyncFailure.SIGNED_OUT)
        return result
    }

    /**
     * Deletes the account on the server (`DELETE /api/v1/me`, [email] typed
     * again), then forgets the token as [signOut] does, without the server
     * call: the token went with the account. The log stays in this browser.
     */
    suspend fun deleteAccount(email: String): DeleteAccountResult {
        val account = settings.account.value ?: return DeleteAccountResult.SIGNED_OUT
        val token = settings.token ?: return DeleteAccountResult.SIGNED_OUT
        val result = auth.deleteAccount(account.serverUrl, token, email)
        when (result) {
            DeleteAccountResult.DELETED -> {
                accountDeleted = true
                settings.signedOut(failure = null)
                aiSettings.removeKey()
            }
            DeleteAccountResult.SIGNED_OUT -> settings.signedOut(SyncFailure.SIGNED_OUT)
            else -> Unit
        }
        return result
    }

    /** The account was just deleted here: the sign-in screen says so once. */
    var accountDeleted: Boolean = false

    /** A sync that nobody waits for; its outcome shows on the status line. */
    fun syncInBackground() {
        if (settings.account.value == null) return
        scope.launch { sync.syncOnce() }
    }

    /** The sign-in screen's hint after a 401 signed the browser out. */
    val signedOutByServer: Boolean
        get() = settings.syncState.value.lastError == SyncFailure.SIGNED_OUT.key && settings.account.value == null
}
