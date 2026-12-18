package io.github.kanylbullen.tung.server.push

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.io.Closeable
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** How long a single DNS lookup in [EndpointGuard.check] may block before failing closed. */
val DNS_LOOKUP_TIMEOUT: Duration = Duration.ofSeconds(3)

/** Total concurrent DNS lookups across all endpoints, isolated off Dispatchers.IO. */
const val MAX_CONCURRENT_DNS_LOOKUPS = 8

/** Concurrent DNS lookups one account may hold in flight at once. */
const val MAX_DNS_LOOKUPS_PER_OWNER = 2

private const val INTERNAL_REFUSAL =
    "the endpoint's host is a private, loopback or link-local address " +
        "(a distributor on the LAN needs TUNG_PUSH_ALLOW_PRIVATE=true on this server)"

private const val BUSY_REFUSAL = "too many endpoint lookups are already in progress; try again shortly"

/** Turns a host name into its addresses. The system's DNS in production; tests hand in a table. */
fun interface HostResolver {
    /** Every address [host] resolves to; throws [UnknownHostException] when it resolves to none. */
    fun resolve(host: String): List<InetAddress>

    companion object {
        val SYSTEM = HostResolver { host -> InetAddress.getAllByName(host).toList() }
    }
}

/**
 * Keeps the server from being made to POST to places it should not reach
 * (SSRF): a UnifiedPush endpoint is a URL a user hands in, and the server
 * calls it. Checked when an endpoint is registered **and** before every
 * send, because a name can resolve elsewhere later.
 *
 * By default an endpoint must be `https://`, and its host (an IP literal, or
 * every address its name resolves to) must not be loopback, unspecified,
 * link-local (including the cloud metadata address 169.254.169.254),
 * private (10/8, 172.16/12, 192.168/16, fc00::/7, the old fec0::/10),
 * carrier-grade NAT (100.64/10), 0/8, broadcast or multicast.
 * [allowPrivate] (`TUNG_PUSH_ALLOW_PRIVATE=true`, a self-hoster whose
 * distributor is on the LAN) lifts both rules.
 *
 * What it cannot stop: a name that resolves to a public address here and to
 * a private one a moment later, when the HTTP client resolves it again
 * (DNS rebinding between the check and the connect). The send-time check
 * narrows that window to milliseconds; redirects are never followed.
 */
