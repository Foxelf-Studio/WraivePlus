package moye.wear.wraive.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.content.FileProvider
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import moye.wear.wraive.AppGraph
import moye.wear.wraive.ui.tr
import moye.wear.wraive.audio.SpeechController
import moye.wear.wraive.compat.DeviceCompatibility
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.BuildConfig
import moye.wear.wraive.network.BalanceClient
import moye.wear.wraive.network.UpdateCheckResult
import moye.wear.wraive.network.UpdateChecker
import moye.wear.wraive.network.UpdateInfo
import moye.wear.wraive.ui.components.UpdateNoticeDialog
import moye.wear.wraive.network.BalanceState
import moye.wear.wraive.model.AttachmentKind
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.components.LocalWearBackAction
import moye.wear.wraive.ui.components.WearSelectionDialog
import moye.wear.wraive.ui.screens.AppearanceScreen
import moye.wear.wraive.ui.screens.AboutScreen
import moye.wear.wraive.ui.screens.SettingsSection
import moye.wear.wraive.ui.screens.AssistantsScreen
import moye.wear.wraive.ui.screens.BackupScreen
import moye.wear.wraive.ui.screens.ChatScreen
import moye.wear.wraive.ui.screens.ChatTimelineScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import moye.wear.wraive.ui.screens.CloudBackupScreen
import moye.wear.wraive.ui.screens.ConversationActionsScreen
import moye.wear.wraive.ui.screens.ConversationsScreen
import moye.wear.wraive.ui.screens.GlobalSearchScreen
import moye.wear.wraive.ui.screens.MainMenuScreen
import moye.wear.wraive.ui.screens.McpServersScreen
import moye.wear.wraive.ui.screens.MemoriesScreen
import moye.wear.wraive.ui.screens.NetworkProxyScreen
import moye.wear.wraive.ui.screens.MessageActionsScreen
import moye.wear.wraive.ui.screens.ProvidersScreen
import moye.wear.wraive.ui.screens.ProviderDetailsScreen
import moye.wear.wraive.ui.screens.PromptTransformsScreen
import moye.wear.wraive.ui.screens.QuickPhrasesScreen
import moye.wear.wraive.ui.screens.SearchProvidersScreen
import moye.wear.wraive.ui.screens.SettingsScreen
import moye.wear.wraive.ui.screens.RequestLogsScreen
import moye.wear.wraive.ui.screens.UsageStatsScreen
import moye.wear.wraive.ui.screens.TranscriptionSettingsScreen
import moye.wear.wraive.ui.screens.TranslationScreen
import moye.wear.wraive.ui.screens.VoiceSettingsScreen
import moye.wear.wraive.ui.screens.WorldBookScreen
import java.io.File

