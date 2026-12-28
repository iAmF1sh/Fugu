package dev.fish.fugu.tools.web

import dev.fish.fugu.data.settings.CustomSearch
import dev.fish.fugu.data.settings.HeaderEntry
import dev.fish.fugu.data.settings.NetworkSettings
import dev.fish.fugu.data.settings.SearchBackend
import dev.fish.fugu.data.settings.SearchMethod
import dev.fish.fugu.data.settings.SearchPresets
import dev.fish.fugu.data.settings.SearchSettings
import dev.fish.fugu.net.HttpClientProvider
import dev.fish.fugu.tools.ToolArgumentException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CustomSearchApiTest {
    private val server = MockWebServer()
    private val exa = SearchPresets.EXA.template.copy(apiKey = "secret")

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    @Test
    fun `a post request fills the query and count into the body and the key into the header`() {
        val request = CustomSearchApi.request(exa, "say \"hi\"\nnow", 7)

        assertEquals("POST", request.method)
        assertEquals("https://api.exa.ai/search", request.url.toString())
        assertEquals("secret", request.header("x-api-key"))
        val body = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        assertEquals("say \"hi\"\nnow", body.getValue("query").jsonPrimitive.content)
        assertEquals(7, body.getValue("numResults").jsonPrimitive.content.toInt())
    }

    @Test
    fun `Tavily preset sends a bearer-authenticated search and reads results`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"results":[{"title":"A fish","url":"https://fish.example","content":"A fish result"}]}""").build())
        val custom = SearchPresets.TAVILY.applyTo(CustomSearch(apiKey = "secret")).copy(url = server.url("/search").toString())
        val searcher = WebSearcher(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))

        val hits = searcher.search("рыбы", 5, SearchSettings(backend = SearchBackend.CUSTOM, custom = custom))

        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("Bearer secret", request.headers["Authorization"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("рыбы", body.getValue("query").jsonPrimitive.content)
        assertEquals(5, body.getValue("max_results").jsonPrimitive.content.toInt())
        assertEquals(listOf(SearchHit("A fish", "https://fish.example", "A fish result")), hits)
    }

    @Test
    fun `a custom search error names the address that answered`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        val custom = exa.copy(url = server.url("/search/").toString())
        val searcher = WebSearcher(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))

        val failure = runCatching { searcher.search("q", 3, SearchSettings(backend = SearchBackend.CUSTOM, custom = custom)) }.exceptionOrNull()

        assertTrue(failure is ToolArgumentException)
        assertTrue(failure?.message.orEmpty().contains("404"))
        assertTrue(failure?.message.orEmpty().contains("/search/"))
    }

    @Test
    fun `a get request encodes the query in the address`() {
        val custom = CustomSearch(url = "https://search.example.com/v1?q={query}&n={count}&token={key}", method = SearchMethod.GET, apiKey = "a b")

        val request = CustomSearchApi.request(custom, "c++ & kotlin", 3)

        assertEquals("GET", request.method)
        assertEquals("https://search.example.com/v1?q=c%2B%2B+%26+kotlin&n=3&token=a+b", request.url.toString())
    }

    @Test
    fun `placeholder-like text in a query is not expanded again`() {
        val request = CustomSearchApi.request(exa, "keep {count} and {key}", 7)
        val body = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        assertEquals("keep {count} and {key}", body.getValue("query").jsonPrimitive.content)
        assertEquals("secret", request.header("x-api-key"))
    }

    @Test(expected = ToolArgumentException::class)
    fun `a key placeholder without a key is refused`() {
        CustomSearchApi.request(exa.copy(apiKey = " "), "query", 5)
    }

    @Test(expected = ToolArgumentException::class)
    fun `a post without a body is refused`() {
        CustomSearchApi.request(CustomSearch(url = "https://search.example.com", method = SearchMethod.POST), "query", 5)
    }

    @Test
    fun `highlights are joined into the snippet and results without a link are skipped`() {
        val response = Json.parseToJsonElement(
            """{"results": [
                {"title": "One", "url": "https://one.example", "highlights": ["first part", "second part"]},
                {"title": "No link"},
                {"title": "Two", "url": "https://two.example", "text": "<b>Full</b> text"}
            ]}""",
        )

        val hits = CustomSearchApi.hits(response, exa)

        assertEquals(
            listOf(SearchHit("One", "https://one.example", "first part … second part"), SearchHit("Two", "https://two.example", "Full text")),
            hits,
        )
    }

    @Test
    fun `a nested results path and custom field names are followed`() {
        val custom = CustomSearch(url = "https://x.example", resultsPath = "data.web", titleField = "name", linkField = "meta.link", snippetFields = "summary")
        val response = Json.parseToJsonElement("""{"data": {"web": [{"name": "Page", "meta": {"link": "https://p.example"}, "summary": "About"}]}}""")

        assertEquals(listOf(SearchHit("Page", "https://p.example", "About")), CustomSearchApi.hits(response, custom))
    }

    @Test
    fun `a missing list names the keys the response has`() {
        val failure = runCatching { CustomSearchApi.hits(Json.parseToJsonElement("""{"error": "bad key", "code": 3}"""), exa) }.exceptionOrNull()

        assertTrue(failure is ToolArgumentException)
        assertTrue(failure?.message.orEmpty().contains("error, code"))
    }

    @Test
    fun `the searcher sends the custom request and reads the answer`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"results": [{"title": "Hit", "url": "https://hit.example", "highlights": ["found it"]}]}""").build())
        val searcher = WebSearcher(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))
        val settings = SearchSettings(backend = SearchBackend.CUSTOM, custom = exa.copy(url = server.url("/search").toString()))

        val hits = searcher.search("exa query", 3, settings)

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("secret", recorded.headers["x-api-key"])
        assertTrue(recorded.body?.utf8().orEmpty().contains("exa query"))
        assertEquals(listOf(SearchHit("Hit", "https://hit.example", "found it")), hits)
    }

    @Test
    fun `an extra header is sent with the key filled in and blank header names are dropped`() {
        val custom = CustomSearch(
            url = "https://x.example",
            method = SearchMethod.GET,
            apiKey = "k",
            headers = listOf(HeaderEntry("Authorization", "Bearer {key}"), HeaderEntry(" ", "ignored")),
        )

        val request = CustomSearchApi.request(custom, "q", 1)

        assertEquals("Bearer k", request.header("Authorization"))
    }

    @Test
    fun `the keenable preset needs no key and sends its title header and result limit`() {
        val keenable = SearchPresets.KEENABLE.template
        assertTrue(keenable.isComplete)

        val request = CustomSearchApi.request(keenable, "say \"hi\"", 4)

        assertEquals("POST", request.method)
        assertEquals("https://api.keenable.ai/v1/search/public", request.url.toString())
        assertEquals("MD3 Agent", request.header("X-Keenable-Title"))
        val body = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        assertEquals("say \"hi\"", body.getValue("query").jsonPrimitive.content)
        assertEquals(4, body.getValue("max_results").jsonPrimitive.content.toInt())
    }

    @Test
    fun `keenable results are read from the snippet and fall back to the description`() {
        val response = Json.parseToJsonElement(
            """{"query": "q", "results": [
                {"title": "One", "url": "https://one.example", "description": "", "snippet": "first snippet"},
                {"title": "Two", "url": "https://two.example", "description": "only a description", "snippet": ""}
            ]}""",
        )

        assertEquals(
            listOf(SearchHit("One", "https://one.example", "first snippet"), SearchHit("Two", "https://two.example", "only a description")),
            CustomSearchApi.hits(response, SearchPresets.KEENABLE.template),
        )
    }

    @Test
    fun `the firecrawl preset sends a bearer key and reads results from data web`() {
        val firecrawl = SearchPresets.FIRECRAWL.template.copy(apiKey = "fc-1")

        val request = CustomSearchApi.request(firecrawl, "kotlin", 3)

        assertEquals("https://api.firecrawl.dev/v2/search", request.url.toString())
        assertEquals("Bearer fc-1", request.header("Authorization"))
        val body = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        assertEquals("kotlin", body.getValue("query").jsonPrimitive.content)
        assertEquals(3, body.getValue("limit").jsonPrimitive.content.toInt())
        val response = Json.parseToJsonElement(
            """{"success": true, "data": {"web": [{"title": "One", "url": "https://one.example", "description": "about one"}]}}""",
        )
        assertEquals(listOf(SearchHit("One", "https://one.example", "about one")), CustomSearchApi.hits(response, firecrawl))
    }
}
