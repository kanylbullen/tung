package io.github.kanylbullen.tung.core.sync

/**
 * Where sync stands on one device: the server [cursor] of the last applied
 * response (0 before the first sync), when the last sync succeeded (epoch
 * millis, null if never), and the last failure, a [SyncFailure] key, or null
 * after a success.
 */
data class SyncState(
    val cursor: Long = 0,
    val lastSyncAt: Long? = null,
    val lastError: String? = null,
)

/** Why a sync failed, by a stable key the app stores and turns into words. */
enum class SyncFailure(val key: String) {
    /** No connection, a timeout, or a connection refused. Retried. */
    NETWORK("network"),

    /** The server answered 5xx. Retried. */
    SERVER("server"),

    /** The server answered 401: the token is no longer valid. The device is signed out. */
    SIGNED_OUT("signed_out"),

    /** The server refused the request with another 4xx. Not retried until something changes. */
    REJECTED("rejected"),

    /**
     * 403 `email_not_verified`: the account has not opened the link in its
     * confirmation email yet. Not retried; the next sync after the link is
     * opened goes through.
     */
    EMAIL_NOT_VERIFIED("email_not_verified"),

    /** 403 `e2ee_required`: the account is encrypted and the client has no key yet. */
    E2EE_REQUIRED("e2ee_required"),

    /** 403 `e2ee_wrong_key`: the key id changed; the client must use the new recovery key. */
    E2EE_WRONG_KEY("e2ee_wrong_key"),

    /** 403 `e2ee_migrating`: encryption is being turned on, off or changed. Retried later. */
    E2EE_MIGRATING("e2ee_migrating"),

    /** An encrypted response failed to decrypt or validate. Not retried; the cursor is kept. */
    E2EE_INVALID("e2ee_invalid"),
    ;

    companion object {
        fun fromKey(key: String?): SyncFailure? = entries.firstOrNull { it.key == key }
    }
}
