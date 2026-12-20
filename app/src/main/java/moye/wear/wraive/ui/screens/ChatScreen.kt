package moye.wear.wraive.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.rotary.onPreRotaryScrollEvent
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.ui.theme.LocalScreenRound
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.wear.compose.material3.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonDefaults
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import moye.wear.wraive.data.ChatDraft
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.Attachment
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.QuickPhrase
import moye.wear.wraive.model.ReasoningEffort
import moye.wear.wraive.model.TranscriptionConfig
import moye.wear.wraive.model.TranscriptionEngine
import moye.wear.wraive.ui.components.FullScreenEditor
import moye.wear.wraive.ui.components.MessageBubble
import moye.wear.wraive.ui.components.MessagePart
import moye.wear.wraive.ui.components.rememberPreparedChatItems
import moye.wear.wraive.ui.components.rememberChatRotaryScrollableBehavior
import moye.wear.wraive.ui.components.WearActionButton
import moye.wear.wraive.ui.components.WearFisheyeScope
import moye.wear.wraive.ui.components.WearNoticeDialog
import moye.wear.wraive.ui.components.WearSelectionDialog
import moye.wear.wraive.ui.components.WearTextField
import moye.wear.wraive.ui.components.hapticTap
import moye.wear.wraive.ui.components.WraiveTimeText
import moye.wear.wraive.ui.navigation.SwipeBackGuard
import moye.wear.wraive.ui.components.WearImagePickerDialog
import moye.wear.wraive.ui.components.deleteCapturedPhoto
import moye.wear.wraive.ui.components.rememberWearCameraCapture
import moye.wear.wraive.ui.components.rememberWearImagePicker
import moye.wear.wraive.ui.components.rememberWearMultiFilePicker
import moye.wear.wraive.ui.theme.isLightScheme
import moye.wear.wraive.ui.tr

/**
 * Composer content kept above the input dialog so closing the dialog does not drop the draft.
 * Only the text is persisted eagerly; attachments are re-read from their source URIs.
 */
@Stable
private class ComposerDraftState(
    text: String = "",
    attachments: List<Attachment> = emptyList(),
    sources: List<String> = emptyList()
) {
    var text by mutableStateOf(text)
    var attachments by mutableStateOf(attachments)
    var sources by mutableStateOf(sources)

    fun clear() {
        text = ""
        attachments = emptyList()
        sources = emptyList()
    }

    fun toChatDraft() = ChatDraft(text, sources)
}

