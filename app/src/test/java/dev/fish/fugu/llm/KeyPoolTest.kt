package dev.fish.fugu.llm

import dev.fish.fugu.data.settings.ProviderKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPoolTest {
    private var now = 1_000_000L
    private val pool = KeyPool { now }

    private val first = ProviderKey("k1", "one")
    private val second = ProviderKey("k2", "two")
    private val third = ProviderKey("k3", "three")

    private fun http(code: Int, message: String = "HTTP $code", retryAfterMs: Long? = null) =
        ProviderException.Http(code, message, retryAfterMs)

    @Test
    fun `a key killed by the provider is dropped and the next one is tried`() {
        assertEquals(KeyPool.Verdict.ROTATE, pool.record("p", first, http(401)))

        assertTrue(pool.isDead(first))
        assertEquals(listOf(second, third), pool.rank("p", listOf(first, second, third)))
    }

    @Test
    fun `a forbidden key is dead too, but a server error leaves the pool alone`() {
        assertEquals(KeyPool.Verdict.ROTATE, pool.record("p", first, http(403)))
        assertEquals(KeyPool.Verdict.STOP, pool.record("p", second, http(500)))

        assertTrue(pool.isDead(first))
        assertFalse(pool.isDead(second))
        assertEquals(listOf(second, third), pool.rank("p", listOf(first, second, third)))
    }

    @Test
    fun `a rate limited key rests for the retry-after the provider asked for`() {
        assertEquals(KeyPool.Verdict.ROTATE, pool.record("p", first, http(429, retryAfterMs = 5_000)))

        assertEquals(listOf(second, third), pool.rank("p", listOf(first, second, third)))

        now += 5_000
        assertEquals(listOf(first, second, third), pool.rank("p", listOf(first, second, third)))
    }

    @Test
    fun `a plain rate limit rests a minute and a spent quota rests an hour`() {
        pool.record("p", first, http(429))
        pool.record("p", second, http(402, "insufficient quota"))

        assertEquals(now + 60_000, pool.restUntil(first))
        assertEquals(now + 3_600_000, pool.restUntil(second))
    }

    @Test
    fun `a key that works again is trusted before the others, to keep the prompt cache warm`() {
        pool.record("p", first, http(401))
        pool.noteSuccess("p", second)

        assertEquals(listOf(second, third), pool.rank("p", listOf(first, second, third)))

        pool.noteSuccess("p", third)
        assertEquals(listOf(third, second), pool.rank("p", listOf(first, second, third)))
    }

    @Test
    fun `a success clears an earlier verdict, so a key is never condemned forever`() {
        pool.record("p", first, http(401))
        pool.noteSuccess("p", first)

        assertFalse(pool.isDead(first))
        assertEquals(listOf(first, second), pool.rank("p", listOf(first, second)))
    }

    @Test
    fun `when every key is resting the one that comes back soonest is handed back`() {
        pool.record("p", first, http(429, retryAfterMs = 60_000))
        pool.record("p", second, http(429, retryAfterMs = 5_000))
        pool.record("p", third, http(429, retryAfterMs = 30_000))

        assertEquals(listOf(second, third, first), pool.rank("p", listOf(first, second, third)))
    }

    @Test
    fun `a dead key stays out even when every other key is resting`() {
        pool.record("p", first, http(401))
        pool.record("p", second, http(429))

        assertEquals(listOf(second), pool.rank("p", listOf(first, second)))
    }

    @Test
    fun `rewriting a key under the same id gives it a clean slate`() {
        pool.record("p", first, http(401))
        val rewritten = ProviderKey(first.id, "a new value")

        assertFalse(pool.isDead(rewritten))
        assertEquals(listOf(rewritten, second), pool.rank("p", listOf(rewritten, second)))
    }

    @Test
    fun `errors that say nothing about the key are left to the reply retry`() {
        listOf(400, 404, 408, 422, 500, 503).forEach { code ->
            assertEquals("HTTP $code", KeyPool.Verdict.STOP, pool.record("p", first, http(code)))
        }
        assertEquals(KeyPool.Verdict.STOP, pool.record("p", first, ProviderException.MalformedResponse("bad json")))
        assertTrue(pool.rank("p", listOf(first, second)).containsAll(listOf(first, second)))
    }
}