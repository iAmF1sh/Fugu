package dev.fish.fugu

import android.content.Context
import dev.fish.fugu.data.backup.BackupManager
import dev.fish.fugu.data.files.ChatSentFiles
import dev.fish.fugu.data.files.FileLibrary
import dev.fish.fugu.data.files.RemovalFallback
import dev.fish.fugu.data.chat.SearchHistory
import dev.fish.fugu.ui.haptics.HapticEngine
import dev.fish.fugu.assistant.AssistantPresence
import dev.fish.fugu.assistant.ScreenContextStore
import dev.fish.fugu.conversation.BackgroundWorkService
import dev.fish.fugu.conversation.ChatSpace
import dev.fish.fugu.conversation.ConversationRunner
import dev.fish.fugu.system.lifecycle.AppVisibility
import dev.fish.fugu.conversation.GeneratedImages
import dev.fish.fugu.conversation.UserPrompts
import dev.fish.fugu.tools.AskUserTool
import dev.fish.fugu.data.models.ModelCatalog
import dev.fish.fugu.conversation.ToolApprovals
import dev.fish.fugu.data.attachments.AttachmentStore
import dev.fish.fugu.data.chat.ChatDrafts
import dev.fish.fugu.tools.chats.ExportChatTool
import dev.fish.fugu.tools.chats.ListChatsTool
import dev.fish.fugu.tools.chats.ReadChatTool
import dev.fish.fugu.tools.chats.SearchMessagesTool
import dev.fish.fugu.data.updates.UpdateChecker
import dev.fish.fugu.data.updates.UpdateDownloader
import dev.fish.fugu.data.changes.ChangeRollback
import dev.fish.fugu.data.changes.FileHistory
import dev.fish.fugu.data.changes.FileSnapshots
import dev.fish.fugu.data.changes.RevisionBlobs
import dev.fish.fugu.data.chat.ChatRepository
import dev.fish.fugu.data.db.AppDatabase
import dev.fish.fugu.data.memory.MemoryStore
import dev.fish.fugu.llm.EmbeddingClient
import dev.fish.fugu.tools.memory.MemoryDeleteTool
import dev.fish.fugu.tools.memory.MemorySaveTool
import dev.fish.fugu.tools.memory.MemorySearchTool
import dev.fish.fugu.tools.memory.MemoryUpdateTool
import dev.fish.fugu.data.settings.AssistantSettings
import dev.fish.fugu.feature.mode.ModeController
import dev.fish.fugu.data.settings.LockGuard
import dev.fish.fugu.data.settings.ShellMode
import dev.fish.fugu.data.settings.SecretCipher
import dev.fish.fugu.data.settings.SettingsRepository
import dev.fish.fugu.llm.ChatCompletionClient
import dev.fish.fugu.llm.KeyPool
import dev.fish.fugu.mcp.McpToolbox
import dev.fish.fugu.mcp.auth.McpOAuth
import dev.fish.fugu.mcp.auth.McpSignIn
import dev.fish.fugu.data.settings.McpOAuthSession
import dev.fish.fugu.llm.ModelCatalogClient
import dev.fish.fugu.llm.auth.ChatGptAuthClient
import dev.fish.fugu.llm.auth.OpenCodeAuthClient
import dev.fish.fugu.llm.auth.OpenCodeTokenAuthorizer
import dev.fish.fugu.llm.auth.ProviderAuthorizer
import dev.fish.fugu.llm.auth.ChatGptTokenAuthorizer
import dev.fish.fugu.llm.TranscriptionClient
import dev.fish.fugu.llm.VoiceListClient
import dev.fish.fugu.net.HttpClientProvider
import dev.fish.fugu.prompt.DeviceInfoProvider
import dev.fish.fugu.prompt.SystemPromptRenderer
import dev.fish.fugu.tools.ReadScreenTool
import android.graphics.Bitmap
import dev.fish.fugu.data.attachments.Attachment
import dev.fish.fugu.subagents.ScreenKeeper
import dev.fish.fugu.subagents.SubagentPermissions
import java.io.ByteArrayOutputStream
import dev.fish.fugu.system.control.PhoneControl
import dev.fish.fugu.system.server.PhoneServerLink
import dev.fish.fugu.system.control.PhoneUseSounds
import dev.fish.fugu.tools.phone.PhoneActionTool
import dev.fish.fugu.tools.phone.PhoneScreenTool
import dev.fish.fugu.system.lock.DeviceLock
import dev.fish.fugu.tools.phone.PhoneHandoffTool
import dev.fish.fugu.tools.phone.PhoneScreenshotTool
import dev.fish.fugu.tools.ShowChartTool
import dev.fish.fugu.tools.ShowDiagramTool
import dev.fish.fugu.tools.ShowUiTool
import dev.fish.fugu.tools.UseSkillTool
import dev.fish.fugu.data.settings.AgentSettings
import dev.fish.fugu.skills.BuiltInSkills
import dev.fish.fugu.tools.agents.CheckSubagentsTool
import dev.fish.fugu.tools.agents.RunSubagentTool
import dev.fish.fugu.tools.agents.RunSwarmTool
import dev.fish.fugu.tools.agents.StopSubagentTool
import dev.fish.fugu.tools.phone.drivesPhone
import dev.fish.fugu.skills.SkillInstaller
import dev.fish.fugu.skills.SkillSearchClient
import dev.fish.fugu.skills.SkillStore
import dev.fish.fugu.tools.system.RunCommandTool
import dev.fish.fugu.tools.system.StopCommandTool
import dev.fish.fugu.tools.system.RunPythonTool
import dev.fish.fugu.system.health.DeviceHealth
import dev.fish.fugu.system.health.NetworkWatch
import dev.fish.fugu.system.health.WorkKeepAlive
import dev.fish.fugu.system.shell.AccessStatus
import dev.fish.fugu.system.shell.ShellAccess
import dev.fish.fugu.tools.TodoWriteTool
import dev.fish.fugu.tools.ToolOutputOverflow
import dev.fish.fugu.tools.ToolRegistry
import dev.fish.fugu.data.reminders.ReminderRepository
import dev.fish.fugu.system.reminders.ClockApp
import dev.fish.fugu.system.reminders.ReminderAlarms
import dev.fish.fugu.tools.reminders.CancelReminderTool
import dev.fish.fugu.tools.reminders.ListRemindersTool
import dev.fish.fugu.tools.reminders.SetAlarmTool
import dev.fish.fugu.tools.reminders.SetReminderTool
import dev.fish.fugu.tools.reminders.SetTimerTool
import dev.fish.fugu.system.files.DeviceFiles
import dev.fish.fugu.system.files.ShellRemoval
import dev.fish.fugu.system.python.PythonRuntime
import dev.fish.fugu.tools.files.EditFileTool
import dev.fish.fugu.tools.files.ListFilesTool
import dev.fish.fugu.tools.files.ReadFileTool
import dev.fish.fugu.tools.files.SendFilesTool
import dev.fish.fugu.tools.files.WriteFileTool
import dev.fish.fugu.tools.weather.WeatherTool
import dev.fish.fugu.tools.web.PageFetcher
import dev.fish.fugu.tools.web.ReadWebpageTool
import dev.fish.fugu.tools.web.WebSearchTool
import dev.fish.fugu.tools.web.WebSearcher
import dev.fish.fugu.data.settings.AgentProfile
import dev.fish.fugu.data.settings.VoiceSettings
import dev.fish.fugu.data.media.InlineMedia
import dev.fish.fugu.voice.ProviderSpeechSynthesizer
import dev.fish.fugu.voice.SpeechSynthesizer
import dev.fish.fugu.voice.SystemSpeechSynthesizer
import dev.fish.fugu.voice.VoicePreviewPlayer
import dev.fish.fugu.voice.VoiceRecorder
import dev.fish.fugu.voice.local.LocalSpeech
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val visibility = AppVisibility()
    val assistant = AssistantPresence()

    val settings = SettingsRepository(context, SecretCipher(), applicationScope)
    val mode = ModeController(settings)
    val assistantSettings: StateFlow<AssistantSettings?> = settings.settings.map { it.assistant }.distinctUntilChanged()
        .stateIn(applicationScope, SharingStarted.Eagerly, null)
    val hapticEngine = HapticEngine(appContext)
    val httpClients = HttpClientProvider(settings.networkSettings, applicationScope)

    private val database = AppDatabase.build(context)
    val attachments = AttachmentStore(context)
    val searchHistory = SearchHistory(appContext)
    val reminders = ReminderRepository(database.reminderDao(), ReminderAlarms(appContext))
    val memories = MemoryStore(database.memoryDao(), EmbeddingClient(httpClients), settings.settings.map { it.tools.memory })

    private val agentSettings = settings.settings.map { it.agents }.distinctUntilChanged().stateIn(applicationScope, SharingStarted.Eagerly, AgentSettings())
    private val networkWatch = NetworkWatch(appContext)
    val health = DeviceHealth(appContext, networkWatch, { visibility.isVisible.value }, { BackgroundWorkService.running })
    val keepAlive = WorkKeepAlive(appContext, networkWatch, health)

    val skills = SkillStore(File(appContext.filesDir, SKILLS_DIR)) { BuiltInSkills.load(appContext.assets) }
    val skillInstaller = SkillInstaller(httpClients, skills)
    val skillSearch = SkillSearchClient(httpClients)
    val backup = BackupManager(appContext, database.chatDao(), database.messageDao(), database.folderDao(), database.memoryDao(), settings, attachments, skills)

    val keyPool = KeyPool()
    val chatGptAuth = ChatGptAuthClient(httpClients)
    private val chatGptAuthorizer = ChatGptTokenAuthorizer(settings, chatGptAuth)
    val openCodeAuth = OpenCodeAuthClient(httpClients)
    private val openCodeAuthorizer = OpenCodeTokenAuthorizer(settings, openCodeAuth)
    private val authorizer = ProviderAuthorizer { provider ->
        openCodeAuthorizer.authorize(chatGptAuthorizer.authorize(provider))
    }
    val completions = ChatCompletionClient(httpClients, health.streamDiagnostics(), keyPool, authorizer)
    val modelCatalogClient = ModelCatalogClient(httpClients, authorizer)
    val voiceList = VoiceListClient(httpClients)
    val modelCatalog = ModelCatalog(modelCatalogClient, File(appContext.filesDir, MODEL_CATALOG_DIR))
    val transcriptions = TranscriptionClient(httpClients)
    val localSpeech = LocalSpeech(appContext, httpClients, applicationScope)
    val voicePreviews = VoicePreviewPlayer(httpClients, appContext.cacheDir, applicationScope)
    val inlineMedia = InlineMedia(appContext, visibility, applicationScope)
    val systemPrompt = SystemPromptRenderer(DeviceInfoProvider(context))

    val screenContext = ScreenContextStore()
    val shellAccess = ShellAccess(appContext)
    private val uploads = File(appContext.filesDir, UPLOADS_DIR)
    val deviceFiles = DeviceFiles(shellAccess.workspace, attachments.directory, File(appContext.cacheDir, FILE_STAGING_DIR), uploads)

    private val revisionBlobs = RevisionBlobs(File(appContext.filesDir, REVISIONS_DIR))
    private val fileSnapshots = FileSnapshots(deviceFiles)
    val fileHistory = FileHistory(database.revisionDao(), revisionBlobs, fileSnapshots)
    val changeRollback = ChangeRollback(database.revisionDao(), revisionBlobs, deviceFiles, fileSnapshots)
    val chats = ChatRepository(database.chatDao(), database.messageDao(), database.folderDao(), attachments, ChatDrafts(appContext), forgetChanges = { fileHistory.forget(it) })
    private val incognitoDirectory = File(appContext.cacheDir, INCOGNITO_DIR)
    private val incognitoDatabase = AppDatabase.buildInMemory(context)
    private val incognitoAttachments = AttachmentStore(appContext, incognitoDirectory)
    private val incognitoChats = ChatRepository(
        incognitoDatabase.chatDao(), incognitoDatabase.messageDao(), incognitoDatabase.folderDao(), incognitoAttachments, ChatDrafts(appContext, persisted = false),
    )
    val library = FileLibrary(
        appContext.contentResolver,
        uploads,
        shellAccess.workspace,
        ChatSentFiles(database.messageDao(), attachments),
        removalFallback = RemovalFallback.firstOf(
            ShellRemoval(appContext.filesDir) { shellAccess.shell(ShellMode.SANDBOX) },
            ShellRemoval(appContext.filesDir) { shellAccess.privilegedShell(settings.current().tools.access) },
        ),
    )

    val python = PythonRuntime(appContext)
    val phoneServer = PhoneServerLink(appContext, shellAccess.shizuku)
    val phoneControl = PhoneControl(appContext, assistant, phoneServer, applicationScope) {
        when {
            shellAccess.shizuku.status() == AccessStatus.READY -> shellAccess.shizuku
            shellAccess.root.status() == AccessStatus.READY -> shellAccess.root
            else -> null
        }
    }
    val phoneSounds = PhoneUseSounds(appContext)

    val prompts = UserPrompts()
    private val clockApp = ClockApp(appContext) { visibility.isVisible.value }
    private val mcpOAuth = McpOAuth(httpClients::current)
    val mcpSignIn = McpSignIn(mcpOAuth, settings)
    val mcp = McpToolbox(httpClients, attachments, prompts, mcpOAuth, ::saveMcpSession, applicationScope)

    val tools = ToolRegistry(
        listOf(
            WebSearchTool(WebSearcher(httpClients)),
            ReadWebpageTool(PageFetcher(httpClients)),
            WeatherTool(httpClients),
            ReadScreenTool(screenContext),
            PhoneScreenTool(phoneControl, attachments),
            PhoneScreenshotTool(phoneControl, attachments),
            PhoneActionTool(phoneControl, attachments, prompts, appContext),
            PhoneHandoffTool(phoneControl, prompts, phoneSounds, appContext),
            ShowUiTool(),
            ShowChartTool(),
            ShowDiagramTool(),
            AskUserTool(prompts),
            UseSkillTool(skills),
            TodoWriteTool(),
            RunSubagentTool({ agentSettings.value }, ::givableTools),
            RunSwarmTool(::givableTools),
            CheckSubagentsTool(),
            StopSubagentTool(),
            MemorySaveTool(memories),
            MemoryUpdateTool(memories),
            MemoryDeleteTool(memories),
            MemorySearchTool(memories),
            RunCommandTool(shellAccess),
            StopCommandTool(),
            RunPythonTool(python, shellAccess.workspace, phoneControl::scripted),
            ListFilesTool(deviceFiles),
            ReadFileTool(deviceFiles, attachments),
            WriteFileTool(deviceFiles, fileHistory),
            EditFileTool(deviceFiles, fileHistory),
            SendFilesTool(deviceFiles, attachments),
            SetReminderTool(reminders),
            ListRemindersTool(reminders),
            CancelReminderTool(reminders),
            SetAlarmTool(clockApp),
            SetTimerTool(clockApp),
            ListChatsTool(chats),
            ReadChatTool(chats),
            SearchMessagesTool(chats),
            ExportChatTool(chats, deviceFiles),
        ),
        sources = listOf(mcp),
        overflow = ToolOutputOverflow(File(shellAccess.workspace, ToolOutputOverflow.DIRECTORY)),
    )

    private fun givableTools(): List<String> = tools.all.map { it.spec.name }.filter(SubagentPermissions::canGive)

    private suspend fun saveMcpSession(serverId: String, session: McpOAuthSession) = settings.updateTools { tools ->
        tools.copy(mcpServers = tools.mcpServers.map { if (it.id == serverId) it.copy(oauth = session) else it })
    }

    fun newVoiceRecorder() = VoiceRecorder(appContext)

    fun newSpeechSynthesizer(voice: VoiceSettings, agent: AgentProfile): SpeechSynthesizer {
        val provider = voice.speechProviderFor(agent.voice)
        return if (provider != null) {
            ProviderSpeechSynthesizer(httpClients, provider, appContext.cacheDir)
        } else {
            SystemSpeechSynthesizer(appContext, voice.language)
        }
    }

    val updates = UpdateChecker(httpClients, BuildConfig.VERSION_NAME)
    val updateDownloader = UpdateDownloader(appContext, applicationScope, BuildConfig.VERSION_NAME)

    val approvals = ToolApprovals()

    val deviceLock = DeviceLock(appContext, { assistantSettings.value?.lockGuard ?: LockGuard.BIOMETRIC })

    val conversations = ConversationRunner(
        chats, settings, completions, systemPrompt, tools, attachments, approvals, prompts,
        modelCatalog, GeneratedImages(attachments, httpClients), memories, skills, applicationScope, deviceLock,
    )

    private val incognitoConversations = ConversationRunner(
        incognitoChats, settings, completions, systemPrompt, tools, incognitoAttachments, approvals, prompts,
        modelCatalog, GeneratedImages(incognitoAttachments, httpClients), memories, skills, applicationScope, deviceLock, incognito = true,
    )

    fun chatSpace(incognito: Boolean): ChatSpace =
        if (incognito) ChatSpace(incognitoChats, incognitoConversations, incognitoAttachments) else ChatSpace(chats, conversations, attachments)

    init {
        applicationScope.launch {
            settings.settings.map { it.tools.mcpServers }.distinctUntilChanged().collect(mcp::sync)
        }
        applicationScope.launch {
            settings.settings.map { it.tools.subagents.atOnce }.distinctUntilChanged().collect { phoneControl.screens.limit = it + 1 }
        }
        applicationScope.launch {
            settings.settings.map { it.tools.phoneUse }.distinctUntilChanged().collect { phoneUse ->
                phoneControl.session.settings.value = phoneUse
                if (!phoneUse.hasBackground || phoneUse.power != phoneServer.power) phoneControl.screens.closeAll()
                phoneServer.use(phoneUse.power)
            }
        }
        applicationScope.launch {
            conversations.drafts.collect { drafts ->
                drafts.forEach { (chatId, draft) ->
                    val awaiting = draft.toolCalls.firstOrNull { it.id == draft.awaitingCallId }
                    if (awaiting != null && !phoneControl.isSentToBackground(chatId) && awaiting.drivesPhone(phoneControl.session.settings.value)) phoneControl.session.begin(chatId)
                }
                val active = phoneControl.session.chatId.value
                if (active != null && active !in drafts) phoneControl.session.end()
                phoneControl.forgetSentToBackground(keep = drafts.keys + incognitoConversations.drafts.value.keys)
            }
        }
        listOf(chatSpace(incognito = false), chatSpace(incognito = true)).forEach { space ->
            space.runner.subagents.lastPicture = { chatId -> lastPicture(chatId, space.attachments) }
            applicationScope.launch { ScreenKeeper(phoneControl.screens, space.runner, space.chats).run() }
        }
        listOf(conversations, incognitoConversations).forEach { runner ->
            applicationScope.launch {
                runner.activity.map { it.isNotEmpty() }.distinctUntilChanged().collect { busy ->
                    if (busy) withContext(Dispatchers.Main) { BackgroundWorkService.start(appContext) }
                }
            }
        }
        applicationScope.launch(Dispatchers.IO) { incognitoDirectory.deleteRecursively() }
    }

    private suspend fun lastPicture(chatId: String, store: AttachmentStore): Attachment? {
        val screens = phoneControl.screens
        val frame = screens.open.value[chatId]?.preview() ?: screens.lastFrames.value[chatId] ?: return null
        val jpeg = ByteArrayOutputStream().also { frame.compress(Bitmap.CompressFormat.JPEG, PICTURE_QUALITY, it) }.toByteArray()
        return store.importBytes("screen.jpg", jpeg, forModel = true)
    }

    private companion object {
        const val PICTURE_QUALITY = 85
        const val FILE_STAGING_DIR = "file-staging"
        const val UPLOADS_DIR = "uploads"
        const val MODEL_CATALOG_DIR = "model-catalog"
        const val SKILLS_DIR = "skills"
        const val INCOGNITO_DIR = "incognito"
        const val REVISIONS_DIR = "revisions"
    }
}
