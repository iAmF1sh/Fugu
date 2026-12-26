package dev.fish.fugu.llm

import android.util.Log
import dev.fish.fugu.data.settings.ProviderKey
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.llm.auth.ProviderAuthorizer
import dev.fish.fugu.llm.wire.ChatRequest
import dev.fish.fugu.llm.wire.ChatStream
import dev.fish.fugu.llm.wire.ChatWire
import dev.fish.fugu.llm.wire.OpenAiImagesWire
import dev.fish.fugu.llm.wire.wireJson
import dev.fish.fugu.net.HttpClientProvider
import dev.fish.fugu.net.executeCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import okhttp3.Response
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class ChatCompletionClient(
    private val httpClients: HttpClientProvider,
    private val diagnostics: StreamDiagnostics = NoStreamDiagnostics,
    private val keyPool: KeyPool = KeyPool(),
    private val authorizer: ProviderAuthorizer = ProviderAuthorizer.None,
) {
    fun stream(
        provider: ProviderProfile,
        model: String,
        turns: List<ChatTurn>,
        tools: List<ToolSpec> = emptyList(),
        options: CompletionOptions = CompletionOptions(),
    ): Flow<CompletionEvent> = flow {
        val wire = ChatWire.of(provider.format)
        val chat = ChatRequest(model, turns, tools, options)
        val authorized = authorizer.authorize(provider)
        val signedIn = authorized.chatGptAuth != null || authorized.opencodeAuth != null
        val keys = if (signedIn) listOf(ProviderKey(NO_KEY_ID, "")) else authorized.keyPool.ifEmpty { listOf(ProviderKey(NO_KEY_ID, "")) }
        val order = if (signedIn) keys else keyPool.rank(authorized.id, keys)
        for ((index, key) in order.withIndex()) {
            var accepted = false
            val endpoint = ProviderEndpoint(authorized, key.value, options.sessionId)
            val imagesApi = OpenAiImagesWire.handles(authorized, model)
            val request = if (imagesApi) OpenAiImagesWire.request(endpoint, chat) else wire.request(endpoint, chat)
            val call = httpClients.current().newCall(request)
            val trace = StreamTrace()
            try {
                call.executeCancellable { response ->
                    if (!response.isSuccessful) throw httpError(response, authorized)
                    trace.onResponse()
                    if (imagesApi) OpenAiImagesWire.events(response.body.string()).forEach { emit(it) } else emitServerSentEvents(response, wire.newStream(), trace) { accepted = true }
                }
                if (!signedIn) keyPool.noteSuccess(authorized.id, key)
                return@flow
            } catch (e: IOException) {
                if (call.isCanceled()) throw CancellationException("Stream cancelled", e)
                val failure = trace.failure(e)
                diagnostics.failed(failure)
                throw ProviderException.Network(e, failure.kind)
            } catch (e: ProviderException.Http) {
                // Only a rejection before the first event can be blamed on the key: past that point
                // the reply is already on screen, and another account would start it over.
                if (signedIn) throw e
                val verdict = keyPool.record(authorized.id, key, e)
                val rotate = !accepted && index < order.lastIndex && verdict == KeyPool.Verdict.ROTATE
                if (!rotate) throw e
                Log.i(STREAM_LOG_TAG, "key ${index + 1} of ${order.size} rejected with HTTP ${e.code}, trying the next one")
            }
        }
        throw ProviderException.InvalidConfiguration("This provider has no API key to try")
    }.flowOn(Dispatchers.IO)

    private suspend fun FlowCollector<CompletionEvent>.emitServerSentEvents(
        response: Response,
        stream: ChatStream,
        trace: StreamTrace,
        onAccepted: () -> Unit,
    ) {
        val source = response.body.source()
        var finished = false
        var usageSeen = false
        while (!(finished && usageSeen)) {
            val line = source.readUtf8Line()
            if (line == null) {
                if (!finished) diagnostics.endedWithoutFinish(trace.timings())
                break
            }
            trace.onChunk()
            if (!line.startsWith(SSE_DATA_PREFIX)) continue
            val data = line.removePrefix(SSE_DATA_PREFIX).trim()
            if (data == SSE_DONE) break
            if (data.isEmpty()) continue
            val events = stream.events(parseChunk(data))
            if (events.isNotEmpty()) onAccepted()
            for (event in events) {
                emit(event)
                if (event is CompletionEvent.Finished) finished = true
                if (event is CompletionEvent.Usage) usageSeen = true
            }
        }
        if (!finished) emit(CompletionEvent.Finished(reason = null))
    }

    private fun parseChunk(data: String): JsonObject {
        val chunk = try {
            wireJson.parseToJsonElement(data).jsonObject
        } catch (e: SerializationException) {
            throw ProviderException.MalformedResponse("Could not parse response chunk: ${data.take(ERROR_PREVIEW_CHARS)}")
        } catch (e: IllegalArgumentException) {
            throw ProviderException.MalformedResponse("Response chunk is not a JSON object: ${data.take(ERROR_PREVIEW_CHARS)}")
        }
        chunk["error"]?.let { throw ProviderException.Http(code = 0, message = errorMessageOf(chunk.toString())) }
        return chunk
    }

    private fun httpError(response: Response, provider: ProviderProfile): ProviderException.Http {
        val body = response.body.string()
        val retryAfter = response.header(RETRY_AFTER_HEADER)?.let(::parseRetryAfter)
        val openCode = provider.opencodeAuth?.let { OpenCodeErrors.classify(response.code, body, it.isAccount) }
        return ProviderException.Http(response.code, "HTTP ${response.code}: ${errorMessageOf(body)}", retryAfter, openCode)
    }

    /** Parses both forms of `Retry-After`: a number of seconds, or an HTTP date. */
    private fun parseRetryAfter(raw: String): Long? {
        val text = raw.trim()
        val seconds = text.toDoubleOrNull()
        if (seconds != null) return (seconds * 1_000).toLong().coerceAtLeast(0)
        val moment = runCatching { ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME) }.getOrNull() ?: return null
        return (moment.toInstant().toEpochMilli() - System.currentTimeMillis()).coerceAtLeast(0)
    }

    private fun errorMessageOf(body: String): String {
        val parsed = runCatching { wireJson.parseToJsonElement(body) }.getOrNull()
        val root = (parsed as? JsonObject) ?: ((parsed as? JsonArray)?.firstOrNull() as? JsonObject)
        val message = when (val error = root?.get("error")) {
            is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull
            is JsonPrimitive -> error.contentOrNull
            else -> (root?.get("message") as? JsonPrimitive)?.contentOrNull
        }
        return message ?: body.take(ERROR_PREVIEW_CHARS).ifBlank { "empty response" }
    }

    private companion object {
        const val SSE_DATA_PREFIX = "data:"
        const val SSE_DONE = "[DONE]"
        const val RETRY_AFTER_HEADER = "Retry-After"

        /** A profile without any key still sends one request, as it did before the pool existed. */
        const val NO_KEY_ID = "none"
        const val ERROR_PREVIEW_CHARS = 300
    }
}