@Composable
fun AppNavigation(graph: AppGraph) {
    val navController = rememberSwipeDismissableNavController()
    val backStackEntry by navController.currentBackStackEntryFlow.collectAsState(
        initial = navController.currentBackStackEntry
    )
    val canGoBack = remember(backStackEntry) { navController.previousBackStackEntry != null }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val modelRequired = tr("请先为助手选择模型")
    val copied = tr("已复制")
    val shareImage = tr("分享图片")
    val modelCount = tr("已获取 %d 个模型")
    val speechExample = tr("你好，我是 Wraive。")
    val providers by graph.repository.providers.collectAsStateWithLifecycle()
    val models by graph.repository.models.collectAsStateWithLifecycle()
    val assistants by graph.repository.assistants.collectAsStateWithLifecycle()
    val conversations by graph.repository.conversations.collectAsStateWithLifecycle()
    val memories by graph.repository.memories.collectAsStateWithLifecycle()
    val worldBooks by graph.repository.worldBookEntries.collectAsStateWithLifecycle()
    val quickPhrases by graph.repository.quickPhrases.collectAsStateWithLifecycle()
    val searchProviders by graph.repository.searchProviders.collectAsStateWithLifecycle()
    val mcpServers by graph.repository.mcpServers.collectAsStateWithLifecycle()
    val promptTransforms by graph.repository.promptTransforms.collectAsStateWithLifecycle()
    val speechConfig by graph.repository.speechConfig.collectAsStateWithLifecycle()
    val requestLogs by graph.repository.requestLogs.collectAsStateWithLifecycle()
    val cloudBackup by graph.repository.cloudBackupConfig.collectAsStateWithLifecycle()
    val networkProxy by graph.repository.networkProxyConfig.collectAsStateWithLifecycle()
    val transcriptionConfig by graph.repository.transcriptionConfig.collectAsStateWithLifecycle()
    val preferences by graph.preferences.preferences.collectAsStateWithLifecycle()
    // Wear Navigation's API 36+ back handler is disabled along with swipe-to-dismiss, so
    // provide one whenever the gesture is unavailable (unsupported device or turned off).
    val swipeBackEnabled =
        DeviceCompatibility.supportsSwipeToDismiss && !preferences.blockSwipeBack
    BackHandler(enabled = canGoBack && !swipeBackEnabled) {
        navController.popBackStack()
    }
    val generating by graph.chatEngine.generatingConversationIds.collectAsStateWithLifecycle()
    var pendingUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    LaunchedEffect(Unit) {
        val prefs = graph.preferences.preferences.value
        val now = System.currentTimeMillis()
        if (now - prefs.lastUpdateCheckAt < 6 * 60 * 60 * 1000L) return@LaunchedEffect
        val result = UpdateChecker.fetch(graph.httpClient)
        if (result == UpdateCheckResult.Unreachable) return@LaunchedEffect
        graph.preferences.update { it.copy(lastUpdateCheckAt = now) }
        if (result !is UpdateCheckResult.Available) return@LaunchedEffect
        val info = result.info
        if (
            UpdateChecker.isNewer(info.version, BuildConfig.VERSION_NAME) &&
            info.version != prefs.ignoredUpdateVersion
        ) {
            pendingUpdate = info
        }
    }
    var openAboutAfterUpdateExit by remember { mutableStateOf(false) }
    UpdateNoticeDialog(
        visible = pendingUpdate != null,
        version = pendingUpdate?.version.orEmpty(),
        notes = pendingUpdate?.notes.orEmpty(),
        onOpenAbout = {
            openAboutAfterUpdateExit = true
            pendingUpdate = null
        },
        onIgnore = {
            pendingUpdate?.let { info ->
                graph.preferences.update { it.copy(ignoredUpdateVersion = info.version) }
            }
            pendingUpdate = null
        },
        onDismiss = { pendingUpdate = null },
        onClosed = {
            if (openAboutAfterUpdateExit) {
                openAboutAfterUpdateExit = false
                navController.navigate(Routes.ABOUT)
            }
        }
    )
    val temporaryConversations = remember { mutableStateMapOf<String, Conversation>() }
    // Keep each conversation's list state above the NavHost so entering message actions
    // cannot destroy the scroll anchor.
    val chatListStates = remember { mutableMapOf<String, LazyListState>() }
    val chatScrollAnchors = remember { mutableStateMapOf<String, Pair<Int, Int>>() }
    var selectedMessage by remember { mutableStateOf<ChatMessage?>(null) }
    // A search result carries the stable message id, not a list offset. The target
    // survives the route transition and is consumed only by the matching chat.
    var pendingSearchTarget by remember { mutableStateOf<SearchTarget?>(null) }
    var searchOpenGeneration by remember { mutableIntStateOf(0) }
    var autoOpenAssistantSetup by remember { mutableStateOf(false) }
    var fetchingModelsFor by remember { mutableStateOf<String?>(null) }
    val speech = remember { SpeechController(context, graph.httpClient, graph.gson) }
    DisposableEffect(Unit) { onDispose { speech.close() } }

    val readyProviderIds = providers
        .filter { it.enabled && it.baseUrl.isNotBlank() }
        .mapTo(mutableSetOf(), ProviderConfig::id)
    val readyModels = models.filter { it.enabled && it.providerId in readyProviderIds }
    val readyAssistants = assistants.filter { assistant ->
        assistant.model?.let { selected ->
            readyModels.any { it.providerId == selected.providerId && it.id == selected.modelId }
        } == true
    }
    val dataLoaded by graph.repository.loaded.collectAsStateWithLifecycle()
    // Do not flash "connect a provider" while the first database read is still running.
    val newConversationHint = when {
        !dataLoaded -> null
        readyModels.isEmpty() -> "先连接模型服务"
        readyAssistants.isEmpty() -> "先为助手选择模型"
        else -> null
    }
    LaunchedEffect(Unit) {
        if (!graph.repository.loaded.value) {
            delay(3_000)
            if (!graph.repository.loaded.value) graph.repository.refresh()
        }
    }
    var choosingAssistant by remember { mutableStateOf(false) }
    var newConversationTemporary by remember { mutableStateOf(false) }
    var newConversationQuickAsk by remember { mutableStateOf(false) }

    fun openNewConversation(assistantId: String, temporary: Boolean, quickAsk: Boolean = false) {
        val assistant = assistants.firstOrNull { it.id == assistantId } ?: return
        if (assistant.model == null) {
            Toast.makeText(context, modelRequired, Toast.LENGTH_SHORT).show()
            navController.navigate(Routes.ASSISTANTS)
            return
        }
        scope.launch {
            val conversation = graph.chatEngine.createConversation(
                assistant.id,
                temporary,
                quickAsk = quickAsk
            )
            if (temporary) temporaryConversations[conversation.id] = conversation
            chatScrollAnchors.remove(conversation.id)
            chatListStates.remove(conversation.id)
            navController.navigate("${Routes.CHAT}/${conversation.id}") {
                popUpTo(Routes.HOME)
            }
            if (temporary) {
                // A timeline or message actions page can dispose the chat UI
                // without removing its back-stack entry. Keep the session alive.
                navController.currentBackStackEntry?.lifecycle?.addObserver(LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_DESTROY) {
                        graph.chatEngine.discardTemporary(conversation.id)
                        temporaryConversations.remove(conversation.id)
                        chatListStates.remove(conversation.id)
                        chatScrollAnchors.remove(conversation.id)
                    }
                })
            }
        }
    }

    fun openConversation(
        id: String,
        searchMessageId: String? = null,
        searchPageLimit: Int? = null
    ) {
        // Opening from the list starts a fresh reading position at the newest message.
        // A global-search result carries a stable id and a page size calculated from
        // storage, so older pages are present before ChatScreen resolves the row.
        chatScrollAnchors.remove(id)
        chatListStates.remove(id)
        searchOpenGeneration++
        pendingSearchTarget = searchMessageId?.let {
            SearchTarget(id, it, searchPageLimit, searchOpenGeneration)
        }
        navController.navigate("${Routes.CHAT}/$id")
    }

    fun startConversation(temporary: Boolean, quickAsk: Boolean = false) {
        when {
            readyModels.isEmpty() -> navController.navigate(Routes.PROVIDERS)
            readyAssistants.isEmpty() -> navController.navigate(Routes.ASSISTANTS)
            readyAssistants.size == 1 -> {
                openNewConversation(readyAssistants.first().id, temporary, quickAsk)
            }
            else -> {
                newConversationTemporary = temporary
                newConversationQuickAsk = quickAsk
                choosingAssistant = true
            }
        }
    }

    fun deleteConversation(conversation: Conversation) {
        scope.launch {
            graph.repository.deleteConversation(conversation.id)
            graph.draftStore.clear(conversation.id)
            chatListStates.remove(conversation.id)
            chatScrollAnchors.remove(conversation.id)
            if (navController.currentDestination?.route == "${Routes.CONVERSATION_ACTIONS}/{conversationId}") {
                navController.popBackStack()
            }
        }
    }

    CompositionLocalProvider(LocalWearBackAction provides { navController.popBackStack() }) {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = Routes.HOME,
            userSwipeEnabled = swipeBackEnabled && !SwipeBackGuard.isBlocked
        ) {
            composable(Routes.HOME) {
                ConversationsScreen(
                    conversations = conversations.filterNot(Conversation::archived),
                    generating = generating,
                    onOpen = { openConversation(it.id) },
                    onActions = { navController.navigate("${Routes.CONVERSATION_ACTIONS}/${it.id}") },
                    onDelete = ::deleteConversation,
                    onMenu = { navController.navigate(Routes.MENU) },
                    onNewConversation = { startConversation(false) },
                    newConversationHint = newConversationHint,
                    onSearch = { navController.navigate(Routes.GLOBAL_SEARCH) }
                )
            }
            composable(Routes.MENU) {
                // Read state inside the destination. The navigation graph retains its builder.
                val selectedId = preferences.balanceProviderId
                val balanceProvider = remember(selectedId, conversations, assistants, models, providers) {
                    providers.firstOrNull { it.enabled && it.id == selectedId } ?: run {
                        val latest = conversations.filterNot { it.archived }.maxByOrNull { it.updatedAt }
                        val assistant = assistants.firstOrNull { it.id == latest?.assistantId } ?: assistants.firstOrNull()
                        val ref = assistant?.model
                        val model = models.firstOrNull { it.id == ref?.modelId && it.providerId == ref.providerId }
                            ?: models.firstOrNull { it.id == ref?.modelId }
                        providers.firstOrNull { it.id == model?.providerId }
                    }
                }
                val balance = rememberMenuBalance(balanceProvider)
                MainMenuScreen(
                    onNewTemporaryConversation = { startConversation(true) },
                    onOpenArchive = { navController.navigate(Routes.ARCHIVE) },
                    onOpenModelsAndAssistants = { navController.navigate(Routes.settings(SettingsSection.MODELS)) },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                    onOpenGlobalSearch = { navController.navigate(Routes.GLOBAL_SEARCH) },
                    onOpenTranslate = { navController.navigate(Routes.TRANSLATE) },
                    balanceProviderName = balanceProvider?.name,
                    balanceState = balance.value,
                    onRefreshBalance = balance.refresh,
                    providers = providers.filter { it.enabled },
                    selectedBalanceProviderId = balanceProvider?.id.orEmpty(),
                    onSelectBalanceProvider = { id ->
                        graph.preferences.update { it.copy(balanceProviderId = id) }
                    }
                )
            }
            composable(Routes.ARCHIVE) {
                ConversationsScreen(
                    conversations = conversations.filter(Conversation::archived),
                    archived = true,
                    generating = generating,
                    onOpen = { openConversation(it.id) },
                    onActions = {
                        navController.navigate("${Routes.CONVERSATION_ACTIONS}/${it.id}")
                    },
                    onDelete = ::deleteConversation
                )
            }
            composable("${Routes.CONVERSATION_ACTIONS}/{conversationId}") { entry ->
                val id = entry.arguments?.getString("conversationId")
                val conversation = conversations.firstOrNull { it.id == id }
                if (conversation == null) {
                    WearListScreen("会话不存在") {}
                } else {
                    ConversationActionsScreen(
                        conversation = conversation,
                        onRename = { title ->
                            scope.launch {
                                graph.repository.upsertConversation(
                                    conversation.copy(title = title, updatedAt = System.currentTimeMillis())
                                )
                            }
                        },
                        onPin = {
                            scope.launch {
                                graph.repository.upsertConversation(
                                    conversation.copy(pinned = !conversation.pinned)
                                )
                                navController.popBackStack()
                            }
                        },
                        onArchive = {
                            scope.launch {
                                graph.repository.upsertConversation(
                                    conversation.copy(archived = !conversation.archived)
                                )
                                navController.popBackStack()
                            }
                        },
                        exportMarkdown = { output ->
                            graph.conversationExporter.markdown(conversation, output)
                        },
                        exportHtml = { output ->
                            graph.conversationExporter.html(conversation, output)
                        },
                        onDelete = { deleteConversation(conversation) }
                    )
                }
            }
            composable("${Routes.CHAT}/{conversationId}") { entry ->
                val id = entry.arguments?.getString("conversationId")
                val conversation = conversations.firstOrNull { it.id == id }
                    ?: id?.let(temporaryConversations::get)
                if (conversation == null) {
                    WearListScreen("会话不存在") {}
                } else {
                    val listState = remember(conversation.id) {
                        chatListStates.getOrPut(conversation.id) { LazyListState() }
                    }
                    val currentSearchTarget = pendingSearchTarget
                        ?.takeIf { it.conversationId == conversation.id }
                    var messageLimit by rememberSaveable(conversation.id) {
                        mutableIntStateOf(
                            maxOf(INITIAL_MESSAGE_LIMIT, currentSearchTarget?.pageLimit ?: INITIAL_MESSAGE_LIMIT)
                        )
                    }
                    LaunchedEffect(conversation.id, currentSearchTarget?.pageLimit) {
                        currentSearchTarget?.pageLimit?.let { targetLimit ->
                            messageLimit = maxOf(messageLimit, targetLimit)
                        }
                    }
                    val messageFlow = remember(graph.chatEngine, conversation.id, messageLimit) {
                        val requestedLimit = messageLimit
                        graph.chatEngine.observeMessages(conversation.id, requestedLimit)
                            .map { LoadedChatPage(requestedLimit, it) }
                    }
                    val initialMessages = remember(conversation.id, messageLimit) {
                        graph.chatEngine.cachedMessages(conversation.id, messageLimit)
                    }
                    val page by messageFlow.collectAsState(
                        initial = LoadedChatPage(
                            if (initialMessages == null) null else messageLimit,
                            initialMessages.orEmpty()
                        )
                    )
                    val messages = page.messages
                    val pageReady = page.limit == messageLimit
                    val openedAt = remember(conversation.id) { System.currentTimeMillis() }
                    var autoSpokenId by remember(conversation.id) { mutableStateOf<String?>(null) }
                    LaunchedEffect(messages.lastOrNull()?.id, preferences.autoSpeakReplies) {
                        val latest = messages.lastOrNull()
                        if (
                            preferences.autoSpeakReplies &&
                            latest?.role == MessageRole.ASSISTANT &&
                            latest.status == MessageStatus.COMPLETE &&
                            latest.updatedAt >= openedAt &&
                            latest.id != autoSpokenId &&
                            latest.content.isNotBlank()
                        ) {
                            autoSpokenId = latest.id
                            speech.speak(latest.content, speechConfig) { context.showError(it) }
                        }
                    }
                    ChatScreen(
                        conversation = conversation,
                        assistantName = assistants.firstOrNull { it.id == conversation.assistantId }
                            ?.name.orEmpty(),
                        initialReasoningEnabled = assistants.firstOrNull { it.id == conversation.assistantId }
                            ?.reasoningEnabled ?: false,
                        onReasoningOverrideChange = { enabled ->
                            if (conversation.temporary) {
                                val current = temporaryConversations[conversation.id] ?: conversation
                                temporaryConversations[conversation.id] = current.copy(quickAsk = false, reasoningOverride = enabled)
                            } else scope.launch {
                                graph.chatEngine.setReasoningOverride(conversation, enabled)
                            }
                        },
                        initialReasoningEffort = assistants.firstOrNull { it.id == conversation.assistantId }
                            ?.reasoningEffort ?: moye.wear.wraive.model.ReasoningEffort.HIGH,
                        onReasoningEffortChange = { effort ->
                            if (conversation.temporary) {
                                val current = temporaryConversations[conversation.id] ?: conversation
                                temporaryConversations[conversation.id] = current.copy(
                                    quickAsk = if (effort != null) false else current.quickAsk,
                                    reasoningEffortOverride = effort
                                )
                            } else scope.launch {
                                graph.chatEngine.setReasoningEffortOverride(conversation, effort)
                            }
                        },
                        onEditLastUserMessage = { message, content ->
                            val active = if (conversation.temporary) {
                                temporaryConversations[conversation.id] ?: conversation
                            } else conversation
                            graph.chatEngine.editAndResendUserMessage(active, message, content)
                        },
                        onRegenerateLast = {
                            val active = if (conversation.temporary) {
                                temporaryConversations[conversation.id] ?: conversation
                            } else conversation
                            graph.chatEngine.regenerate(active)
                        },
                        messages = messages,
                        quickPhrases = quickPhrases,
                        generating = conversation.id in generating,
                        showReasoning = preferences.showReasoning,
                        markdownEnabled = preferences.markdownEnabled,
                        autoFocusInput = preferences.autoFocusInput,
                        readAttachment = graph.attachmentReader::read,
                        transcriptionConfig = transcriptionConfig,
                        startRecording = graph.transcriptionController::startRecording,
                        stopAndTranscribe = graph.transcriptionController::stopAndTranscribe,
                        cancelRecording = graph.transcriptionController::cancel,
                        onSend = { text, attachments ->
                            graph.chatEngine.send(conversation, text, attachments)
                        },
                        onSendWithReasoning = { text, attachments, enabled ->
                            graph.chatEngine.send(conversation, text, attachments, enabled)
                        },
                        onStop = { graph.chatEngine.cancel(conversation.id) },
                        onMessageActions = { message ->
                            selectedMessage = message
                            chatScrollAnchors[conversation.id] =
                                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                            navController.navigate("${Routes.MESSAGE_ACTIONS}/${conversation.id}")
                        },
                        draftStore = graph.draftStore,
                        hasOlderMessages = !pageReady || messages.size >= messageLimit,
                        onLoadOlderMessages = { if (pageReady) messageLimit += MESSAGE_PAGE_SIZE },
                        listState = listState,
                        scrollAnchor = chatScrollAnchors[conversation.id],
                        onScrollAnchorHandled = { chatScrollAnchors.remove(conversation.id) },
                        searchTargetMessageId = currentSearchTarget?.messageId,
                        searchTargetReady = pageReady && (currentSearchTarget?.pageLimit == null ||
                            messageLimit >= currentSearchTarget.pageLimit),
                        searchJumpResetToken = searchOpenGeneration,
                        onSearchTargetHandled = { targetId ->
                            val pending = pendingSearchTarget
                            if (pending?.conversationId == conversation.id && pending.messageId == targetId &&
                                pending.generation == searchOpenGeneration
                            ) {
                                pendingSearchTarget = null
                            }
                        },
                        minimalInputButtons = preferences.inputButtonsMinimal,
                        onDismissInputButtonsTip = if (preferences.inputButtonsTipDismissed) null else ({
                            graph.preferences.update { it.copy(inputButtonsTipDismissed = true) }
                        }),
                        onOpenTimeline = {
                            chatScrollAnchors[conversation.id] =
                                listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                            navController.navigate("${Routes.TIMELINE}/${conversation.id}") { launchSingleTop = true }
                        }
                    )
                }
            }
            composable("${Routes.TIMELINE}/{conversationId}") { entry ->
                val id = entry.arguments?.getString("conversationId") ?: return@composable
                val temporary = id in temporaryConversations
                ChatTimelineScreen(
                    loadMessages = {
                        if (temporary) graph.chatEngine.observeMessages(id).first()
                        else graph.repository.timelineMessages(id).map { round ->
                            ChatMessage(id = round.id, conversationId = id, role = MessageRole.USER,
                                content = round.snippet, createdAt = round.createdAt)
                        }
                    },
                    onSelect = { messageId ->
                        val generation = ++searchOpenGeneration
                        scope.launch {
                            val limit = if (temporary) null else
                                graph.repository.messagePageLimitFor(id, messageId, MESSAGE_PAGE_SIZE)
                            if (generation == searchOpenGeneration && navController.currentBackStackEntry == entry) {
                                chatScrollAnchors.remove(id)
                                pendingSearchTarget = SearchTarget(id, messageId, limit, generation)
                                navController.popBackStack()
                            }
                        }
                    }
                )
            }
            composable("${Routes.MESSAGE_ACTIONS}/{conversationId}") { entry ->
                val id = entry.arguments?.getString("conversationId")
                val conversation = conversations.firstOrNull { it.id == id }
                    ?: id?.let(temporaryConversations::get)
                val message = selectedMessage
                if (conversation == null || message == null) {
                    WearListScreen("消息不存在") {}
                } else {
                    MessageActionsScreen(
                        message = message,
                        showProvider = preferences.showProvider,
                        onCopy = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                                as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Wraive", message.content))
                            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                        },
                        onSpeak = {
                            speech.speak(message.content, speechConfig) { context.showError(it) }
                        },
                        onEdit = { content ->
                            val active = if (conversation.temporary) {
                                temporaryConversations[conversation.id] ?: conversation
                            } else conversation
                            graph.chatEngine.editAndResendUserMessage(active, message, content)
                            navController.popBackStack()
                        },
                        onBranch = {
                            scope.launch {
                                val branched = graph.chatEngine.branchConversation(
                                    conversation,
                                    message.id
                                )
                                openConversation(branched.id)
                            }
                        },
                        onRegenerate = {
                            graph.chatEngine.regenerate(conversation, message)
                            navController.popBackStack()
                        },
                        onShareImages = message.attachments
                            .filter { it.kind == AttachmentKind.IMAGE && it.uri.startsWith("file:") }
                            .takeIf(List<*>::isNotEmpty)
                            ?.let { attachments ->
                                {
                                    val uris = ArrayList(attachments.map { attachment ->
                                        val path = Uri.parse(attachment.uri).path
                                            ?: error("图片路径无效")
                                        FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.files",
                                            File(path)
                                        )
                                    })
                                    val intent = Intent(
                                        if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE
                                    ).apply {
                                        type = "image/*"
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        if (uris.size == 1) {
                                            putExtra(Intent.EXTRA_STREAM, uris.first())
                                        } else {
                                            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                                        }
                                    }
                                    context.startActivity(Intent.createChooser(intent, shareImage))
                                }
                            },
                        onDelete = {
                            scope.launch {
                                graph.repository.deleteMessage(message.id)
                                navController.popBackStack()
                            }
                        }
                    )
                }
            }
            composable(Routes.PROVIDERS) {
                ProvidersScreen(
                    providers = providers,
                    models = models,
                    gson = graph.gson,
                    shareCodec = graph.providerShareCodec,
                    onCreate = { provider ->
                        scope.launch {
                            graph.repository.upsertProvider(provider)
                            navController.navigate("${Routes.PROVIDER_DETAILS}/${provider.id}")
                        }
                    },
                    onOpen = { provider ->
                        navController.navigate("${Routes.PROVIDER_DETAILS}/${provider.id}")
                    }
                )
            }
            composable("${Routes.PROVIDER_DETAILS}/{providerId}") { entry ->
                val provider = providers.firstOrNull { it.id == entry.arguments?.getString("providerId") }
                if (provider == null) {
                    WearListScreen("供应商不存在") {}
                } else {
                    ProviderDetailsScreen(
                        provider = provider,
                        models = models.filter { it.providerId == provider.id },
                        fetchingModels = fetchingModelsFor == provider.id,
                        gson = graph.gson,
                        shareCodec = graph.providerShareCodec,
                        onSave = { provider ->
                            scope.launch { graph.repository.upsertProvider(provider) }
                        },
                        onDelete = {
                            scope.launch {
                                graph.repository.deleteProvider(provider.id)
                                navController.popBackStack()
                            }
                        },
                        onFetchModels = {
                            fetchingModelsFor = provider.id
                            scope.launch {
                                try {
                                    runCatching { graph.gateway.listModels(provider) }
                                        .onSuccess {
                                            graph.repository.replaceProviderModels(provider.id, it)
                                            Toast.makeText(
                                                context,
                                                modelCount.format(it.size),
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                        .onFailure { context.showError(it) }
                                } finally {
                                    fetchingModelsFor = null
                                }
                            }
                        },
                        onSaveModel = { model ->
                            val completesSetup = models.none { it.enabled }
                            scope.launch {
                                graph.repository.upsertModel(model)
                                if (completesSetup) {
                                    autoOpenAssistantSetup = true
                                    navController.navigate(Routes.ASSISTANTS)
                                }
                            }
                        },
                        onDeleteModel = { model ->
                            scope.launch { graph.repository.deleteModel(model) }
                        }
                    )
                }
            }
            composable(Routes.ASSISTANTS) {
                AssistantsScreen(
                    assistants = assistants,
                    providers = providers,
                    models = models,
                    searchProviders = searchProviders,
                    mcpServers = mcpServers,
                    worldBookEntries = worldBooks,
                    gson = graph.gson,
                    onSave = { assistant ->
                        val completesSetup = assistants.none { it.model != null }
                        scope.launch {
                            graph.repository.upsertAssistant(assistant)
                            if (completesSetup && assistant.model != null) {
                                navController.popBackStack(Routes.HOME, false)
                            }
                        }
                    },
                    onDelete = { scope.launch { graph.repository.deleteAssistant(it.id) } },
                    onOpenProviders = { navController.navigate(Routes.PROVIDERS) },
                    autoOpenSetup = autoOpenAssistantSetup,
                    onAutoOpenSetupHandled = { autoOpenAssistantSetup = false }
                )
            }
            (listOf<SettingsSection?>(null) + SettingsSection.entries).forEach { section ->
                composable(Routes.settings(section)) {
                    SettingsScreen(
                        section = section,
                        onSection = { navController.navigate(Routes.settings(it)) },
                        onAbout = { navController.navigate(Routes.ABOUT) },
                        onProviders = { navController.navigate(Routes.PROVIDERS) },
                        onAssistants = { navController.navigate(Routes.ASSISTANTS) },
                        onSearch = { navController.navigate(Routes.SEARCH) },
                        onMcp = { navController.navigate(Routes.MCP) },
                        onMemory = { navController.navigate(Routes.MEMORY) },
                        onWorldBook = { navController.navigate(Routes.WORLD_BOOK) },
                        onQuickPhrases = { navController.navigate(Routes.QUICK_PHRASES) },
                        onPromptTransforms = { navController.navigate(Routes.PROMPT_TRANSFORMS) },
                        onTranslate = { navController.navigate(Routes.TRANSLATE) },
                        onVoice = { navController.navigate(Routes.VOICE) },
                        onTranscription = { navController.navigate(Routes.TRANSCRIPTION) },
                        onGlobalSearch = { navController.navigate(Routes.GLOBAL_SEARCH) },
                        onStats = { navController.navigate(Routes.STATS) },
                        onNetworkProxy = { navController.navigate(Routes.NETWORK_PROXY) },
                        onBackup = { navController.navigate(Routes.BACKUP) },
                        onCloudBackup = { navController.navigate(Routes.CLOUD_BACKUP) },
                        onAppearance = { navController.navigate(Routes.APPEARANCE) }
                    )
                }
            }
            composable(Routes.ABOUT) { AboutScreen(httpClient = graph.httpClient) }
            composable(Routes.SEARCH) {
                SearchProvidersScreen(
                    providers = searchProviders,
                    gson = graph.gson,
                    onSave = { scope.launch { graph.repository.upsertSearchProvider(it) } },
                    onDelete = { scope.launch { graph.repository.deleteSearchProvider(it.id) } }
                )
            }
            composable(Routes.MCP) {
                McpServersScreen(
                    servers = mcpServers,
                    gson = graph.gson,
                    onSave = { scope.launch { graph.repository.upsertMcpServer(it) } },
                    onDelete = { scope.launch { graph.repository.deleteMcpServer(it.id) } }
                )
            }
            composable(Routes.MEMORY) {
                MemoriesScreen(
                    entries = memories,
                    assistants = assistants,
                    onSave = { scope.launch { graph.repository.upsertMemory(it) } },
                    onDelete = { scope.launch { graph.repository.deleteMemory(it.id) } }
                )
            }
            composable(Routes.WORLD_BOOK) {
                WorldBookScreen(
                    entries = worldBooks,
                    onSave = { scope.launch { graph.repository.upsertWorldBookEntry(it) } },
                    onDelete = { scope.launch { graph.repository.deleteWorldBookEntry(it.id) } }
                )
            }
            composable(Routes.QUICK_PHRASES) {
                QuickPhrasesScreen(
                    phrases = quickPhrases,
                    assistants = assistants,
                    onSave = { scope.launch { graph.repository.upsertQuickPhrase(it) } },
                    onDelete = { scope.launch { graph.repository.deleteQuickPhrase(it.id) } }
                )
            }
            composable(Routes.PROMPT_TRANSFORMS) {
                PromptTransformsScreen(
                    transforms = promptTransforms,
                    onSave = { scope.launch { graph.repository.upsertPromptTransform(it) } },
                    onDelete = { scope.launch { graph.repository.deletePromptTransform(it.id) } }
                )
            }
            composable(Routes.TRANSLATE) {
                TranslationScreen(
                    assistants = assistants,
                    targetLanguagePresets = preferences.translationTargetLanguages,
                    onSaveTargetLanguagePresets = { presets ->
                        graph.preferences.update { it.copy(translationTargetLanguages = presets) }
                    },
                    translate = graph.translationService::translate
                )
            }
            composable(Routes.VOICE) {
                VoiceSettingsScreen(
                    config = speechConfig,
                    onSave = { scope.launch { graph.repository.upsertSpeechConfig(it) } },
                    onTest = {
                        speech.speak(speechExample, it) { error -> context.showError(error) }
                    }
                )
            }
            composable(Routes.TRANSCRIPTION) {
                TranscriptionSettingsScreen(
                    config = transcriptionConfig,
                    onSave = { scope.launch { graph.repository.upsertTranscriptionConfig(it) } }
                )
            }
            composable(Routes.GLOBAL_SEARCH) { searchEntry ->
                GlobalSearchScreen(
                    search = graph.repository::searchMessages,
                    onOpen = { hit ->
                        scope.launch {
                            val generation = searchOpenGeneration + 1
                            searchOpenGeneration = generation
                            pendingSearchTarget = null
                            val pageLimit = if (hit.conversation.temporary) null else {
                                graph.repository.messagePageLimitFor(
                                    hit.conversation.id,
                                    hit.message.id,
                                    MESSAGE_PAGE_SIZE
                                )
                            }
                            if (generation == searchOpenGeneration &&
                                navController.currentBackStackEntry?.id == searchEntry.id
                            ) {
                                openConversation(hit.conversation.id, hit.message.id, pageLimit)
                            }
                        }
                    }
                )
            }
            composable(Routes.STATS) {
                UsageStatsScreen(
                    refreshKey = requestLogs.size,
                    loadSummary = graph.repository::usageSummary,
                    onLogs = { navController.navigate(Routes.REQUEST_LOGS) }
                )
            }
            composable(Routes.REQUEST_LOGS) {
                RequestLogsScreen(
                    logs = requestLogs,
                    onClear = { scope.launch { graph.repository.clearRequestLogs() } }
                )
            }
            composable(Routes.NETWORK_PROXY) {
                NetworkProxyScreen(
                    config = networkProxy,
                    onSave = { scope.launch { graph.repository.upsertNetworkProxyConfig(it) } }
                )
            }
            composable(Routes.BACKUP) {
                BackupScreen(graph.backupService, graph.foreignImportService)
            }
            composable(Routes.CLOUD_BACKUP) {
                CloudBackupScreen(
                    config = cloudBackup,
                    onSave = { scope.launch { graph.repository.upsertCloudBackupConfig(it) } },
                    upload = graph.cloudBackupService::upload,
                    restore = graph.cloudBackupService::restore
                )
            }
            composable(Routes.APPEARANCE) {
                AppearanceScreen(preferences, graph.preferences::update)
            }
        }
        readyAssistants.firstOrNull()?.let { firstAssistant ->
            WearSelectionDialog(
                visible = choosingAssistant,
                title = "选择助手",
                selected = firstAssistant,
                options = readyAssistants,
                onDismiss = { choosingAssistant = false },
                onSelect = {
                    openNewConversation(
                        it.id,
                        newConversationTemporary,
                        newConversationQuickAsk
                    )
                },
                optionLabel = AssistantProfile::name
            )
        }
    }
}

