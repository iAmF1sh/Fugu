package dev.fish.fugu.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.fish.fugu.R
import dev.fish.fugu.data.settings.ApiFormat
import dev.fish.fugu.data.settings.ChatGptAuth
import dev.fish.fugu.data.settings.HeaderEntry
import dev.fish.fugu.data.settings.ProviderKey
import dev.fish.fugu.data.settings.ProviderProfile
import dev.fish.fugu.data.settings.SettingsRepository
import dev.fish.fugu.data.models.ModelCatalog
import dev.fish.fugu.llm.ProviderException
import dev.fish.fugu.llm.auth.ChatGptAuthClient
import dev.fish.fugu.llm.auth.DeviceCode
import dev.fish.fugu.ui.text.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class ProviderForm(
    val id: String,
    val isNew: Boolean,
    val name: String = "",
    val baseUrl: String = "",
    val keys: List<ProviderKey> = emptyList(),
    val headers: List<HeaderEntry> = emptyList(),
    val format: ApiFormat = ApiFormat.OPENAI,
    val chatGptAuth: ChatGptAuth? = null,
    val authChanged: Boolean = false,
    val subscription: Boolean = false,
) {
    fun withFormat(next: ApiFormat): ProviderForm {
        val switched = copy(format = next, subscription = false, baseUrl = next.adoptBaseUrl(baseUrl.takeUnless { subscription }.orEmpty()))
        return if (chatGptAuth != null) switched.signedOut() else switched
    }

    fun withSubscription() = copy(
        format = ApiFormat.OPENAI_RESPONSES,
        subscription = true,
        baseUrl = ChatGptAuth.BASE_URL,
        name = name.ifBlank { CHATGPT_NAME },
    )

    fun signedIn(auth: ChatGptAuth) = withSubscription().copy(chatGptAuth = auth, authChanged = true)

    fun signedOut() = copy(chatGptAuth = null, authChanged = true, baseUrl = if (subscription) ChatGptAuth.BASE_URL else format.defaultBaseUrl)

    val baseUrlError: UiText?
        get() = if (baseUrl.isBlank() || baseUrl.trim().toHttpUrlOrNull() != null) null else UiText.Resource(R.string.provider_base_url_invalid)

    val canSave: Boolean
        get() = name.isNotBlank() && baseUrl.isNotBlank() && baseUrlError == null && (!subscription || chatGptAuth != null)

    /** The first key has its own field, so [keys] always holds at least one element. */
    val primaryKey: String
        get() = keys.firstOrNull()?.value.orEmpty()

    val extraKeys: List<ProviderKey>
        get() = keys.drop(1)

    val canAddKey: Boolean
        get() = primaryKey.isNotBlank() && keys.size < ProviderProfile.MAX_KEYS

    fun withPrimaryKey(value: String) = copy(keys = keys.mapIndexed { index, key -> if (index == 0) key.copy(value = value) else key })

    fun addKey(keyId: String) = copy(keys = (keys + ProviderKey(keyId, "")).take(ProviderProfile.MAX_KEYS))

    fun replaceKey(keyId: String, value: String) = copy(keys = keys.map { if (it.id == keyId) it.copy(value = value) else it })

    /** The first field is the provider's main key, so removing it is not allowed. */
    fun removeKey(keyId: String) = if (keyId == keys.firstOrNull()?.id) this else copy(keys = keys.filterNot { it.id == keyId })

    fun toProfile(storedAuth: ChatGptAuth? = null): ProviderProfile {
        val pool = if (subscription) emptyList() else keys.map { it.copy(value = it.value.trim()) }.filter { it.value.isNotEmpty() }.take(ProviderProfile.MAX_KEYS)
        return ProviderProfile(
            id = id,
            name = name.trim(),
            baseUrl = baseUrl.trim(),
            apiKey = pool.firstOrNull()?.value.orEmpty(),
            extraHeaders = headers.filter { it.name.isNotBlank() },
            format = format,
            keys = pool,
            chatGptAuth = if (authChanged) chatGptAuth else storedAuth,
        )
    }

    companion object {
        private const val CHATGPT_NAME = "ChatGPT"

        /** Turns a stored profile into a form that always has a field for the first key. */
        fun of(profile: ProviderProfile?, blankId: String, newKeyId: () -> String): ProviderForm {
            if (profile == null) {
                return ProviderForm(id = blankId, isNew = true, keys = listOf(ProviderKey(newKeyId(), "")))
            }
            return ProviderForm(
                id = profile.id,
                isNew = false,
                name = profile.name,
                baseUrl = profile.baseUrl,
                keys = profile.keyPool.ifEmpty { listOf(ProviderKey(newKeyId(), "")) },
                headers = profile.extraHeaders,
                format = profile.format,
                chatGptAuth = profile.chatGptAuth,
                subscription = profile.chatGptAuth != null,
            )
        }
    }
}

sealed interface SignInState {
    data object Idle : SignInState
    data object Requesting : SignInState
    data class Waiting(val code: DeviceCode) : SignInState
    data class Failed(val reason: String) : SignInState
}

class ProviderEditorViewModel(
    private val providerId: String?,
    private val settings: SettingsRepository,
    private val catalog: ModelCatalog,
    private val appScope: CoroutineScope,
    private val chatGptAuth: ChatGptAuthClient,
) : ViewModel() {
    private val _signIn = MutableStateFlow<SignInState>(SignInState.Idle)
    val signIn: StateFlow<SignInState> = _signIn.asStateFlow()
    private var signInJob: Job? = null

    private val draft = FormDraft<ProviderForm>(viewModelScope)
    val form: StateFlow<ProviderForm?> = draft.value

    val isDirty: StateFlow<Boolean> = draft.isDirty

    init {
        viewModelScope.launch {
            draft.load(ProviderForm.of(settings.current().provider(providerId), settings.newProviderId(), settings::newProviderId))
        }
    }

    fun edit(transform: (ProviderForm) -> ProviderForm) = draft.edit(transform)

    fun startSignIn() {
        signInJob?.cancel()
        signInJob = viewModelScope.launch {
            _signIn.value = SignInState.Requesting
            try {
                val code = chatGptAuth.requestDeviceCode()
                _signIn.value = SignInState.Waiting(code)
                val auth = chatGptAuth.awaitSignIn(code)
                draft.edit { it.signedIn(auth) }
                _signIn.value = SignInState.Idle
            } catch (e: ProviderException) {
                _signIn.value = SignInState.Failed(e.message.orEmpty())
            }
        }
    }

    fun cancelSignIn() {
        signInJob?.cancel()
        _signIn.value = SignInState.Idle
    }

    fun signOut() = draft.edit { it.signedOut() }

    fun addKey() = draft.edit { it.addKey(settings.newProviderId()) }

    fun save(onSaved: () -> Unit) {
        val current = draft.current?.takeIf { it.canSave } ?: return
        viewModelScope.launch {
            val profile = current.toProfile(settings.current().provider(current.id)?.chatGptAuth)
            settings.upsertProvider(profile)
            draft.markSaved()
            appScope.launch { catalog.refreshQuietly(profile) }
            onSaved()
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = providerId ?: return onDeleted()
        viewModelScope.launch {
            settings.deleteProvider(id)
            catalog.forget(id)
            onDeleted()
        }
    }
}
