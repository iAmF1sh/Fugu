package dev.fish.fugu.llm

import dev.fish.fugu.data.settings.ProviderKey
import java.util.concurrent.ConcurrentHashMap

/**
 * Remembers which keys of a provider are still worth trying, and in which order.
 *
 * A key is never swapped once the provider has accepted the request: a mid-stream switch would splice
 * two different replies together. Rotation also costs a prompt cache hit, because large providers tie
 * caching to the account, so the key that worked last is always tried first.
 *
 * The state is in memory only and dies with the process: after a restart every key deserves one more
 * chance, and a cooldown that outlived its own app would silence a key for no reason.
 */
class KeyPool(private val clock: () -> Long = System::currentTimeMillis) {
    enum class Verdict {
        /** The key is the reason for the failure, another key may work right now. */
        ROTATE,

        /** The failure says nothing about the key, so the reply retry should handle it unchanged. */
        STOP,
    }

    private val resting = ConcurrentHashMap<String, Long>()
    private val dead = ConcurrentHashMap.newKeySet<String>()
    private val preferred = ConcurrentHashMap<String, String>()

    /**
     * Keys to try, in order: the key that worked last, then the rest in their configured order.
     * A key the provider has just turned down is normally left out, so the pause it asked for is
     * not wasted. When every key is resting the soonest one is handed back anyway: the reply retry
     * comes back after a delay of its own, and by then that key may well answer.
     */
    fun rank(providerId: String, keys: List<ProviderKey>): List<ProviderKey> {
        val now = clock()
        val alive = keys.filterNot { isDead(it) }
        val ready = alive.filter { isUsable(it, now) }
        val candidates = if (ready.isNotEmpty()) ready else alive.sortedBy { restUntil(it) ?: 0 }
        val favourite = preferred[providerId]
        val head = candidates.filter { signature(it) == favourite }
        return head + candidates.filterNot { it in head }
    }

    /** Starts a new attempt: anything recorded for [key] before is stale. */
    fun noteSuccess(providerId: String, key: ProviderKey) {
        preferred[providerId] = signature(key)
        resting.remove(signature(key))
        dead.remove(signature(key))
    }

    /** Classifies [failure] for [key] and remembers the outcome. */
    fun record(providerId: String, key: ProviderKey, failure: Throwable): Verdict {
        val http = failure as? ProviderException.Http ?: return Verdict.STOP
        return when (http.code) {
            UNAUTHORIZED, FORBIDDEN -> {
                dead += signature(key)
                Verdict.ROTATE
            }
            TOO_MANY_REQUESTS, PAYMENT_REQUIRED -> {
                resting[signature(key)] = clock() + (http.retryAfterMs ?: restMsFor(http))
                Verdict.ROTATE
            }
            else -> Verdict.STOP
        }
    }

    fun isUsable(key: ProviderKey, now: Long = clock()): Boolean =
        signature(key) !in dead && (restUntil(key) ?: 0) <= now

    fun restUntil(key: ProviderKey): Long? = resting[signature(key)]

    fun isDead(key: ProviderKey): Boolean = signature(key) in dead

    /**
     * A verdict belongs to the value as much as to the entry: rewriting a key in the editor must give
     * it a clean slate, which an id alone would not do.
     */
    private fun signature(key: ProviderKey) = "${key.id}:${key.value.hashCode()}"

    private companion object {
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val PAYMENT_REQUIRED = 402
        const val TOO_MANY_REQUESTS = 429

        /** A plain rate limit is usually per minute, so a short pause is enough. */
        const val RATE_LIMIT_REST_MS = 60_000L

        /** A spent quota is only refreshed with the billing window, which we cannot see. */
        const val QUOTA_REST_MS = 3_600_000L

        val QUOTA_MARKERS = listOf("quota", "billing", "credit", "insufficient", "payment", "balance")

        fun restMsFor(http: ProviderException.Http): Long =
            if (QUOTA_MARKERS.any { http.message.orEmpty().contains(it, ignoreCase = true) }) QUOTA_REST_MS else RATE_LIMIT_REST_MS
    }
}