private const val INITIAL_MESSAGE_LIMIT = 15
private const val MESSAGE_PAGE_SIZE = 40

private data class LoadedChatPage(
    val limit: Int?,
    val messages: List<ChatMessage>
)

private data class SearchTarget(
    val conversationId: String,
    val messageId: String,
    val pageLimit: Int?,
    val generation: Int
)

private object Routes {
    const val HOME = "home"
    const val MENU = "menu"
    const val CHAT = "chat"
    const val TIMELINE = "timeline"
    const val ARCHIVE = "archive"
    const val CONVERSATION_ACTIONS = "conversation-actions"
    const val MESSAGE_ACTIONS = "message-actions"
    const val PROVIDERS = "providers"
    const val PROVIDER_DETAILS = "provider-details"
    const val ASSISTANTS = "assistants"
    const val SETTINGS = "settings"
    fun settings(section: SettingsSection?) = if (section == null) SETTINGS else "$SETTINGS/${section.name}"
    const val ABOUT = "about"
    const val SEARCH = "search"
    const val MCP = "mcp"
    const val MEMORY = "memory"
    const val WORLD_BOOK = "world-book"
    const val QUICK_PHRASES = "quick-phrases"
    const val PROMPT_TRANSFORMS = "prompt-transforms"
    const val TRANSLATE = "translate"
    const val VOICE = "voice"
    const val TRANSCRIPTION = "transcription"
    const val GLOBAL_SEARCH = "global-search"
    const val STATS = "stats"
    const val REQUEST_LOGS = "request-logs"
    const val NETWORK_PROXY = "network-proxy"
    const val BACKUP = "backup"
    const val CLOUD_BACKUP = "cloud-backup"
    const val APPEARANCE = "appearance"
}

private fun Context.showError(error: Throwable) {
    Toast.makeText(this, error.message ?: error::class.java.simpleName, Toast.LENGTH_LONG).show()
}

internal data class MenuBalance(val value: BalanceState, val refresh: () -> Unit)

@Composable
internal fun rememberMenuBalance(
    provider: ProviderConfig?,
    query: suspend (ProviderConfig) -> BalanceState = BalanceClient::query
): MenuBalance {
    if (provider == null) return MenuBalance(BalanceState.Idle) {}
    var refresh by remember(provider) { mutableIntStateOf(0) }
    // Each request owns its own state, even if a previous blocking HTTP call returns late.
    var result by remember(provider, refresh) { mutableStateOf<BalanceState>(BalanceState.Loading) }
    LaunchedEffect(provider, refresh) { result = query(provider) }
    return MenuBalance(result) { refresh++ }
}
