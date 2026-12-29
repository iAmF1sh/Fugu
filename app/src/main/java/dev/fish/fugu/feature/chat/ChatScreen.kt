package dev.fish.fugu.feature.chat

import android.Manifest
import dev.fish.fugu.feature.phoneuse.OwnScreenPill
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import dev.fish.fugu.feature.models.ModelPickerSheet
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.rounded.Add
import com.composables.icons.materialsymbols.rounded.Close
import com.composables.icons.materialsymbols.rounded.Push_pin
import dev.fish.fugu.App
import dev.fish.fugu.R
import dev.fish.fugu.assistant.AttachMenuLayer
import dev.fish.fugu.assistant.AttachMenuState
import dev.fish.fugu.assistant.AttachPage
import dev.fish.fugu.data.changes.ReplyChanges
import dev.fish.fugu.data.settings.AttachMenuStyle
import dev.fish.fugu.data.settings.ChangesStyle
import dev.fish.fugu.data.settings.ChatHeaderStyle
import dev.fish.fugu.data.settings.TypingStyle
import dev.fish.fugu.conversation.ApprovalDecision
import dev.fish.fugu.feature.chat.lightbox.LightboxHost
import dev.fish.fugu.ui.components.AgentAvatar
import dev.fish.fugu.ui.components.appViewModel
import dev.fish.fugu.ui.navigation.SlideBackHandler
import dev.fish.fugu.data.files.LibraryLocation
import dev.fish.fugu.ui.text.QuoteMarks
import dev.fish.fugu.ui.text.UiText
import dev.fish.fugu.ui.text.asString
import dev.fish.fugu.ui.text.resolve
import dev.fish.fugu.voice.DictationState
import dev.fish.fugu.voice.DictationViewModel
import dev.fish.fugu.ui.avatar.AvatarHandoff
import dev.fish.fugu.ui.avatar.KnockoutStage
import dev.fish.fugu.ui.avatar.ProvideAgentLook
import dev.fish.fugu.ui.avatar.TypingAttention
import dev.fish.fugu.ui.avatar.knockoutArea
import dev.fish.fugu.ui.avatar.knockoutObstacle
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    chatId: String?,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenFolder: (LibraryLocation) -> Unit,
    onOpenSubagent: (chatId: String, incognito: Boolean) -> Unit,
    onOpenScreens: (familyId: String, selected: String?, incognito: Boolean) -> Unit,
    focusMessageId: String? = null,
) {
    var incognito by rememberSaveable { mutableStateOf(false) }
    val viewModel = appViewModel(key = "chat-$chatId-$incognito") { container ->
        val space = container.chatSpace(incognito)
        ChatViewModel(
            chatId, focusMessageId, space.chats, space.runner, space.attachments, container.approvals, container.prompts, container.settings,
            container.modelCatalog, container.applicationScope, container::newSpeechSynthesizer, history = container.fileHistory,
            rollback = container.changeRollback, incognito = incognito,
        )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (chatId != null && state.parentChatId != null) {
        SubagentScreen(chatId, incognito, onBack, onOpenChat, onOpenFolder, onOpenScreen = { family, id -> onOpenScreens(family, id, incognito) })
        return
    }
    val subagents by viewModel.subagents.collectAsStateWithLifecycle()
    val screenContext = LocalContext.current
    val phoneScreens = remember(screenContext) { (screenContext.applicationContext as App).container.phoneControl.screens }
    val openScreens by phoneScreens.open.collectAsStateWithLifecycle()
    val lastFrames by phoneScreens.lastFrames.collectAsStateWithLifecycle()
    val mainScreen = if (state.chatId in openScreens) 1 else 0
    val showScreen: (String?) -> Unit = { selected -> state.chatId?.let { onOpenScreens(it, selected, state.incognito) } }
    var openedSubagents by rememberSaveable { mutableStateOf<String?>(null) }
    val error by viewModel.errors.collectAsStateWithLifecycle()
    val speechError by viewModel.speechError.collectAsStateWithLifecycle()
    val speakingId by viewModel.speakingId.collectAsStateWithLifecycle()
    val changes by viewModel.changes.collectAsStateWithLifecycle()
    var reviewing by remember { mutableStateOf<String?>(null) }
    var lastReviewed by remember { mutableStateOf<String?>(null) }
    if (reviewing != null) lastReviewed = reviewing
    val prompt by viewModel.pendingPrompt.collectAsStateWithLifecycle()
    val snackbarHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf(viewModel.draft()) }
    val updateInput = { text: String ->
        input = text
        viewModel.saveDraft(text)
    }
    var pickingModel by rememberSaveable { mutableStateOf(false) }
    var showingContext by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var stashedDraft by rememberSaveable { mutableStateOf("") }
    var reverting by rememberSaveable { mutableStateOf(false) }
    val attachMenu = remember { AttachMenuState() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val library = (context.applicationContext as App).container.library
    val forkTitle = stringResource(R.string.chat_fork_title, state.title.asString())
    val typingAttention = remember { TypingAttention() }
    val knockout = remember { KnockoutStage() }
    val handoff = remember { AvatarHandoff() }
    val sendEntrance = remember { SendEntrance() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { knockout.abort() }
    val hasMessages = state.messages.isNotEmpty()
    val density = LocalDensity.current
    var composerHeight by remember { mutableStateOf(ComposerClearance) }
    LaunchedEffect(hasMessages) {
        if (chatId == null && hasMessages && !knockout.isPlaying) handoff.play()
    }
    val subagentGroups = remember(state.messages, subagents) { SubagentList.groups(state.messages, subagents) }
    val currentSubagents = remember(state.messages, subagents) { SubagentList.current(state.messages, subagents) }
    val dockedSubagents = when (val group = openedSubagents) {
        null, CURRENT_SUBAGENTS -> currentSubagents
        ALL_SUBAGENTS -> subagents.asReversed()
        else -> subagentGroups[group].orEmpty()
    }
    if (dockedSubagents.isEmpty()) openedSubagents = null
    val openSubagent = { id: String -> onOpenSubagent(id, state.incognito) }
    val subagentLinks = remember(subagentGroups, subagents) {
        SubagentLinks(
            groups = subagentGroups,
            onOpenGroup = { replyId -> subagentGroups[replyId].orEmpty().let { group -> if (group.size == 1) openSubagent(group.single().id) else openedSubagents = replyId } },
        )
    }
    BackHandler(enabled = openedSubagents != null) { openedSubagents = null }
    val pickAttachment = rememberAttachPicker(viewModel::attach)
    val composerFocus = remember { FocusRequester() }
    LaunchedEffect(editingId) {
        if (editingId != null) runCatching { composerFocus.requestFocus() }
    }
    val startEdit = { message: ChatItem.User ->
        if (editingId == null) stashedDraft = input
        editingId = message.id
        updateInput(message.content)
    }
    val finishEdit = {
        editingId = null
        updateInput(stashedDraft)
        stashedDraft = ""
    }
    val selectVersion = { messageId: String ->
        if (editingId != null) finishEdit()
        viewModel.selectVersion(messageId)
    }
    val openPanel = {
        keyboard?.hide()
        focusManager.clearFocus()
        attachMenu.open()
    }
    val compactAttachMenu: @Composable ColumnScope.(() -> Unit) -> Unit = { close ->
        CompactAttachItems(
            onSource = { source ->
                close()
                pickAttachment(source)
            },
            onAppFiles = {
                close()
                attachMenu.open(AttachPage.APP_FILES)
            },
        )
    }
    SlideBackHandler(enabled = attachMenu.isOpen, back = attachMenu.slide) {
        attachMenu.back()
        if (attachMenu.isOpen) attachMenu.slide.release()
    }
    BackHandler(enabled = editingId != null && !attachMenu.isOpen) { finishEdit() }
    var confirmingLeave by rememberSaveable { mutableStateOf(false) }
    val needsLeaveConfirmation = state.incognito && hasMessages
    val leave = { if (needsLeaveConfirmation) confirmingLeave = true else onBack() }
    BackHandler(enabled = needsLeaveConfirmation && editingId == null && !attachMenu.isOpen) { confirmingLeave = true }
    if (confirmingLeave) {
        IncognitoLeaveDialog(onConfirm = { confirmingLeave = false; onBack() }, onDismiss = { confirmingLeave = false })
    }
    val activity = LocalActivity.current
    val screenProtected = state.incognito && state.blockScreenshots
    DisposableEffect(screenProtected) {
        if (screenProtected) activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (screenProtected) activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    val dictationModel = appViewModel(key = "dictation-$chatId") { DictationViewModel(it.newVoiceRecorder(), it.transcriptions, it.settings, it.localSpeech) }
    val askMicrophone = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) dictationModel.start() else dictationModel.fail(UiText.Resource(R.string.dictation_error_microphone_denied))
    }
    val dictation = rememberDictationControls(
        model = dictationModel,
        onTranscript = {
            updateInput(appendDictated(input, it))
            viewModel.noteDictation()
        },
        onPermissionMissing = { askMicrophone.launch(Manifest.permission.RECORD_AUDIO) },
    )

    LaunchedEffect(error) {
        error?.let {
            snackbarHost.showSnackbar(it.resolve(context))
            viewModel.consumeError()
        }
    }

    speechError?.let { SpeechErrorDialog(it, onDismiss = viewModel::consumeSpeechError) }

    AnimatedVisibility(
        visible = reviewing != null,
        enter = slideInHorizontally { it / 3 } + fadeIn(),
        exit = slideOutHorizontally { it / 3 } + fadeOut(),
    ) {
        ChangesReview(
            changes = lastReviewed?.let(changes::get),
            loadDiff = viewModel::diffOf,
            plan = viewModel::planChanges,
            apply = viewModel::applyChanges,
            onClose = { reviewing = null },
        )
    }

    if (reverting) {
        RevertSheet(
            messages = state.messages.filterIsInstance<ChatItem.User>().asReversed(),
            onRevert = { id ->
                reverting = false
                viewModel.revert(id) { text -> updateInput(text) }
            },
            onDismiss = { reverting = false },
        )
    }

    if (pickingModel) {
        ModelPickerSheet(
            model = state.selection,
            agentId = state.agentId,
            onSelectModel = viewModel::selectModel,
            onSelectAgent = viewModel::selectAgent,
            onDismiss = { pickingModel = false },
        )
    }

    val contextMeter = state.context
    if (showingContext && contextMeter != null) {
        ContextSheet(contextMeter, load = viewModel::contextBreakdown, onChangeLimit = viewModel::setContextWindow, onDismiss = { showingContext = false })
    }

    val referenceNavigation = remember(onOpenChat, onOpenFolder) { ReferenceNavigation(onOpenChat, onOpenFolder) }
    val latestInput by rememberUpdatedState(input)
    val latestUpdateInput by rememberUpdatedState(updateInput)
    val quoteIntoComposer: (String) -> Unit = remember {
        { quote ->
            latestUpdateInput(QuoteMarks.appended(latestInput, quote))
            composerFocus.requestFocus()
        }
    }
    ProvideAgentLook(state.agentId) {
        LightboxHost {
            CompositionLocalProvider(LocalReferenceNavigation provides referenceNavigation, LocalQuoteSink provides quoteIntoComposer) {
                Box(Modifier.fillMaxSize()) {
                    val compactHeader = state.header == ChatHeaderStyle.COMPACT
                    val headerClearance = if (compactHeader) compactHeaderHeight() else 0.dp
                    val topBar: @Composable (Modifier) -> Unit = { barModifier ->
                        ChatTopBar(
                            title = state.title.asString(),
                            state = state,
                            onBack = leave,
                            onPickModel = { pickingModel = true },
                            onOpenContext = { showingContext = true },
                            onRename = viewModel::rename,
                            onDelete = { if (state.incognito) onBack() else { viewModel.delete(); onBack() } },
                            onLookChange = viewModel::setLook,
                            modifier = barModifier,
                            onToggleIncognito = { incognito = !incognito }.takeIf { chatId == null && !state.isStarted },
                            subagents = subagents,
                            onOpenSubagents = { openedSubagents = ALL_SUBAGENTS },
                        )
                    }
                    Scaffold(
                        topBar = { if (!compactHeader) topBar(Modifier) },
                        snackbarHost = { SnackbarHost(snackbarHost) },
                        contentWindowInsets = if (compactHeader) WindowInsets(0) else ScaffoldDefaults.contentWindowInsets,
                    ) { padding ->
                        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).imePadding().knockoutArea(knockout)) {
                            val isEmpty = state.messages.isEmpty()
                            if (!isEmpty) {
                                MessageList(
                                    messages = state.messages,
                                    showUsage = state.showTokenUsage,
                                    typing = state.typing,
                                    speakingId = speakingId,
                                    onRegenerate = viewModel::regenerate,
                                    onContinue = viewModel::continueReply,
                                    onToggleSpeech = viewModel::toggleSpeech,
                                    onSend = viewModel::send,
                                    onApproval = viewModel::respondToApproval,
                                    bottomPadding = composerHeight + COMPOSER_GAP + if (currentSubagents.isEmpty() && mainScreen == 0) 0.dp else PILL_HEIGHT + DOCK_GAP,
                                    topPadding = headerClearance,
                                    scrollButtonPadding = composerHeight,
                                    focusItemId = state.focusItemId,
                                    onFocusShown = viewModel::focusShown,
                                    avatarHandoff = handoff,
                                    sendEntrance = sendEntrance,
                                    onEdit = startEdit.takeUnless { state.isStreaming },
                                    onSelectVersion = selectVersion.takeUnless { state.isStreaming },
                                    onFork = { reply: ChatItem.Reply -> viewModel.fork(reply, forkTitle, onOpenChat) }.takeUnless { state.incognito },
                                    pinnedIds = state.pinnedIds.toSet(),
                                    onTogglePin = viewModel::togglePin,
                                    onLoadEarlier = viewModel::loadEarlier,
                                    changes = changes,
                                    changesStyle = state.changesStyle,
                                    onOpenChanges = { reviewing = it },
                                    subagents = subagentLinks,
                                )
                            }
                            if (isEmpty || handoff.isActive) {
                                ListeningConversation(
                                    dictation = dictation,
                                    modifier = Modifier.align(Alignment.Center).padding(top = headerClearance),
                                    interactive = isEmpty,
                                    typing = typingAttention,
                                    knockout = knockout,
                                    handoff = handoff,
                                )
                            }
                            val composerModifier = Modifier
                                .align(Alignment.BottomCenter)
                                .onSizeChanged { composerHeight = with(density) { it.height.toDp() } }
                                .knockoutObstacle(knockout, COMPOSER_OBSTACLE)
                                .background(MaterialTheme.colorScheme.surface)
                                .navigationBarsPadding()
                                .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp)
                            val asked = prompt
                            if (asked != null) {
                                PromptPanel(asked, onAnswer = { viewModel.answerPrompt(asked, it) }, modifier = composerModifier)
                            } else {
                                Column(composerModifier) {
                                    state.compactOffer?.let { used -> CompactOffer(used, onCompact = viewModel::compact, onDismiss = viewModel::dismissCompactOffer) }
                                    subagents.firstOrNull { it.approval != null }?.let { asking ->
                                        ApprovalCard(asking.approval!!, onDecision = { viewModel.respondToSubagent(asking, it) }, Modifier.padding(bottom = 8.dp), askedBy = asking.title)
                                    }
                                    if (editingId != null) EditBanner(onCancel = finishEdit)
                                    if (state.pinnedIds.isNotEmpty()) {
                                        PinnedBar(
                                            pinnedIds = state.pinnedIds,
                                            textOf = { id -> state.messages.textOf(id) },
                                            onJump = viewModel::jumpToPinned,
                                            onUnpin = viewModel::togglePin,
                                        )
                                    }
                                    ChatInput(
                                        text = input,
                                        onTextChange = updateInput,
                                        isStreaming = state.isStreaming,
                                        canSend = state.canSend(input),
                                        onSend = {
                                            val editing = editingId
                                            val builtin = SlashCommands.builtin(input)
                                            if (editing != null) {
                                                viewModel.edit(editing, input)
                                                finishEdit()
                                            } else if (builtin != null) {
                                                if (builtin == SlashCommands.COMPACT) viewModel.compact() else reverting = true
                                                updateInput("")
                                            } else {
                                                if (!state.isStreaming) sendEntrance.arm()
                                                viewModel.send(input)
                                                updateInput("")
                                            }
                                        },
                                        onStop = viewModel::stop,
                                        steerable = true,
                                        queue = QueueControls(
                                            items = state.queued,
                                            onEdit = { message -> viewModel.recallQueued(message.id)?.let { updateInput(if (input.isBlank()) it else "$input\n$it") } },
                                            onCancel = { message -> viewModel.discardQueued(message.id) },
                                        ),
                                        attachments = state.pendingAttachments,
                                        isImporting = state.isImporting,
                                        onAttach = openPanel.takeIf { state.attachMenu == AttachMenuStyle.PANEL },
                                        attachIcon = MaterialSymbols.Rounded.Add,
                                        attachMenu = compactAttachMenu.takeIf { state.attachMenu == AttachMenuStyle.COMPACT },
                                        onRemoveAttachment = viewModel::removeAttachment,
                                        onPasteImages = viewModel::attach,
                                        dictation = dictation,
                                        focusRequester = composerFocus,
                                        skills = rememberSlashCommands(),
                                        onLetterTyped = typingAttention::onLetter,
                                    )
                                }
                            }
                            if (openedSubagents != null) {
                                Box(Modifier.fillMaxSize().padding(bottom = composerHeight).pointerInput(Unit) { detectTapGestures { openedSubagents = null } })
                            }
                            FloatingSubagents(
                                subagents = dockedSubagents,
                                expanded = openedSubagents != null,
                                onExpand = { openedSubagents = CURRENT_SUBAGENTS },
                                actions = SubagentActions(onOpen = openSubagent, onStop = viewModel::stopSubagent, onStopAll = viewModel::stopSubagents, screens = openScreens, lastFrames = lastFrames, onShowScreen = showScreen),
                                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 12.dp, bottom = composerHeight + DOCK_GAP),
                            )
                            if (dockedSubagents.isEmpty()) {
                                OwnScreenPill(
                                    count = mainScreen,
                                    onClick = { showScreen(state.chatId) },
                                    modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = composerHeight + DOCK_GAP),
                                )
                            }
                            if (compactHeader) topBar(Modifier.align(Alignment.TopCenter))
                        }
                    }
                    AttachMenuLayer(
                        menu = attachMenu,
                        library = library,
                        onSource = { source ->
                            attachMenu.close()
                            pickAttachment(source)
                        },
                        onPickFiles = { files ->
                            attachMenu.close()
                            viewModel.attachFiles(files)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun MessageList(
    messages: List<ChatItem>,
    showUsage: Boolean,
    typing: TypingStyle,
    speakingId: String?,
    onRegenerate: ((ChatItem.Reply) -> Unit)?,
    onContinue: (() -> Unit)?,
    onToggleSpeech: (ChatItem.Reply) -> Unit,
    onSend: (String) -> Unit,
    onApproval: (ToolCallUi, ApprovalDecision) -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    bottomPadding: Dp = ComposerClearance,
    topPadding: Dp = 0.dp,
    scrollButtonPadding: Dp = bottomPadding,
    focusItemId: String? = null,
    onFocusShown: () -> Unit = {},
    avatarHandoff: AvatarHandoff? = null,
    sendEntrance: SendEntrance? = null,
    onEdit: ((ChatItem.User) -> Unit)? = null,
    onSelectVersion: ((String) -> Unit)? = null,
    onFork: ((ChatItem.Reply) -> Unit)? = null,
    pinnedIds: Set<String> = emptySet(),
    onTogglePin: ((String) -> Unit)? = null,
    onLoadEarlier: (() -> Unit)? = null,
    changes: Map<String, ReplyChanges> = emptyMap(),
    changesStyle: ChangesStyle = ChangesStyle.COMPACT,
    onOpenChanges: ((String) -> Unit)? = null,
    canSpeak: Boolean = true,
    subagents: SubagentLinks? = null,
    userHeader: (@Composable () -> Unit)? = null,
) {
    val handoffTargetId = if (avatarHandoff?.isActive == true) messages.firstOrNull { it is ChatItem.Reply }?.id else null
    val newestId = messages.lastOrNull()?.id
    val newestUserId = messages.lastOrNull { it is ChatItem.User }?.id
    val listState = rememberLazyListState()
    val anchor = rememberScrollAnchor(listState)
    val atBottom by remember(anchor) { derivedStateOf { anchor.isAtBottom } }
    val scope = rememberCoroutineScope()
    val flash = remember { Animatable(0f) }
    var flashing by remember { mutableStateOf<String?>(null) }
    var versionJump by remember { mutableStateOf<VersionJump?>(null) }
    val flashColor = MaterialTheme.colorScheme.primaryContainer
    LaunchedEffect(messages, versionJump) {
        val jump = versionJump ?: return@LaunchedEffect
        val index = messages.asReversed().indexOfFirst { it.id == jump.targetId }
        if (index >= 0) {
            listState.scrollToItem(index, -jump.offset)
            versionJump = null
        }
    }
    LaunchedEffect(focusItemId) {
        val target = focusItemId ?: return@LaunchedEffect
        val index = messages.asReversed().indexOfFirst { it.id == target }
        if (index >= 0) {
            listState.animateScrollToItem(index)
            flashing = target
            flash.snapTo(1f)
            flash.animateTo(0f, tween(FOCUS_FLASH_MS))
            flashing = null
        }
        onFocusShown()
    }
    Box(modifier) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp + topPadding, bottom = bottomPadding),
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.Bottom),
        ) {
            items(messages.asReversed(), key = { it.id }) { item ->
                val keepingPlace = remember(anchor, item.id) { anchor.keepingPlace(item.id) }
                val placed = Modifier
                    .animateItem(fadeOutSpec = null, placementSpec = null)
                    .then(anchor.shifted)
                    .then(if (item.id == newestId) keepingPlace else Modifier)
                    .then(
                        if (item.id == flashing) {
                            Modifier.drawBehind {
                                drawRoundRect(flashColor.copy(alpha = flash.value), cornerRadius = CornerRadius(FOCUS_CORNER.toPx()))
                            }
                        } else {
                            Modifier
                        },
                    )
                when (item) {
                    is ChatItem.User -> if (userHeader != null) {
                        Column(placed, horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            userHeader()
                            UserMessage(item)
                        }
                    } else UserMessage(
                        item,
                        placed.sentEntrance(sendEntrance, item.id == newestUserId, item.id),
                        pinned = item.id in pinnedIds,
                        onTogglePin = onTogglePin?.let { toggle -> { toggle(item.id) } },
                        onEdit = onEdit,
                        onSelectVersion = onSelectVersion?.let { select ->
                            { target ->
                                versionJump = listState.versionJump(from = item.id, target = target)
                                select(target)
                            }
                        },
                    )
                    is ChatItem.Compaction -> CompactionDivider(item, placed)
                    is ChatItem.SubagentNotice -> SubagentNoticeRow(item, subagents, placed)
                    is ChatItem.LoadEarlier -> LoadEarlierRow(onClick = { onLoadEarlier?.invoke() }, modifier = placed)
                    is ChatItem.Reply -> AssistantReply(
                        item,
                        showUsage = showUsage,
                        typing = typing,
                        isSpeaking = item.id == speakingId,
                        canSpeak = canSpeak,
                        onRegenerate = onRegenerate?.let { regenerate -> { regenerate(item) } },
                        onContinue = onContinue,
                        onToggleSpeech = { onToggleSpeech(item) },
                        onSend = onSend,
                        onApproval = onApproval,
                        modifier = placed,
                        avatarHandoff = avatarHandoff.takeIf { item.id == handoffTargetId },
                        onFork = onFork?.let { fork -> { fork(item) } },
                        pinned = item.id in pinnedIds,
                        onTogglePin = onTogglePin?.let { toggle -> { toggle(item.id) } },
                        changes = changes[item.id],
                        changesStyle = changesStyle,
                        onOpenChanges = onOpenChanges?.let { open -> { open(item.id) } },
                        subagents = subagents?.groups?.get(item.id).orEmpty(),
                        onOpenSubagents = { subagents?.onOpenGroup?.invoke(item.id) },
                    )
                }
            }
        }
        ScrollToBottomButton(
            visible = !atBottom,
            onClick = { scope.launch { listState.animateScrollToItem(0) } },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = scrollButtonPadding + SCROLL_BUTTON_MARGIN),
        )
    }
}

