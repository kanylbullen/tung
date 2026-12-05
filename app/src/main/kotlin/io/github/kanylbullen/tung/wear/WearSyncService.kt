package io.github.kanylbullen.tung.wear

import android.util.Log
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import io.github.kanylbullen.tung.TungApp
import io.github.kanylbullen.tung.core.sync.SyncResult
import io.github.kanylbullen.tung.core.wear.WatchProtocol
import io.github.kanylbullen.tung.sync.SyncAccount
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Receives the watch's messages. The system starts it (and the app's process,
 * if needed) when a message arrives at [WatchProtocol.COMMAND_PATH] or
 * [WatchProtocol.SYNC_PATH], whether or not the app is open.
 *
 * The callback runs on one background thread for every message, and the
 * service may be stopped as soon as it returns: a command is done before
 * returning, under a timeout, and a sync is waited for only briefly.
 */
class WearSyncService : WearableListenerService() {

    override fun onMessageReceived(event: MessageEvent) {
        when (event.path) {
            WatchProtocol.COMMAND_PATH -> command(event)
            WatchProtocol.SYNC_PATH -> syncForWatch()
        }
    }

    private fun command(event: MessageEvent) {
        val app = application as TungApp
        val publisher = app.wearPublisher
        publisher.start()
        val text = event.data.toString(Charsets.UTF_8)
        val done = runBlocking {
            withTimeoutOrNull(TIMEOUT_MILLIS) {
                app.wearCommands.handle(text)
                publisher.publishNow()
            }
        }
        if (done == null) Log.w(TAG, "A watch command timed out")
    }

    /** A standalone watch's changes have reached the server (issue #249): fetch them now. */
    private fun syncForWatch() {
        val container = (application as TungApp).container
        runBlocking { syncForWatch(container.syncAccount, container.appScope, SYNC_WAIT_MILLIS) }
    }

    private companion object {
        const val TAG = "WearSyncService"
        const val TIMEOUT_MILLIS = 10_000L

        /**
         * How long the callback thread waits for the nudge's sync. Short, because the same thread
         * delivers a companion watch's commands (issue #256); a sync that needs longer goes on
         * without it.
         */
        const val SYNC_WAIT_MILLIS = 3_000L
    }
}

/**
 * What the phone does with a standalone watch's "sync now": nothing when
 * signed out; else one sync started at once on [scope], rather than a
 * WorkManager job that Doze or the app's standby bucket may hold back for
 * minutes. The caller waits at most [waitMillis] for it, while the system
 * keeps the service (and so the process) running for the message. A sync that
 * needs longer carries on in [scope], and since the process may stop under
 * it, WorkManager gets one too; so does a sync that failed, to be retried
 * with a network. The workout screen and the ongoing notification follow
 * Room, so a finish the sync brings ends both.
 *
 * @return the sync's result; null when signed out or not done within [waitMillis].
 */
internal suspend fun syncForWatch(account: SyncAccount, scope: CoroutineScope, waitMillis: Long): SyncResult? {
    if (!account.isSignedIn()) return null
    val sync = scope.async { account.syncNow() }
    val result = withTimeoutOrNull(waitMillis) { sync.await() }
    if (result !is SyncResult.Success && result != SyncResult.NotSignedIn) account.enqueueSync()
    return result
}
