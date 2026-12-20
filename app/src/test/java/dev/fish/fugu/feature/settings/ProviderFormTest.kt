package dev.fish.fugu.feature.settings

import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.ChatGptAuth
import dev.fish.fugu.data.settings.ProviderKey
import dev.fish.fugu.data.settings.ProviderProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderFormTest {
    private fun form(vararg keys: String) = ProviderForm(
        id = "p",
        isNew = false,
        name = "Garden",
        baseUrl = "https://example.test/v1",
        keys = keys.mapIndexed { index, value -> ProviderKey("k$index", value) },
    )

    @Test
    fun `a new provider starts with one empty key field`() {
        val fresh = ProviderForm.of(null, "new-id") { "key-id" }

        assertTrue(fresh.isNew)
        assertEquals(listOf(ProviderKey("key-id", "")), fresh.keys)
        assertFalse(fresh.canAddKey)
    }

    @Test
    fun `a stored key becomes the single field of the form`() {
        val stored = ProviderProfile("p", "Garden", "https://example.test/v1", apiKey = "sk-old")

        val loaded = ProviderForm.of(stored, "unused") { "unused" }

        assertEquals(listOf(ProviderKey(ProviderProfile.legacyKeyId("p"), "sk-old")), loaded.keys)
        assertEquals("sk-old", loaded.primaryKey)
        assertTrue(loaded.extraKeys.isEmpty())
    }

    @Test
    fun `a stored pool keeps every key and its order`() {
        val stored = ProviderProfile(
            id = "p",
            name = "Garden",
            baseUrl = "https://example.test/v1",
            keys = listOf(ProviderKey("a", "one"), ProviderKey("b", "two")),
        )

        val loaded = ProviderForm.of(stored, "unused") { "unused" }

        assertEquals(listOf("one", "two"), loaded.keys.map { it.value })
        assertEquals(listOf(ProviderKey("b", "two")), loaded.extraKeys)
    }

    @Test
    fun `a spare key can only be added once the first one is filled`() {
        val empty = form("")
        assertFalse(empty.canAddKey)

        val filled = form("sk-first")
        assertTrue(filled.canAddKey)
        assertEquals(2, filled.addKey("k9").extraKeys.size + 1)
    }

    @Test
    fun `the pool stops at twenty keys and the add button disappears`() {
        val full = form(*(1..ProviderProfile.MAX_KEYS).map { "sk-$it" }.toTypedArray())
        assertFalse(full.canAddKey)
        assertEquals(ProviderProfile.MAX_KEYS, full.addKey("k99").keys.size)
    }

    @Test
    fun `blank keys are dropped on save and the first one stays the plain key`() {
        val saved = form("sk-first", "", "sk-third").toProfile()

        assertEquals(listOf("sk-first", "sk-third"), saved.keys.map { it.value })
        assertEquals("sk-first", saved.apiKey)
        assertEquals(listOf("sk-first", "sk-third"), saved.keyPool.map { it.value })
    }

    @Test
    fun `editing the first field leaves the spare keys untouched`() {
        val edited = form("sk-first", "sk-second").withPrimaryKey("sk-new")

        assertEquals(listOf("sk-new", "sk-second"), edited.keys.map { it.value })
        assertEquals(listOf("sk-second"), edited.extraKeys.map { it.value })
    }

    @Test
    fun `removing a spare key keeps the rest in order`() {
        val trimmed = form("sk-first", "sk-second", "sk-third").removeKey("k1")

        assertEquals(listOf("sk-first", "sk-third"), trimmed.keys.map { it.value })
    }

    @Test
    fun `a legacy profile without a key list still exposes its one key`() {
        val legacy = ProviderProfile("p", "Garden", "https://example.test/v1", apiKey = "sk-old")

        assertEquals(listOf("sk-old"), legacy.keyPool.map { it.value })
        assertEquals(ProviderProfile.legacyKeyId("p"), legacy.keyPool.single().id)
    }

    @Test
    fun `a migrated profile reads its pool, not the stale single field`() {
        val migrated = ProviderProfile(
            id = "p",
            name = "Garden",
            baseUrl = "https://example.test/v1",
            apiKey = "sk-first",
            keys = listOf(ProviderKey("a", "sk-first"), ProviderKey("b", "sk-second")),
        )

        assertEquals(listOf("sk-first", "sk-second"), migrated.keyPool.map { it.value })
    }

    @Test
    fun `a chatgpt subscription uses the responses format and needs a sign in`() {
        val auth = ChatGptAuth("access", "refresh", expiresAtMillis = 42L, accountId = "acc")
        val subscribed = ProviderForm(id = "p", isNew = true).withSubscription()

        assertEquals(ApiFormat.OPENAI_RESPONSES, subscribed.format)
        assertEquals(ChatGptAuth.BASE_URL, subscribed.baseUrl)
        assertEquals("ChatGPT", subscribed.name)
        assertFalse(subscribed.canSave)

        val signed = subscribed.signedIn(auth)
        assertTrue(signed.canSave)
        val profile = signed.toProfile()
        assertEquals(auth, profile.chatGptAuth)
        assertEquals(ApiFormat.OPENAI_RESPONSES, profile.format)
        assertTrue(profile.keyPool.isEmpty())

        val withKey = ProviderForm(id = "p", isNew = true, keys = listOf(ProviderKey("k", "sk-1"))).signedIn(auth)
        assertTrue(withKey.toProfile().keyPool.isEmpty())
    }

    @Test
    fun `leaving the subscription format drops the token`() {
        val auth = ChatGptAuth("access", "refresh", expiresAtMillis = 42L, accountId = "acc")
        val signed = ProviderForm(id = "p", isNew = false, name = "ChatGPT").signedIn(auth)

        val switched = signed.withFormat(ApiFormat.OPENAI)

        assertNull(switched.chatGptAuth)
        assertEquals(ApiFormat.OPENAI, switched.format)
        assertEquals(ApiFormat.OPENAI.defaultBaseUrl, switched.baseUrl)
        assertNull(switched.toProfile(auth).chatGptAuth)
    }
}
