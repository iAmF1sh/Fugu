package dev.fish.fugu.data.settings

import dev.fish.fugu.llm.models.ReasoningEffort
import kotlinx.serialization.Serializable

@Serializable
data class ProviderProfile(
    val id: String,
    val name: String,
    val baseUrl: String,
    val apiKey: String = "",
    val extraHeaders: List<HeaderEntry> = emptyList(),
    val format: ApiFormat = ApiFormat.OPENAI,
    val keys: List<ProviderKey> = emptyList(),
    val chatGptAuth: ChatGptAuth? = null,
    val opencodeAuth: OpenCodeAuth? = null,
) {
    /**
     * Keys in the order they should be tried. [apiKey] is the single key of older versions: it is
     * folded in here, so a profile stored before the pool existed keeps working untouched.
     */
    val keyPool: List<ProviderKey>
        get() = keys.ifEmpty { apiKey.trim().takeIf { it.isNotEmpty() }?.let { listOf(ProviderKey(legacyKeyId(id), it)) }.orEmpty() }

    companion object {
        const val MAX_KEYS = 20

        fun legacyKeyId(providerId: String) = "$providerId:legacy"
    }
}

@Serializable
data class ProviderKey(val id: String, val value: String)

@Serializable
data class HeaderEntry(val name: String, val value: String)

@Serializable
data class NetworkSettings(
    val dohEnabled: Boolean = false,
    val dohUrl: String = "",
    val proxyEnabled: Boolean = false,
    val proxyAddress: String = "",
)

@Serializable
data class ModelSelection(val providerId: String, val modelId: String, val reasoningEffort: ReasoningEffort? = null)

@Serializable
data class RememberedModel(val modelId: String, val reasoningEffort: String? = null) {
    fun selectionIn(providerId: String): ModelSelection =
        ModelSelection(providerId, modelId, reasoningEffort?.let(ReasoningEffort::fromWire))

    companion object {
        fun of(selection: ModelSelection) = RememberedModel(selection.modelId, selection.reasoningEffort?.wireName)
    }
}

data class AppSettings(
    val providers: List<ProviderProfile>,
    val activeSelection: ModelSelection?,
    val rememberedModels: Map<String, RememberedModel> = emptyMap(),
    val agents: AgentSettings,
    val network: NetworkSettings,
    val tools: ToolSettings,
    val chat: ChatSettings,
    val voice: VoiceSettings,
    val ui: InterfaceSettings,
    val notifications: NotificationSettings = NotificationSettings(),
    val assistant: AssistantSettings = AssistantSettings(),
    val mode: ModeSettings = ModeSettings(),
) {
    fun provider(id: String?): ProviderProfile? = providers.firstOrNull { it.id == id }

    fun rememberedIn(providerId: String?): ModelSelection? = rememberedModels[providerId]?.selectionIn(providerId.orEmpty())

    fun agent(id: String?): AgentProfile = agents.resolve(id)
}