@Composable
private fun PinnedBar(
    pinnedIds: List<String>,
    textOf: (String) -> String,
    onJump: (String) -> Unit,
    onUnpin: (String) -> Unit,
) {
    var index by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(pinnedIds) {
        if (index > pinnedIds.lastIndex) index = 0
    }
    val currentId = pinnedIds.getOrNull(index) ?: return
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .clickable {
                val next = (index + 1) % pinnedIds.size
                index = next
                onJump(pinnedIds[next])
            }
            .padding(start = 16.dp),
    ) {
        Icon(MaterialSymbols.Rounded.Push_pin, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f).padding(start = 8.dp, top = 6.dp, bottom = 6.dp)) {
            Text(
                stringResource(R.string.pinned_bar, index + 1, pinnedIds.size),
                style = MaterialTheme.typography.labelLarge,
                color = color,
            )
            Text(
                textOf(currentId).take(PINNED_PREVIEW_CHARS),
                style = MaterialTheme.typography.bodySmall,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = { onUnpin(currentId) }, modifier = Modifier.size(40.dp)) {
            Icon(MaterialSymbols.Rounded.Close, contentDescription = stringResource(R.string.unpin), tint = color, modifier = Modifier.size(20.dp))
        }
    }
}

private fun List<ChatItem>.textOf(messageId: String): String =
    firstOrNull { it.id == messageId }?.let { item ->
        when (item) {
            is ChatItem.User -> item.content
            is ChatItem.Compaction, ChatItem.LoadEarlier -> ""
            is ChatItem.SubagentNotice -> item.title
            is ChatItem.Reply -> item.end?.fullText ?: item.parts.filterIsInstance<ReplyPart.Text>().joinToString(" ") { it.content }
        }
    }.orEmpty().replace('\n', ' ').trim()

