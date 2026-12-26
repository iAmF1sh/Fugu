package dev.fish.fugu.llm

import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.OpenCodeAuth
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.llm.auth.ProviderAuthorizer
import dev.fish.fugu.llm.models.ModelInfo
import dev.fish.fugu.llm.models.ModelInfoParser
import dev.fish.fugu.llm.models.OpenCodeCatalog
import dev.fish.fugu.net.HttpClientProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.Request
import java.io.IOException

class ModelCatalogClient(
    private val httpClients: HttpClientProvider,
    private val authorizer: ProviderAuthorizer = ProviderAuthorizer.None,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listModels(provider: ProviderProfile): List<String> = listModelInfo(provider).map { it.id }

    suspend fun listModelInfo(provider: ProviderProfile, withDetails: Boolean = false): List<ModelInfo> = withContext(Dispatchers.IO) {
        val authorized = authorizer.authorize(provider)
        val openCode = authorized.opencodeAuth
        if (openCode != null) return@withContext openCodeModels(authorized, openCode)
        val endpoint = ProviderEndpoint(authorized)
        val url = endpoint.url(MODELS_PATH).newBuilder().apply {
            when (provider.format) {
                ApiFormat.OPENAI, ApiFormat.ELEVENLABS, ApiFormat.DEEPSEEK -> Unit
                ApiFormat.OPENAI_RESPONSES -> if (authorized.chatGptAuth != null) addQueryParameter("client_version", CODEX_CLIENT_VERSION)
                ApiFormat.ANTHROPIC -> addQueryParameter("limit", PAGE_SIZE)
                ApiFormat.GEMINI -> addQueryParameter("pageSize", PAGE_SIZE)
            }
        }.build()
        val request = endpoint.authorizedRequest(url).get().build()
        try {
            parseList(fetch(request), withDetails)
        } catch (e: IOException) {
            throw ProviderException.Network(e)
        } catch (e: SerializationException) {
            throw ProviderException.MalformedResponse(UNKNOWN_FORMAT)
        } catch (e: IllegalArgumentException) {
            throw ProviderException.MalformedResponse(UNKNOWN_FORMAT)
        }
    }

    private fun parseList(body: String, withDetails: Boolean): List<ModelInfo> = ModelInfoParser.parseList(json.parseToJsonElement(body), withDetails)

    /** Anonymous profiles see the free public models; accounts see the paid ones their workspace can call. */
    private suspend fun openCodeModels(provider: ProviderProfile, auth: OpenCodeAuth): List<ModelInfo> = try {
        val endpoint = ProviderEndpoint(provider)
        if (auth.isAccount) {
            val console = try {
                fetch(consoleModelsRequest(endpoint, auth))
            } catch (e: ProviderException.Http) {
                null
            }
            if (console != null) OpenCodeCatalog.accountModels(parse(console)) else OpenCodeCatalog.accountModels(parse(fetch(inferenceModelsRequest(endpoint))))
        } else {
            OpenCodeCatalog.freeModels(parse(fetch(inferenceModelsRequest(endpoint))))
        }
    } catch (e: IOException) {
        throw ProviderException.Network(e)
    } catch (e: SerializationException) {
        throw ProviderException.MalformedResponse(UNKNOWN_FORMAT)
    } catch (e: IllegalArgumentException) {
        throw ProviderException.MalformedResponse(UNKNOWN_FORMAT)
    }

    private fun inferenceModelsRequest(endpoint: ProviderEndpoint): Request =
        endpoint.authorizedRequest(endpoint.rootUrl(INFERENCE_MODELS_PATH)).get().build()

    private fun consoleModelsRequest(endpoint: ProviderEndpoint, auth: OpenCodeAuth): Request {
        val builder = endpoint.authorizedRequest(endpoint.rootUrl(CONSOLE_MODELS_PATH))
        auth.orgId?.takeIf { it.isNotBlank() }?.let { builder.header(CONSOLE_ORG_HEADER, it) }
        return builder.get().build()
    }

    private fun parse(body: String): JsonElement = json.parseToJsonElement(body)

    private fun fetch(request: Request): String = httpClients.current().newCall(request).execute().use { response ->
        val body = response.body.string()
        if (!response.isSuccessful) throw ProviderException.Http(response.code, "HTTP ${response.code}: ${body.take(ERROR_PREVIEW_CHARS)}")
        body
    }

    private companion object {
        const val MODELS_PATH = "models"
        const val INFERENCE_MODELS_PATH = "inference/v1/models"
        const val CONSOLE_MODELS_PATH = "console/api/v1/models"
        const val CONSOLE_ORG_HEADER = "x-org-id"
        const val CODEX_CLIENT_VERSION = "0.171.0"
        const val PAGE_SIZE = "1000"
        const val ERROR_PREVIEW_CHARS = 300
        const val UNKNOWN_FORMAT = "Server returned the model list in an unknown format"
    }
}