@Composable
fun ChatScreen(
    conversation: Conversation,
    messages: List<ChatMessage>,
    quickPhrases: List<QuickPhrase>,
    generating: Boolean,
    showReasoning: Boolean,
    markdownEnabled: Boolean,
    autoFocusInput: Boolean = true,
    readAttachment: suspend (Uri) -> List<Attachment>,
    transcriptionConfig: TranscriptionConfig,
    startRecording: (TranscriptionConfig) -> Unit,
    stopAndTranscribe: suspend (TranscriptionConfig) -> String,
    cancelRecording: () -> Unit,
    onSend: (String, List<Attachment>) -> Unit,
    onStop: () -> Unit,
    onMessageActions: (ChatMessage) -> Unit,
    draftStore: DraftStore,
    assistantName: String = "",
    hasOlderMessages: Boolean = false,
    onLoadOlderMessages: () -> Unit = {},
    onLoadLatestDisplayMessages: (() -> Unit)? = null,
    listState: LazyListState? = null,
    scrollAnchor: Pair<Int, Int>? = null,
    onScrollAnchorHandled: () -> Unit = {},
    searchTargetMessageId: String? = null,
    searchTargetReady: Boolean = true,
    searchJumpResetToken: Int = 0,
    onSearchTargetHandled: (String) -> Unit = {},
    minimalInputButtons: Boolean = false,
    onDismissInputButtonsTip: (() -> Unit)? = null,
    onOpenTimeline: () -> Unit = {},
    materializeAllBodyChunks: Boolean = false,
    initialReasoningEnabled: Boolean = false,
    onReasoningOverrideChange: ((Boolean) -> Unit)? = null,
    onSendWithReasoning: ((String, List<Attachment>, Boolean) -> Unit)? = null,
    initialReasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
    onReasoningEffortChange: ((ReasoningEffort?) -> Unit)? = null,
    onEditLastUserMessage: ((ChatMessage, String) -> Unit)? = null,
    onRegenerateLast: (() -> Unit)? = null
) {
    val state = listState ?: rememberLazyListState()
    var anchorHandled by remember(conversation.id, scrollAnchor) { mutableStateOf(false) }
    LaunchedEffect(messages.isNotEmpty(), scrollAnchor, searchTargetMessageId) {
        if (anchorHandled || scrollAnchor == null) return@LaunchedEffect
        // An explicit destination supersedes a saved numeric index. In particular,
        // clearing the destination after paging must not restore the old index again.
        if (searchTargetMessageId != null) {
            anchorHandled = true
            onScrollAnchorHandled()
        } else if (messages.isNotEmpty()) {
            val (index, offset) = scrollAnchor
            if (index > 0 || offset > 0) state.scrollToItem(index, offset)
            anchorHandled = true
            onScrollAnchorHandled()
        }
    }
    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val rotaryBehavior = rememberChatRotaryScrollableBehavior(state)
    val context = LocalContext.current
    val layoutDirection = LocalLayoutDirection.current
    val round = LocalScreenRound.current
    val density = LocalDensity.current
    val bottomInset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val configuration = LocalConfiguration.current
    val compactWatch = round || configuration.screenWidthDp.toFloat() / configuration.screenHeightDp in 0.8f..1.25f
    val smallWatch = compactWatch && configuration.screenWidthDp <= 200
    val stopSize = if (smallWatch) 26.dp else if (compactWatch) 30.dp else 44.dp
    val stopInset = if (smallWatch) 8.dp else if (compactWatch) 9.dp else maxOf(12.dp, bottomInset + 4.dp)
    val controlSpace = if (generating) stopSize + stopInset + 3.dp else 0.dp
    var screenHeight by remember { mutableIntStateOf(0) }
    var waitingHeight by remember(conversation.id) { mutableIntStateOf(0) }
    var sentAfterId by remember(conversation.id) { mutableStateOf<String?>(null) }
    // One gesture opts out for the rest of this request, including tool rounds.
    var reading by rememberSaveable(conversation.id) { mutableStateOf(scrollAnchor != null || searchTargetMessageId != null) }
    val manualScroll = remember(conversation.id) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y != 0f) reading = true
                return Offset.Zero
            }
        }
    }
    var pendingBelow by rememberSaveable(conversation.id) { mutableIntStateOf(0) }
    var previousLastId by rememberSaveable(conversation.id) { mutableStateOf(messages.lastOrNull()?.id) }
    val atBottom by remember(state) { derivedStateOf { !state.canScrollForward } }
    val lastId = messages.lastOrNull()?.id
    LaunchedEffect(lastId, atBottom) {
        if (atBottom) pendingBelow = 0
        else if (previousLastId != null && lastId != previousLastId && lastId != null &&
            messages.any { it.id == previousLastId }) pendingBelow++
        previousLastId = lastId
    }
    val tableScrollStates = remember(conversation.id) { LinkedHashMap<String, ScrollState>(16, 0.75f, true) }
    var expandedReasoningIds by rememberSaveable(conversation.id) { mutableStateOf(emptyList<String>()) }
    var localReasoningEnabled by rememberSaveable(conversation.id) {
        mutableStateOf(conversation.reasoningOverride ?: (!conversation.quickAsk && initialReasoningEnabled))
    }
    var localReasoningOverrideSet by rememberSaveable(conversation.id) {
        mutableStateOf(conversation.reasoningOverride != null)
    }
    var localReasoningEffortOverride by rememberSaveable(conversation.id) {
        mutableStateOf(conversation.reasoningEffortOverride)
    }
    var showEffortDialog by remember { mutableStateOf(false) }
    var editingLastUser by remember { mutableStateOf<ChatMessage?>(null) }
    var editedLastUserText by remember { mutableStateOf("") }
    var pendingLastUserEdit by remember { mutableStateOf<Pair<ChatMessage, String>?>(null) }
    val lastUserMessage = messages.lastOrNull { it.role == MessageRole.USER }
    val showQuickActions = !generating && messages.isNotEmpty() &&
        (onRegenerateLast != null || (onEditLastUserMessage != null && lastUserMessage != null))
    val quickActionsOffset = if (showQuickActions) 1 else 0
    val effectiveEffort = localReasoningEffortOverride ?: initialReasoningEffort
    val selectEffort: (ReasoningEffort?) -> Unit = { effort ->
        localReasoningEffortOverride = effort
        onReasoningEffortChange?.invoke(effort)
        if (effort != null && !localReasoningEnabled) {
            localReasoningEnabled = true
            localReasoningOverrideSet = true
            onReasoningOverrideChange?.invoke(true)
        }
    }
    // A request-mode toggle must not hide reasoning already in the history.
    // A local toggle upgrades legacy quick-ask before persistence emits its copy.
    val effectiveShowReasoning = showReasoning &&
        !(conversation.quickAsk && conversation.reasoningOverride == null && !localReasoningOverrideSet)
    val preparedChat = rememberPreparedChatItems(conversation.id, messages, markdownEnabled, materializeAllBodyChunks)
    val chatItems = preparedChat.items
    val renderReady = preparedChat.matches(messages, markdownEnabled)
    val loadOlderOffset = if (hasOlderMessages) 1 else 0
    val preparingMessage = messages.isNotEmpty() && !renderReady && chatItems.isEmpty()
    val bottomIndex = if (messages.isEmpty()) 2 + loadOlderOffset
        else chatItems.size + 1 + loadOlderOffset + (if (preparingMessage) 1 else 0) + quickActionsOffset
    var initialPositioned by rememberSaveable(conversation.id) { mutableStateOf(false) }
    val latest = messages.lastOrNull()
    val waiting = generating && latest?.role == MessageRole.ASSISTANT &&
        latest.status == MessageStatus.STREAMING && latest.content.isBlank()
    // Centre the waiting bubble on round screens. Reserve space only at the
    // end of the content so older messages can scroll behind the controls.
    val waitingGap = if (waiting && round && waitingHeight > 0) with(density) {
        ((screenHeight - waitingHeight).toDp() / 2 - controlSpace - 2.dp).coerceAtLeast(0.dp)
    } else 0.dp
    LaunchedEffect(conversation.id, renderReady, lastId, scrollAnchor, searchTargetMessageId,
        generating, expandedReasoningIds, bottomIndex, reading, waiting, waitingHeight, waitingGap) {
        if (reading || searchTargetMessageId != null || scrollAnchor != null) {
            initialPositioned = true
            sentAfterId = null
            return@LaunchedEffect
        }
        if ((!renderReady && !waiting) || messages.isEmpty() || state.isScrollInProgress) return@LaunchedEffect
        if (waiting && chatItems.lastOrNull()?.message?.id != lastId) return@LaunchedEffect
        val sent = sentAfterId != null && lastId != sentAfterId
        if (initialPositioned && !sent && !waiting) return@LaunchedEffect
        initialPositioned = true
        sentAfterId = null
        state.requestScrollToItem(bottomIndex)
        // A completed history page may still be laying out code or math.
        if (!sent && !generating && latest?.status != MessageStatus.STREAMING) {
            snapshotFlow { state.isScrollInProgress to state.canScrollForward }
                .takeWhile { (scrolling, _) -> !scrolling }
                .collect { (_, canScroll) ->
                    if (canScroll && !reading && !state.isScrollInProgress) state.requestScrollToItem(bottomIndex)
                }
        }
    }

    // Search opens a conversation with only the newest page materialized. Expand one
    // page at a time until the stable message id is present, then scroll by its
    // rendered item key (not by a stale global offset).
    LaunchedEffect(searchTargetMessageId, searchTargetReady, searchJumpResetToken, renderReady, messages.size, hasOlderMessages, chatItems.size) {
        val targetId = searchTargetMessageId ?: return@LaunchedEffect
        reading = true
        if (!searchTargetReady || !renderReady) return@LaunchedEffect
        if (messages.isEmpty() && !hasOlderMessages) {
            onSearchTargetHandled(targetId)
            return@LaunchedEffect
        }
        if (messages.isEmpty()) return@LaunchedEffect
        val targetItem = chatItems.indexOfFirst { it.message.id == targetId }
        if (targetItem >= 0) {
            state.scrollToItem(targetItem + 1 + loadOlderOffset, 16)
            onSearchTargetHandled(targetId)
        } else if (hasOlderMessages) {
            onLoadLatestDisplayMessages?.invoke() ?: onLoadOlderMessages()
        } else {
            // The row may have been deleted between search and opening the chat.
            // Clear the request rather than leaving an anchor that can hit a later row.
            onSearchTargetHandled(targetId)
        }
    }
    var showInput by remember { mutableStateOf(false) }
    var clearDraftAfterInputExit by remember(conversation.id) { mutableStateOf(false) }
    val draft = remember(conversation.id) {
        val stored = if (conversation.temporary) ChatDraft() else draftStore.load(conversation.id)
        ComposerDraftState(stored.text, sources = stored.attachmentUris)
    }
    var restoringDraft by remember(conversation.id) { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    fun persistDraft() {
        if (!conversation.temporary) {
            if (clearDraftAfterInputExit) draftStore.clear(conversation.id)
            else draftStore.save(conversation.id, draft.toChatDraft())
        }
    }
    DisposableEffect(conversation.id, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) persistDraft()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            persistDraft()
        }
    }
    // Debounced autosave so leaving the app mid-sentence keeps the draft.
    LaunchedEffect(conversation.id) {
        snapshotFlow { Triple(draft.text, draft.sources, clearDraftAfterInputExit) }
            .collectLatest { (text, sources, alreadySent) ->
                if (alreadySent) {
                    if (!conversation.temporary) draftStore.clear(conversation.id)
                } else {
                    delay(350)
                    if (!conversation.temporary) {
                        draftStore.save(conversation.id, ChatDraft(text, sources))
                    }
                }
            }
    }
    // Attachments are kept as source URIs in the draft and re-read on demand.
    LaunchedEffect(showInput, conversation.id) {
        if (!showInput || restoringDraft || draft.attachments.isNotEmpty()) return@LaunchedEffect
        val uris = draft.sources
        if (uris.isEmpty()) return@LaunchedEffect
        restoringDraft = true
        val restored = uris.flatMap { uri ->
            runCatching { readAttachment(Uri.parse(uri)) }.getOrDefault(emptyList())
        }
        if (draft.attachments.isEmpty()) draft.attachments = restored
        restoringDraft = false
    }
    var bottomActionsPresent by remember(conversation.id) { mutableStateOf(false) }
    // The footer is entirely in the reserved padding near the bottom. A small
    // drag should leave the input pills visible without measuring an edge button.
    val nearBottom by remember(state) {
        derivedStateOf {
            val layout = state.layoutInfo
            val footer = layout.visibleItemsInfo.lastOrNull()
            !state.canScrollForward || (footer?.key == "chat-bottom" &&
                footer.offset + footer.size <= layout.viewportEndOffset - layout.afterContentPadding * 2 / 3)
        }
    }
    val jumpAvailable = messages.isNotEmpty() && !atBottom && (generating || !nearBottom)
    val scrolling by remember(state) { derivedStateOf { state.isScrollInProgress } }
    val jumpVisible = jumpAvailable && !scrolling
    val openTimeline by androidx.compose.runtime.rememberUpdatedState(onOpenTimeline)
    val viewportCoordinates = remember(conversation.id) { mutableStateOf<LayoutCoordinates?>(null) }
    val indicatorCoordinates = remember(conversation.id) { mutableStateOf<LayoutCoordinates?>(null) }
    val haptics = LocalHapticFeedback.current
    val timelineAvailable = !showInput && (messages.isNotEmpty() || hasOlderMessages)
    Box(
        Modifier.fillMaxSize().hierarchicalFocusGroup(active = !showInput)
            .onSizeChanged { screenHeight = it.height }
            .onGloballyPositioned { viewportCoordinates.value = it }
            .chatTimelineGesture(
                trackBounds = {
                    val viewport = viewportCoordinates.value
                    val indicator = indicatorCoordinates.value
                    if (viewport?.isAttached != true || indicator?.isAttached != true
                    ) null else viewport.localBoundingBoxOf(indicator)
                },
                onLongPress = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    openTimeline()
                }
            )
    ) {
        ScreenScaffold(
            modifier = Modifier.fillMaxSize(),
            scrollState = state,
            // The actionable track stays visible at rest: the default scaffold slot fades out
            // when idle, which would leave a hidden long-press target.
            scrollIndicator = null,
            timeText = { WraiveTimeText() }
        ) { contentPadding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize()
                    .testTag("chat-list")
                    .nestedScroll(manualScroll)
                    .onPreRotaryScrollEvent {
                        if (it.verticalScrollPixels != 0f) reading = true
                        false
                    }
                    .requestFocusOnHierarchyActive()
                    .rotaryScrollable(rotaryBehavior, focusRequester),
                state = state,
                verticalArrangement = if (waiting) Arrangement.Bottom else Arrangement.Top,
                // The overlay reaches 70dp above the bottom (48dp + 22dp).
                // Keep the last bubble/attachment at least 4dp above its top.
                contentPadding = PaddingValues(
                    start = contentPadding.calculateStartPadding(layoutDirection),
                    top = contentPadding.calculateTopPadding(),
                    end = contentPadding.calculateEndPadding(layoutDirection),
                    bottom = if (generating) controlSpace + waitingGap
                        else maxOf(contentPadding.calculateBottomPadding(), 74.dp)
                )
            ) {
                item(key = "chat-title") {
                    ListHeader(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        Text(
                            tr(conversation.title),
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1
                        )
                    }
                }
                if (hasOlderMessages) {
                    item(key = "load-older") {
                        WearActionButton("加载更早消息", onLoadOlderMessages)
                    }
                }
                if (messages.isEmpty()) {
                    item(key = "chat-empty") {
                        Box(
                            Modifier.fillMaxWidth().height(72.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                tr("想聊点什么？"),
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (preparingMessage) {
                    item(key = "chat-preparing") {
                        Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ListHeader(Modifier.fillMaxWidth()) {
                                Text(assistantName.ifBlank { tr("助手") }, color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                            Text("…", Modifier.testTag("chat-preparing-body"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                items(chatItems, key = { it.key }, contentType = {
                    if (it.part == MessagePart.FULL) it.message.role else if (it.tablePage != null) "table-page" else it.part
                }) { item ->
                    val message = item.message
                    val tableScrollState = item.tablePage?.let {
                        tableScrollStates[message.id] ?: ScrollState(0).also { state ->
                            tableScrollStates[message.id] = state
                            if (tableScrollStates.size > 32) tableScrollStates.remove(tableScrollStates.keys.first())
                        }
                    }
                    MessageBubble(
                        message = message,
                        part = item.part,
                        bodyText = item.bodyText,
                        bodyHasHeader = item.bodyHasHeader,
                        bodyHasFooter = item.bodyHasFooter,
                        tablePage = item.tablePage,
                        tableScrollState = tableScrollState,
                        reasoningExpanded = message.id in expandedReasoningIds,
                        controlSpace = controlSpace,
                        assistantName = assistantName,
                        showReasoning = effectiveShowReasoning,
                        markdownEnabled = markdownEnabled,
                        onLongClick = { onMessageActions(message) },
                        onReasoningToggle = {
                            reading = true
                            val expanding = message.id !in expandedReasoningIds
                            expandedReasoningIds = if (expanding) expandedReasoningIds + message.id
                                else expandedReasoningIds - message.id
                        },
                        modifier = Modifier.testTag(if (item.part == MessagePart.BODY_FIRST) "message-${message.id}" else "message-${item.key}")
                            .then(if (waiting && message.id == lastId) Modifier.onSizeChanged {
                                waitingHeight = it.height
                            } else Modifier)
                            .padding(bottom = if (!item.bodyHasFooter && !(generating && message.id == lastId)) 8.dp else 0.dp)
                    )
                }
                if (showQuickActions) {
                    item(key = "chat-quick-actions") {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                                .testTag("chat-quick-actions"),
                            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onEditLastUserMessage != null && lastUserMessage != null) {
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .then(
                                            if (MaterialTheme.colorScheme.isLightScheme) {
                                                Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .hapticTap()
                                        .clickable(role = Role.Button) {
                                            editingLastUser = lastUserMessage
                                            editedLastUserText = lastUserMessage.content
                                        }
                                        .testTag("chat-edit-last-user"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = tr("编辑上一条"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (onRegenerateLast != null) {
                                Box(
                                    Modifier.size(40.dp).clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainer)
                                        .then(
                                            if (MaterialTheme.colorScheme.isLightScheme) {
                                                Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .hapticTap()
                                        .clickable(role = Role.Button, onClick = onRegenerateLast)
                                        .testTag("chat-regenerate-last"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = tr("重新生成"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "chat-bottom") {
                    Spacer(Modifier.fillMaxWidth().height(if (generating) 2.dp else 8.dp)
                        .testTag(if (preparingMessage) "chat-preparing-bottom" else "chat-bottom"))
                }
            }
        }
        ChatBottomActions(
            visible = !generating && (messages.isEmpty() || nearBottom),
            reasoningEnabled = localReasoningEnabled,
            onReasoningToggle = {
                val next = !localReasoningEnabled
                localReasoningEnabled = next
                localReasoningOverrideSet = true
                onReasoningOverrideChange?.invoke(next)
            },
            onInput = { showInput = true },
            modifier = Modifier.align(Alignment.BottomCenter),
            onPresenceChange = { bottomActionsPresent = it },
            effortLabel = if (onReasoningEffortChange != null) reasoningEffortShortLabel(effectiveEffort) else null,
            onReasoningLongClick = if (onReasoningEffortChange != null) ({
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                showEffortDialog = true
            }) else null
        )
        if (generating) {
            // Keep the round pair inside the lower chord and the rectangular stop above system UI.
            Box(
                Modifier.align(if (round) Alignment.BottomCenter else Alignment.BottomEnd)
                    .padding(bottom = stopInset, end = if (round) 0.dp else 16.dp)
                    .offset(x = if (round) 23.dp else 0.dp)
                    .size(stopSize).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .hapticTap().clickable(role = Role.Button, onClick = onStop)
                    .testTag("chat-floating-stop"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Stop, contentDescription = tr("停止"),
                    tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(if (compactWatch) 18.dp else 24.dp))
            }
        }
        // Jump control: a bottom-centre button with a bigger chevron. Tapping
        // scrolls back to the newest message; holding it for 0.5s opens the input
        // sheet.
        val jumpAlpha by animateFloatAsState(if (jumpVisible && !bottomActionsPresent) 1f else 0f, tween(140), label = "jump-alpha")
        val jumpScale by animateFloatAsState(if (jumpVisible && !bottomActionsPresent) 1f else 0.72f, tween(140), label = "jump-scale")
        // Remove immediately when the edge control reappears; its return must
        // not overlap the jump button's fade-out or leave an invisible hit target.
        // Scrolling alone keeps the node until its 1.1.1 fade-out completes.
        if (jumpAvailable && !bottomActionsPresent && jumpAlpha > 0.02f) {
            Box(
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(bottom = if (generating) stopInset + (stopSize - 25.dp) / 2 else 12.dp)
                    .offset(x = if (generating && round) (-23).dp else 0.dp)
                    .requiredSize(25.dp)
                    .graphicsLayer {
                        alpha = jumpAlpha
                        scaleX = jumpScale
                        scaleY = jumpScale
                    }
                    .then(
                        if (MaterialTheme.colorScheme.isLightScheme) {
                            Modifier.shadow(4.dp, CircleShape)
                        } else {
                            Modifier
                        }
                    )
                    .clip(CircleShape)
                    .background(
                        if (MaterialTheme.colorScheme.isLightScheme) {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
                    .then(
                        if (MaterialTheme.colorScheme.isLightScheme) {
                            Modifier.border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                CircleShape
                            )
                        } else {
                            Modifier
                        }
                    )
                    .pointerInput(bottomIndex) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            var longPressed = false
                            val timer = scope.launch {
                                delay(500)
                                longPressed = true
                                showInput = true
                            }
                            val up = try {
                                waitForUpOrCancellation()
                            } finally {
                                timer.cancel()
                            }
                            if (up != null && !longPressed) {
                                scope.launch {
                                    reading = true
                                    state.animateScrollToItem(bottomIndex)
                                    pendingBelow = 0
                                }
                            }
                        }
                    }
                    .testTag("chat-jump-to-bottom"),
                contentAlignment = Alignment.Center
            ) {
                if (pendingBelow > 0) {
                    Text(
                        text = if (pendingBelow > 99) "99+" else pendingBelow.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = tr("回到最新消息"),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        if (timelineAvailable) {
            ChatTimelineIndicator(
                state = state,
                modifier = Modifier.align(Alignment.CenterEnd)
                    .onGloballyPositioned { indicatorCoordinates.value = it },
                onOpen = onOpenTimeline
            )
        }
    }
    ChatInputDialog(
        visible = showInput,
        autoFocusInput = autoFocusInput,
        draft = draft,
        restoringDraft = restoringDraft,
        quickPhrases = quickPhrases.filter {
            it.assistantId == null || it.assistantId == conversation.assistantId
        },
        minimalButtons = minimalInputButtons,
        dismissTip = onDismissInputButtonsTip,
        readAttachment = readAttachment,
        transcriptionConfig = transcriptionConfig,
        startRecording = startRecording,
        stopAndTranscribe = stopAndTranscribe,
        cancelRecording = cancelRecording,
        onDismiss = {
            cancelRecording()
            showInput = false
            persistDraft()
        },
        onSend = { text, attachments ->
            cancelRecording()
            reading = false
            sentAfterId = lastId.orEmpty()
            showInput = false
            clearDraftAfterInputExit = true
            if (!conversation.temporary) draftStore.clear(conversation.id)
            if (localReasoningOverrideSet && onSendWithReasoning != null) {
                onSendWithReasoning(text, attachments, localReasoningEnabled)
            } else {
                onSend(text, attachments)
            }
        },
        onClosed = {
            if (clearDraftAfterInputExit) {
                draft.sources.forEach { deleteCapturedPhoto(context, it) }
                draft.clear()
                clearDraftAfterInputExit = false
            }
        },
        reasoningEffort = if (onReasoningEffortChange != null) localReasoningEffortOverride else null,
        defaultReasoningEffort = initialReasoningEffort,
        onReasoningEffortChange = onReasoningEffortChange?.let { selectEffort }
    )
    if (onReasoningEffortChange != null) {
        ReasoningEffortSelectionDialog(
            visible = showEffortDialog,
            selected = localReasoningEffortOverride,
            defaultEffort = initialReasoningEffort,
            onDismiss = { showEffortDialog = false },
            onSelect = selectEffort
        )
    }
    FullScreenEditor(
        visible = editingLastUser != null,
        title = "编辑消息",
        onDismiss = { editingLastUser = null },
        saveEnabled = editedLastUserText.isNotBlank(),
        onSave = {
            editingLastUser?.let { target ->
                pendingLastUserEdit = target to editedLastUserText
            }
            editingLastUser = null
        },
        onClosed = {
            pendingLastUserEdit?.let { (target, text) ->
                pendingLastUserEdit = null
                onEditLastUserMessage?.invoke(target, text)
            }
        }
    ) {
        item { WearTextField(editedLastUserText, { editedLastUserText = it }, "内容", maxLines = 12) }
    }
}

@Composable
private fun ReasoningEffortSelectionDialog(
    visible: Boolean,
    selected: ReasoningEffort?,
    defaultEffort: ReasoningEffort,
    onDismiss: () -> Unit,
    onSelect: (ReasoningEffort?) -> Unit
) {
    val followAssistantLabel = tr("跟随助手")
    val defaultEffortLabel = tr(reasoningEffortLabel(defaultEffort))
    WearSelectionDialog(
        visible = visible,
        title = "思考强度",
        selected = selected,
        options = listOf<ReasoningEffort?>(null) + ReasoningEffort.entries,
        onDismiss = onDismiss,
        onSelect = onSelect,
        optionLabel = { effort ->
            if (effort == null) {
                "$followAssistantLabel · $defaultEffortLabel"
            } else {
                reasoningEffortLabel(effort)
            }
        }
    )
}

@Composable
private fun ChatInputDialog(
    visible: Boolean,
    autoFocusInput: Boolean,
    draft: ComposerDraftState,
    restoringDraft: Boolean,
    quickPhrases: List<QuickPhrase>,
    minimalButtons: Boolean,
    dismissTip: (() -> Unit)?,
    readAttachment: suspend (Uri) -> List<Attachment>,
    transcriptionConfig: TranscriptionConfig,
    startRecording: (TranscriptionConfig) -> Unit,
    stopAndTranscribe: suspend (TranscriptionConfig) -> String,
    cancelRecording: () -> Unit,
    onDismiss: () -> Unit,
    onSend: (String, List<Attachment>) -> Unit,
    onClosed: () -> Unit,
    reasoningEffort: ReasoningEffort? = null,
    defaultReasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
    onReasoningEffortChange: ((ReasoningEffort?) -> Unit)? = null
) {
    val afterClose = androidx.compose.runtime.rememberUpdatedState(onClosed)
    val isVisible = androidx.compose.runtime.rememberUpdatedState(visible)
    Dialog(
        visible = visible,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DisposableEffect(Unit) { onDispose { if (!isVisible.value) afterClose.value() } }
        ChatInputContent(
            visible, autoFocusInput, draft, restoringDraft, quickPhrases, minimalButtons, dismissTip,
            readAttachment, transcriptionConfig, startRecording, stopAndTranscribe,
            cancelRecording, onDismiss, onSend,
            reasoningEffort = reasoningEffort,
            defaultReasoningEffort = defaultReasoningEffort,
            onReasoningEffortChange = onReasoningEffortChange
        )
    }
}

@Composable
private fun ChatInputContent(
    visible: Boolean,
    autoFocusInput: Boolean,
    draft: ComposerDraftState,
    restoringDraft: Boolean,
    quickPhrases: List<QuickPhrase>,
    minimalButtons: Boolean,
    dismissTip: (() -> Unit)?,
    readAttachment: suspend (Uri) -> List<Attachment>,
    transcriptionConfig: TranscriptionConfig,
    startRecording: (TranscriptionConfig) -> Unit,
    stopAndTranscribe: suspend (TranscriptionConfig) -> String,
    cancelRecording: () -> Unit,
    onDismiss: () -> Unit,
    onSend: (String, List<Attachment>) -> Unit,
    reasoningEffort: ReasoningEffort? = null,
    defaultReasoningEffort: ReasoningEffort = ReasoningEffort.HIGH,
    onReasoningEffortChange: ((ReasoningEffort?) -> Unit)? = null
) {
    var showEffortDialogInInput by remember { mutableStateOf(false) }
    // These resources and the swipe guard live exactly as long as the animated
    // Dialog content, not forever while its visible flag is false.
    var attachmentError by remember { mutableStateOf<String?>(null) }
    // Voice problems are surfaced in a dialog: the inline label lives below the
    // fold of the input sheet, so users never noticed it.
    var voiceError by remember { mutableStateOf<String?>(null) }
    var recordingStartedAt by remember { mutableStateOf<Long?>(null) }
    val recording = recordingStartedAt != null
    var recordedSeconds by remember { mutableIntStateOf(0) }
    var transcribing by remember { mutableStateOf(false) }
    var readingAttachments by remember { mutableStateOf(false) }
    var inputFocusedOnce by remember { mutableStateOf(false) }
    var submitted by remember { mutableStateOf(false) }
    LaunchedEffect(recordingStartedAt) {
        recordedSeconds = 0
        val start = recordingStartedAt ?: return@LaunchedEffect
        while (true) {
            val elapsed = android.os.SystemClock.elapsedRealtime() - start
            recordedSeconds = (elapsed / 1_000).toInt()
            delay(1_000 - elapsed % 1_000)
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()
    val isRound = LocalConfiguration.current.isScreenRound
    val microphonePermissionError = tr("需要麦克风权限才能录音")
    val voicePrompt = tr("说点什么")
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (visible && result.resultCode == Activity.RESULT_OK) {
            val recognized = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!recognized.isNullOrBlank()) {
                draft.text = recognized
            } else {
                voiceError = "没有识别到语音内容，请再说一次"
            }
        }
        // CANCELED covers both a deliberate cancel and an internal recognizer
        // failure, and the intent carries no error code, so it is left silent.
    }
    val recordPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!visible) return@rememberLauncherForActivityResult
        if (granted) {
            runCatching { startRecording(transcriptionConfig) }
                .onSuccess { recordingStartedAt = android.os.SystemClock.elapsedRealtime() }
                .onFailure { voiceError = it.message ?: microphonePermissionError }
        } else {
            voiceError = microphonePermissionError
        }
    }
    val attachmentLauncher = rememberWearMultiFilePicker { uris ->
        if (visible) scope.launch {
            attachmentError = null
            readingAttachments = true
            runCatching { uris.flatMap { readAttachment(it) } }
                .onSuccess {
                    draft.attachments = draft.attachments + it
                    draft.sources = draft.sources + uris.map(Uri::toString)
                }
                .onFailure { attachmentError = it.message }
            readingAttachments = false
        }
    }
    val addImage: (Uri) -> Unit = { uri ->
        if (visible) scope.launch {
            attachmentError = null
            readingAttachments = true
            runCatching { readAttachment(uri) }
                .onSuccess {
                    draft.attachments = draft.attachments + it
                    draft.sources = draft.sources + uri.toString()
                }
                .onFailure {
                    attachmentError = it.message
                    deleteCapturedPhoto(context, uri.toString())
                }
            readingAttachments = false
        } else {
            deleteCapturedPhoto(context, uri.toString())
        }
    }
    val camera = rememberWearCameraCapture(
        onPhotoCaptured = addImage,
        onError = { attachmentError = it }
    )
    val imagePicker = rememberWearImagePicker(onImageSelected = addImage)
    val hasCamera = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }
    // Keep the nav host from consuming a right-swipe while this dialog window is up.
    DisposableEffect(Unit) {
        SwipeBackGuard.lock()
        onDispose { SwipeBackGuard.unlock() }
    }
    val inputBusy = !visible || recording || transcribing || readingAttachments || restoringDraft
    val canSend = visible && !submitted && !inputBusy && (draft.text.isNotBlank() || draft.attachments.isNotEmpty())
    val submit = {
        if (canSend && !submitted) {
            submitted = true
            onSend(draft.text.trim(), draft.attachments)
        }
    }
    val requestVoiceInput: () -> Unit = requestVoice@{
        if (!visible) return@requestVoice
        if (transcriptionConfig.engine == TranscriptionEngine.SYSTEM) {
            val available = runCatching {
                SpeechRecognizer.isRecognitionAvailable(context)
            }.getOrDefault(false)
            if (!available) {
                voiceError = "设备没有可用的系统语音识别服务，请在设置中改用其他转写引擎"
            } else {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE,
                        transcriptionConfig.languageCode
                    )
                    putExtra(RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                }
                runCatching { voiceLauncher.launch(intent) }
                    .onFailure {
                        voiceError = "无法启动系统语音识别，请在设置中改用其他转写引擎"
                    }
            }
        } else if (recording) {
            recordingStartedAt = null
            transcribing = true
            scope.launch {
                runCatching { stopAndTranscribe(transcriptionConfig) }
                    .onSuccess { recognized ->
                        draft.text = listOf(draft.text, recognized)
                            .filter(String::isNotBlank)
                            .joinToString(" ")
                    }
                    .onFailure {
                        voiceError = it.message ?: "转写失败，请重试"
                    }
                transcribing = false
            }
        } else {
            recordPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    run {
        LaunchedEffect(visible, imagePicker.isActive, autoFocusInput) {
            if (visible && autoFocusInput && !imagePicker.isActive && !inputFocusedOnce) {
                delay(200)
                focusRequester.requestFocus()
                inputFocusedOnce = true
            }
        }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                ScreenScaffold(
                    scrollState = listState,
                    timeText = { WraiveTimeText() },
                    edgeButton = {
                        val size = EdgeButtonSize.ExtraSmall
                        EdgeButton(
                            onClick = submit,
                            enabled = canSend,
                            modifier = Modifier.fillMaxWidth().hapticTap(canSend),
                            buttonSize = size
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = tr("发送"),
                                modifier = Modifier.size(EdgeButtonDefaults.iconSizeFor(size))
                            )
                        }
                    }
                ) { contentPadding ->
                    TransformingLazyColumn(
                        modifier = Modifier.fillMaxSize().testTag("composer-list"),
                        state = listState,
                        contentPadding = contentPadding,
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        rotaryScrollableBehavior = rememberChatRotaryScrollableBehavior(listState)
                    ) {
                        with(WearFisheyeScope(this, transformationSpec, isRound)) {
                            item {
                                ListHeader(Modifier.fillMaxWidth()) { Text(tr("输入消息")) }
                            }
                            item {
                                val inputStyle = MaterialTheme.typography.bodyMedium.copy(
                                    lineHeight = 20.sp,
                                    lineHeightStyle = LineHeightStyle(
                                        alignment = LineHeightStyle.Alignment.Center,
                                        trim = LineHeightStyle.Trim.None
                                    )
                                )
                                OutlinedTextField(
                                    value = draft.text,
                                    textStyle = inputStyle,
                                    onValueChange = { draft.text = it },
                                    placeholder = {
                                        // Material's placeholder slot centres short Wear text in a
                                        // bodyLarge line. Align it to the first editable line instead.
                                        val slotHeight = with(LocalDensity.current) {
                                            androidx.compose.material3.MaterialTheme.typography.bodyLarge.lineHeight.toDp()
                                        }
                                        androidx.compose.material3.Text(
                                            tr("输入内容"), style = inputStyle,
                                            modifier = Modifier.height(slotHeight).wrapContentHeight(Alignment.Top),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    minLines = 3,
                                    maxLines = 8,
                                    shape = RoundedCornerShape(24.dp),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { submit() }),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                                        unfocusedBorderColor = MaterialTheme.colorScheme.outline
                                    ),
                                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                                )
                            }
                            if (minimalButtons) {
                                item {
                                    val actions = buildList {
                                        add(
                                            ComposerAction(
                                                icon = if (recording) Icons.Default.Stop
                                                else Icons.Default.Mic,
                                                label = if (recording) "停止并转写" else "语音输入",
                                                recordedSeconds = if (recording) recordedSeconds else null,
                                                enabled = visible && !transcribing && !readingAttachments,
                                                onClick = requestVoiceInput
                                            )
                                        )
                                        if (hasCamera) {
                                            add(
                                                ComposerAction(
                                                    icon = Icons.Default.PhotoCamera,
                                                    label = "拍照",
                                                    enabled = !inputBusy,
                                                    onClick = { camera.launch() }
                                                )
                                            )
                                        }
                                        add(
                                            ComposerAction(
                                                icon = Icons.Default.AddPhotoAlternate,
                                                label = "相册",
                                                enabled = !inputBusy,
                                                onClick = { imagePicker.launch() }
                                            )
                                        )
                                        add(
                                            ComposerAction(
                                                icon = Icons.Default.AttachFile,
                                                label = "附件",
                                                enabled = !inputBusy,
                                                onClick = {
                                                    attachmentLauncher.launch(arrayOf("*/*"))
                                                }
                                            )
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        actions.chunked(2).forEach { rowActions ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                rowActions.forEach { action ->
                                                    ComposerIconButton(
                                                        action = action,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                                if (rowActions.size == 1) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                item {
                                    WearActionButton(
                                        label = when {
                                            transcribing -> "正在转写…"
                                            recording -> tr("停止并转写") + " · " +
                                                tr("已录音%d秒").format(recordedSeconds)
                                            else -> "语音输入"
                                        },
                                        secondary = when (transcriptionConfig.engine) {
                                            TranscriptionEngine.SYSTEM -> "系统识别"
                                            TranscriptionEngine.OPENAI -> "OpenAI 兼容"
                                            TranscriptionEngine.GOOGLE -> "Google Cloud"
                                            TranscriptionEngine.DEEPSEEK -> "DeepSeek ASR"
                                        },
                                        icon = Icons.Default.Mic,
                                        onClick = requestVoiceInput,
                                        enabled = !transcribing && !readingAttachments
                                    )
                                }
                                if (hasCamera) {
                                    item {
                                        WearActionButton(
                                            label = "拍照",
                                            secondary = "调用系统相机",
                                            icon = Icons.Default.PhotoCamera,
                                            onClick = { camera.launch() },
                                            enabled = !inputBusy
                                        )
                                    }
                                }
                                item {
                                    WearActionButton(
                                        label = if (restoringDraft) "正在恢复草稿…" else "上传图片",
                                        secondary = "从相册选择",
                                        icon = Icons.Default.AddPhotoAlternate,
                                        onClick = { imagePicker.launch() },
                                        enabled = !inputBusy
                                    )
                                }
                                item {
                                    WearActionButton(
                                        label = if (readingAttachments) "正在读取附件…" else "添加附件",
                                        secondary = if (draft.attachments.isEmpty()) null else {
                                            draft.attachments.joinToString { it.name }
                                        },
                                        icon = Icons.Default.AttachFile,
                                        onClick = { attachmentLauncher.launch(arrayOf("*/*")) },
                                        enabled = !inputBusy
                                    )
                                }
                                if (onReasoningEffortChange != null) {
                                    item {
                                        WearActionButton(
                                            label = "思考强度",
                                            secondary = if (reasoningEffort == null) {
                                                "${tr("跟随助手")} · ${tr(reasoningEffortLabel(defaultReasoningEffort))}"
                                            } else {
                                                reasoningEffortLabel(reasoningEffort)
                                            },
                                            icon = Icons.Default.Psychology,
                                            onClick = { showEffortDialogInInput = true },
                                            enabled = !inputBusy
                                        )
                                    }
                                }
                            }
                            if (draft.attachments.isNotEmpty()) {
                                item {
                                    WearActionButton(
                                        label = "清空附件",
                                        secondary = "已选 ${draft.attachments.size} 个",
                                        onClick = {
                                            draft.sources.forEach {
                                                deleteCapturedPhoto(context, it)
                                            }
                                            draft.attachments = emptyList()
                                            draft.sources = emptyList()
                                        },
                                        enabled = !inputBusy,
                                        danger = true
                                    )
                                }
                            }
                            attachmentError?.let { error ->
                                item { Text(tr(error), color = MaterialTheme.colorScheme.error) }
                            }
                            if (quickPhrases.isNotEmpty()) {
                                item {
                                    Text(
                                        tr("快捷短语"),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                quickPhrases.forEach { phrase ->
                                    item(key = phrase.id) {
                                        WearActionButton(
                                            label = phrase.title,
                                            secondary = phrase.content,
                                            onClick = { draft.text = phrase.content }
                                        )
                                    }
                                }
                            }
                            if (!minimalButtons && dismissTip != null) {
                                item(key = "minimal-input-tip") {
                                    MinimalInputTip(onDismiss = dismissTip)
                                }
                            }
                            item { Spacer(Modifier.height(36.dp)) }
                        }
                    }
                }
        }
    }
    WearImagePickerDialog(state = imagePicker, onImageSelected = addImage)
    val notice = moye.wear.wraive.ui.components.rememberDialogSession(voiceError != null, voiceError)
    WearNoticeDialog(
        visible = voiceError != null,
        title = "语音输入",
        message = notice.value.orEmpty(),
        onDismiss = { voiceError = null }
    )
    if (onReasoningEffortChange != null) {
        ReasoningEffortSelectionDialog(
            visible = showEffortDialogInInput,
            selected = reasoningEffort,
            defaultEffort = defaultReasoningEffort,
            onDismiss = { showEffortDialogInInput = false },
            onSelect = onReasoningEffortChange
        )
    }
}

@Composable
private fun MinimalInputTip(onDismiss: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            tr("喜欢极简样式吗？在外观设置里打开按钮极简化！"),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        androidx.wear.compose.material3.IconButton(onClick = onDismiss, modifier = Modifier.hapticTap()) {
            Icon(Icons.Default.Close, contentDescription = tr("关闭提示"),
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
}

internal data class ComposerAction(
    val icon: ImageVector,
    val label: String,
    val enabled: Boolean,
    val recordedSeconds: Int? = null,
    val onClick: () -> Unit
)

@Composable
internal fun ComposerIconButton(
    action: ComposerAction,
    modifier: Modifier = Modifier
) {
    // Like upstream's input quick actions, use an icon button: the generic Wear
    // Button lays its RowScope content out from Start, even with zero padding.
    androidx.wear.compose.material3.FilledTonalIconButton(
        onClick = action.onClick,
        enabled = action.enabled,
        modifier = modifier.height(52.dp).hapticTap(action.enabled),
        colors = androidx.wear.compose.material3.IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.primary
        )
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(
                imageVector = action.icon,
                contentDescription = tr(action.label),
                modifier = Modifier.size(if (action.recordedSeconds == null) 24.dp else 18.dp)
            )
            action.recordedSeconds?.let { seconds ->
                Text("${seconds}s", style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}