@Composable
fun EmptyConversation(
    modifier: Modifier = Modifier,
    avatarSize: Dp = 96.dp,
    style: TextStyle = MaterialTheme.typography.displaySmallEmphasized,
    interactive: Boolean = false,
    typing: TypingAttention? = null,
    listeningLevel: Float? = null,
    knockout: KnockoutStage? = null,
    handoff: AvatarHandoff? = null,
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp)) {
        AgentAvatar(
            isWorking = false,
            size = avatarSize,
            modifier = handoff?.avatarModifier() ?: Modifier,
            interactive = interactive,
            typing = typing,
            listeningLevel = listeningLevel,
            knockout = knockout,
        )
        Text(
            rememberGreeting(),
            style = style,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = GREETING_MARGIN)
                .knockoutObstacle(knockout, GREETING_OBSTACLE)
                .graphicsLayer { alpha = handoff?.greetingAlpha ?: 1f },
        )
    }
}

private const val CURRENT_SUBAGENTS = "current"
private const val ALL_SUBAGENTS = "all"
private val DOCK_GAP = 4.dp

private class VersionJump(val targetId: String, val offset: Int)

private fun LazyListState.versionJump(from: String, target: String): VersionJump? =
    layoutInfo.visibleItemsInfo.firstOrNull { it.key == from }?.let { VersionJump(target, it.offset) }

@Composable
private fun ListeningConversation(
    dictation: DictationControls,
    modifier: Modifier = Modifier,
    interactive: Boolean,
    typing: TypingAttention? = null,
    knockout: KnockoutStage? = null,
    handoff: AvatarHandoff? = null,
) {
    val listeningLevel = if (dictation.state is DictationState.Recording) {
        dictation.levels.value.lastOrNull() ?: 0f
    } else {
        null
    }
    EmptyConversation(
        modifier = modifier,
        interactive = interactive,
        typing = typing,
        listeningLevel = listeningLevel,
        knockout = knockout,
        handoff = handoff,
    )
}

private const val FOCUS_FLASH_MS = 1_600
private const val PINNED_PREVIEW_CHARS = 40
private val FOCUS_CORNER = 20.dp
private val SCROLL_BUTTON_MARGIN = 12.dp
private val COMPOSER_GAP = 8.dp

private const val GREETING_OBSTACLE = "greeting"
private val GREETING_MARGIN = 32.dp
private const val COMPOSER_OBSTACLE = "composer"

private val ComposerClearance = 104.dp
