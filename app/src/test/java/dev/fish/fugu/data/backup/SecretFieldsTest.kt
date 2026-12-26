package dev.fish.fugu.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SecretFieldsTest {
    private val providers = """[{"id":"a","name":"One","apiKey":"sk-one","extraHeaders":[{"name":"X-Api-Key","value":"h1"},{"name":"Accept","value":"json"}]},{"id":"b","name":"Two","apiKey":"sk-two"}]"""

    @Test
    fun stripBlanksKeysAndSecretHeadersOnly() {
        val stripped = SecretFields.strip(providers)
        assertFalse("sk-one" in stripped)
        assertFalse("sk-two" in stripped)
        assertFalse("h1" in stripped)
        assertEquals(true, "json" in stripped && "One" in stripped)
    }

    @Test
    fun fillRestoresCurrentSecretsById() {
        val stripped = SecretFields.strip(providers)
        val current = providers.replace("sk-one", "sk-new").replace("h1", "h2")
        val filled = SecretFields.fill(stripped, current)
        assertEquals(true, "sk-new" in filled && "sk-two" in filled && "h2" in filled)
    }

    @Test
    fun plainValuesPassThrough() {
        assertEquals("6f1c-uuid", SecretFields.strip("6f1c-uuid"))
        assertEquals("true", SecretFields.fill("true", null))
    }

    @Test
    fun openCodeTokensAreStrippedAndRestored() {
        val providers = """[{"id":"oc","name":"OpenCode","opencodeAuth":{"mode":"ACCOUNT","accessToken":"oc-access","refreshToken":"oc-refresh","expiresAtMillis":42,"accountId":"usr-1","email":"dev@example.test","orgId":"org_a","orgName":"Alpha"}}]"""
        val stripped = SecretFields.strip(providers)
        assertFalse("oc-access" in stripped || "oc-refresh" in stripped)
        assertEquals(true, "dev@example.test" in stripped && "org_a" in stripped)
        val current = providers.replace("oc-access", "oc-access-new").replace("oc-refresh", "oc-refresh-new")
        val filled = SecretFields.fill(stripped, current)
        assertEquals(true, "oc-access-new" in filled && "oc-refresh-new" in filled)
    }

    @Test
    fun keyPoolValuesAreStrippedAndRestored() {
        val pool = """[{"id":"p","name":"One","apiKey":"","keys":[{"id":"p:1","value":"sk-1"},{"id":"p:2","value":"sk-2"}]}]"""
        val stripped = SecretFields.strip(pool)
        assertFalse("sk-1" in stripped || "sk-2" in stripped)
        val current = """[{"id":"p","name":"One","apiKey":"","keys":[{"id":"p:1","value":"sk-new1"},{"id":"p:2","value":"sk-new2"}]}]"""
        val filled = SecretFields.fill(stripped, current)
        assertEquals(true, "sk-new1" in filled && "sk-new2" in filled)
    }
}