class EndpointGuard(
    private val allowPrivate: Boolean = false,
    private val resolver: HostResolver = HostResolver.SYSTEM,
    private val lookupTimeout: Duration = DNS_LOOKUP_TIMEOUT,
    private val maxConcurrentLookups: Int = MAX_CONCURRENT_DNS_LOOKUPS,
    private val maxLookupsPerOwner: Int = MAX_DNS_LOOKUPS_PER_OWNER,
) : Closeable {
    private sealed interface Precheck {
        data class Refused(val reason: String) : Precheck
        data object Allowed : Precheck
        data class NeedsResolve(val host: String) : Precheck
    }

    private val threadCounter = AtomicInteger()
    private val inFlightByOwner = ConcurrentHashMap<String, Int>()
    private val dnsPoolLazy = lazy {
        ThreadPoolExecutor(
            maxConcurrentLookups,
            maxConcurrentLookups,
            30L,
            TimeUnit.SECONDS,
            SynchronousQueue(),
        ) { runnable ->
            Thread(runnable, "tung-push-dns-${threadCounter.incrementAndGet()}").apply {
                isDaemon = true
            }
        }.apply {
            allowCoreThreadTimeOut(true)
        }
    }
    private val dnsPool: ThreadPoolExecutor get() = dnsPoolLazy.value

    /** Null when the server may POST to [endpoint], else why not, without the endpoint itself (it is a capability). */
    fun refusal(endpoint: String): String? = when (val pre = precheck(endpoint)) {
        is Precheck.Refused -> pre.reason
        Precheck.Allowed -> null
        is Precheck.NeedsResolve -> {
            val addresses = try {
                resolver.resolve(pre.host)
            } catch (_: UnknownHostException) {
                return "the endpoint's host does not resolve"
            }
            addressRefusal(addresses)
        }
    }

    /**
     * Bounded async equivalent of [refusal] for server request/send paths:
     * runs blocking DNS resolution on a dedicated daemon pool off `Dispatchers.IO`,
     * caps per-owner and global concurrency, and fails closed past [lookupTimeout].
     */
    suspend fun check(endpoint: String, ownerKey: String? = null): String? = when (val pre = precheck(endpoint)) {
        is Precheck.Refused -> pre.reason
        Precheck.Allowed -> null
        is Precheck.NeedsResolve -> resolveBounded(pre.host, ownerKey)
    }

    override fun close() {
        if (dnsPoolLazy.isInitialized()) dnsPool.shutdownNow()
    }

    private fun precheck(endpoint: String): Precheck {
        val uri = runCatching { URI(endpoint) }.getOrNull() ?: return Precheck.Refused("the endpoint is not a URL")
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.removePrefix("[")?.removeSuffix("]") ?: return Precheck.Refused("the endpoint has no host")
        if (allowPrivate) {
            return if (scheme == "https" || scheme == "http") Precheck.Allowed
            else Precheck.Refused("the endpoint must be an http(s) URL")
        }
        if (scheme != "https") {
            return Precheck.Refused("the endpoint must use https:// (plain http:// needs TUNG_PUSH_ALLOW_PRIVATE=true on this server)")
        }
        ipLiteral(host)?.let { addr ->
            return if (isInternal(addr)) Precheck.Refused(INTERNAL_REFUSAL) else Precheck.Allowed
        }
        return Precheck.NeedsResolve(host)
    }

    private fun addressRefusal(addresses: List<InetAddress>): String? {
        if (addresses.isEmpty()) return "the endpoint's host does not resolve"
        if (addresses.any(::isInternal)) return INTERNAL_REFUSAL
        return null
    }

    private suspend fun resolveBounded(host: String, ownerKey: String?): String? {
        if (ownerKey != null && !tryAcquireOwner(ownerKey)) return BUSY_REFUSAL
        val deferred = CompletableDeferred<Result<List<InetAddress>>>()
        val task = try {
            dnsPool.submit {
                try {
                    deferred.complete(runCatching { resolver.resolve(host) })
                } finally {
                    // Release only when the blocking worker exits so timed-out native lookups still count against limits.
                    if (ownerKey != null) releaseOwner(ownerKey)
                }
            }
        } catch (_: RejectedExecutionException) {
            if (ownerKey != null) releaseOwner(ownerKey)
            return BUSY_REFUSAL
        }
        val resolved = try {
            withTimeoutOrNull(lookupTimeout.toMillis().coerceAtLeast(1L)) { deferred.await() }
        } catch (e: CancellationException) {
            task.cancel(true)
            throw e
        }
        if (resolved == null) {
            task.cancel(true)
            return "the endpoint's host took too long to resolve"
        }
        val addresses = resolved.getOrElse { error ->
            return if (error is UnknownHostException) "the endpoint's host does not resolve"
            else "the endpoint's host could not be resolved"
        }
        return addressRefusal(addresses)
    }

    private fun tryAcquireOwner(ownerKey: String): Boolean {
        var acquired = false
        inFlightByOwner.compute(ownerKey) { _, current ->
            val count = current ?: 0
            if (count < maxLookupsPerOwner) {
                acquired = true
                count + 1
            } else {
                current
            }
        }
        return acquired
    }

    private fun releaseOwner(ownerKey: String) {
        inFlightByOwner.computeIfPresent(ownerKey) { _, current ->
            if (current <= 1) null else current - 1
        }
    }
}

/** [host] as an address when it is an IPv4 or IPv6 literal, without any DNS lookup; else null. */
internal fun ipLiteral(host: String): InetAddress? {
    val looksLiteral = host.contains(':') || host.matches(Regex("""[0-9.]+"""))
    if (!looksLiteral) return null
    // getByName does no lookup for a literal; a malformed one throws, and is refused as unresolvable.
    return runCatching { InetAddress.getByName(host) }.getOrNull()
}

/** An address the server must not be made to call: anything that is not plainly on the public internet. */
fun isInternal(address: InetAddress): Boolean {
    val v4 = when (address) {
        is Inet4Address -> address
        // ::a.b.c.d (IPv4-compatible); ::ffff:a.b.c.d already comes back from getByName as an Inet4Address.
        is Inet6Address -> if (address.isIPv4CompatibleAddress) {
            InetAddress.getByAddress(address.address.copyOfRange(12, 16)) as Inet4Address
        } else {
            null
        }
        else -> null
    }
    if (v4 != null) return isInternalV4(v4.address)
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress
    ) {
        return true
    }
    val first = address.address[0].toInt() and 0xff
    return first and 0xfe == 0xfc // fc00::/7, unique local
}

private fun isInternalV4(bytes: ByteArray): Boolean {
    val a = bytes[0].toInt() and 0xff
    val b = bytes[1].toInt() and 0xff
    return a == 0 || // 0.0.0.0/8, "this network"
        a == 10 || // 10/8
        a == 127 || // loopback
        (a == 100 && b in 64..127) || // 100.64/10, carrier-grade NAT
        (a == 169 && b == 254) || // link-local, with the cloud metadata address 169.254.169.254
        (a == 172 && b in 16..31) || // 172.16/12
        (a == 192 && b == 168) || // 192.168/16
        a >= 224 // multicast 224/4, reserved 240/4 and broadcast
}
