package dev.fish.fugu.llm

import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.ChatGptAuth
import dev.fish.fugu.data.settings.NetworkSettings
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.llm.models.ReasoningEffort
import dev.fish.fugu.llm.wire.ChatRequest
import dev.fish.fugu.llm.wire.OpenAiImagesWire
import dev.fish.fugu.net.HttpClientProvider
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenAiImagesTest {
    private val server = MockWebServer()
    private lateinit var client: ChatCompletionClient

    @Before
    fun setUp() {
        server.start()
        client = ChatCompletionClient(HttpClientProvider(flowOf(NetworkSettings()), TestScope()))
    }

    @After
    fun tearDown() = server.close()

    private fun official() = ProviderProfile(
        id = "p",
        name = "Test",
        baseUrl = OFFICIAL_URL,
        apiKey = "key-1",
        format = ApiFormat.OPENAI,
    )

    private fun signedIn() = official().copy(baseUrl = server.url("/v1").toString(), chatGptAuth = ChatGptAuth("a", "r", Long.MAX_VALUE, "acc"))

    private fun json(body: String) = MockResponse.Builder()
        .addHeader("Content-Type", "application/json")
        .body(body)
        .build()

    private fun sse(vararg events: String) = MockResponse.Builder()
        .addHeader("Content-Type", "text/event-stream")
        .body(events.joinToString("") { "data: $it\n\n" })
        .build()

    private val hero = "data:image/png;base64,aGVsbG8="

    @Test
    fun `gpt-image on official openai goes to the generations endpoint`() {
        val request = OpenAiImagesWire.request(ProviderEndpoint(official()), ChatRequest("gpt-image-1", listOf(ChatTurn(ChatTurn.Role.USER, "draw a cat")), emptyList(), CompletionOptions()))

        assertEquals("https://api.openai.com/v1/images/generations", request.url.toString())
        assertEquals("Bearer key-1", request.header("Authorization"))
        val body = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        assertEquals("gpt-image-1", body["model"]!!.jsonPrimitive.content)
        assertEquals("draw a cat", body["prompt"]!!.jsonPrimitive.content)
        assertNull(body["image"])
    }

    @Test
    fun `attached pictures turn the request into an edit form`() {
        val turn = ChatTurn(ChatTurn.Role.USER, "repaint it", imageUrls = listOf("data:image/jpeg;base64,aGVsbG8="))
        val request = OpenAiImagesWire.request(ProviderEndpoint(official()), ChatRequest("gpt-image-1", listOf(turn), emptyList(), CompletionOptions()))

        assertEquals("https://api.openai.com/v1/images/edits", request.url.toString())
        assertTrue(request.body!!.contentType().toString().startsWith("multipart/form-data"))
        val raw = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        assertTrue(raw.contains("name=\"model\""))
        assertTrue(raw.contains("name=\"prompt\""))
        assertTrue(raw.contains("repaint it"))
        assertTrue(raw.contains("gpt-image-1"))
        assertTrue(raw.contains("name=\"image[]\"; filename=\"image-0.jpeg\""))
        assertTrue(raw.contains("Content-Type: image/jpeg"))
        assertTrue(raw.contains("\r\n\r\nhello\r\n--"))
    }

    @Test
    fun `the image wire only handles gpt-image models on official openai`() {
        assertTrue(OpenAiImagesWire.handles(official(), "gpt-image-1"))
        assertTrue(OpenAiImagesWire.handles(official(), "GPT-Image-1"))
        assertTrue(OpenAiImagesWire.handles(official().copy(baseUrl = "https://API.OPENAI.COM/v1/"), "gpt-image-1"))
        assertTrue(OpenAiImagesWire.handles(signedIn(), "gpt-image-1"))
        assertFalse(OpenAiImagesWire.handles(official().copy(baseUrl = server.url("/v1").toString()), "gpt-image-1"))
        assertFalse(OpenAiImagesWire.handles(official(), "gpt-5"))
        assertFalse(OpenAiImagesWire.handles(official().copy(format = ApiFormat.OPENAI_RESPONSES), "gpt-image-1"))
    }

    @Test
    fun `client returns the picture, usage and a finish event for an image answer`() = runTest {
        server.enqueue(json("""{"data":[{"b64_json":"aGVsbG8="}],"usage":{"input_tokens":7,"output_tokens":12}}"""))
        val provider = signedIn()

        val events = client.stream(provider, "gpt-image-1", listOf(ChatTurn(ChatTurn.Role.USER, "draw a cat"))).toList()

        assertEquals(listOf(CompletionEvent.ImageOutput(hero), CompletionEvent.Usage(TokenUsage(7, 12)), CompletionEvent.Finished("stop")), events)
        val request = server.takeRequest()
        assertEquals("/v1/images/generations", request.url.encodedPath)
    }

    @Test
    fun `a broken image answer is reported as a malformed response`() = runTest {
        server.enqueue(json("""{"data":[]}"""))

        val failure = runCatching { client.stream(signedIn(), "gpt-image-1", listOf(ChatTurn(ChatTurn.Role.USER, "draw"))).toList() }.exceptionOrNull()

        assertTrue(failure is ProviderException.MalformedResponse)
    }

    @Test
    fun `responses api asks for the image tool when nativeImageTool is on`() = runTest {
        server.enqueue(sse("""{"type":"response.completed","response":{}}"""))
        val provider = ProviderProfile(id = "p", name = "Test", baseUrl = server.url("/v1").toString(), apiKey = "key-1", format = ApiFormat.OPENAI_RESPONSES)

        client.stream(
            provider,
            "gpt-5",
            listOf(ChatTurn(ChatTurn.Role.USER, "draw")),
            options = CompletionOptions(nativeImageTool = true, reasoningEffort = ReasoningEffort.LOW),
        ).toList()

        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertEquals(listOf("image_generation"), body["tools"]!!.jsonArray.map { it.jsonObject["type"]!!.jsonPrimitive.content })
        assertEquals("auto", body["tool_choice"]!!.jsonPrimitive.content)
    }

    @Test
    fun `responses api emits the picture an image generation call returned`() = runTest {
        val provider = ProviderProfile(id = "p", name = "Test", baseUrl = server.url("/v1").toString(), apiKey = "key-1", format = ApiFormat.OPENAI_RESPONSES)
        server.enqueue(
            sse(
                """{"type":"response.output_item.done","output_index":0,"item":{"type":"image_generation_call","result":"aGVsbG8="}}""",
                """{"type":"response.completed","response":{}}""",
            ),
        )

        val events = client.stream(provider, "gpt-5", listOf(ChatTurn(ChatTurn.Role.USER, "draw"))).toList()

        assertTrue(events.any { it == CompletionEvent.ImageOutput(hero) })
    }

    private companion object {
        const val OFFICIAL_URL = "https://api.openai.com/v1"
    }
}
