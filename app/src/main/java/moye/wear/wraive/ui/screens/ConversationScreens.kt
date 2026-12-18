package moye.wear.wraive.ui.screens

import androidx.compose.runtime.Composable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RevealDirection
import androidx.wear.compose.material3.RevealState
import androidx.wear.compose.material3.RevealValue
import androidx.wear.compose.material3.SwipeToReveal
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.rememberRevealState
import kotlinx.coroutines.launch
import java.io.OutputStream
import kotlin.math.abs
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.ui.components.ConfirmActionDialog
import moye.wear.wraive.ui.components.FullScreenEditor
import moye.wear.wraive.ui.components.WearTextField
import moye.wear.wraive.ui.components.WearActionButton
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.components.WearInfoCard
import moye.wear.wraive.ui.components.WearSectionHeader
import moye.wear.wraive.ui.components.WearScrollToTopButton
import moye.wear.wraive.ui.components.hapticTap
import moye.wear.wraive.ui.tr

private const val OlderHistoryPageSize = 5

@Composable
fun ConversationsScreen(
    conversations: List<Conversation>,
    generating: Set<String>,
    onOpen: (Conversation) -> Unit,
    onActions: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit,
    archived: Boolean = false,
    onMenu: (() -> Unit)? = null,
    onNewConversation: (() -> Unit)? = null,
    newConversationHint: String? = null,
    onSearch: (() -> Unit)? = null
) {
    val listState = rememberTransformingLazyColumnState()
    val scope = rememberCoroutineScope()
    val useChineseDates = tr("昨天") == "昨天"
    val deleteLabel = tr("删除会话")
    val manageLabel = tr("管理会话")
    var pendingDelete by remember { mutableStateOf<Conversation?>(null) }
    var pendingRevealState by remember { mutableStateOf<RevealState?>(null) }
    val sorted = conversations.sortedWith(
        compareByDescending<Conversation> { it.pinned }.thenByDescending { it.updatedAt }
    )
    val requestDeleteRow: (Conversation, RevealState) -> Unit = { conversation, revealState ->
        pendingDelete = conversation
        pendingRevealState = revealState
    }

    val pinned = sorted.filter { it.pinned }
    val unpinned = sorted.filterNot { it.pinned }
    val todayStart = remember { startOfTodayMillis() }
    val today = unpinned.filter { it.updatedAt >= todayStart }
    val older = unpinned.filter { it.updatedAt < todayStart }
    // Kept in the HOME back-stack entry: opening a chat and coming back must
    // not collapse the list. A fresh app launch starts from 0 again.
    var olderShown by rememberSaveable { mutableIntStateOf(0) }
    var olderPage by rememberSaveable { mutableIntStateOf(0) }
    val olderCount by rememberUpdatedState(older.size)
    val currentLimit = olderShown

    WearListScreen(
        title = if (archived) "归档会话" else "会话",
        modifier = if (archived) Modifier else Modifier.loadHistoryOnUpwardSwipe(
            listState = listState,
            pageLimit = currentLimit,
            canLoad = { olderShown == currentLimit && currentLimit in 1 until olderCount },
            onLoad = {
                olderPage += 1
                olderShown = (olderShown + OlderHistoryPageSize * olderPage).coerceAtMost(olderCount)
            }
        ),
        scrollState = listState,
        edgeButton = if (archived) null else ({ WearScrollToTopButton(listState) })
    ) {
        if (!archived && onNewConversation != null) {
            item(key = "new-conversation") {
                HomeActionsRow(onNewConversation, newConversationHint, onMenu, onSearch)
            }
        }
        if (conversations.isEmpty()) {
            item {
                if (archived) {
                    WearInfoCard("还没有归档会话", "归档后的会话会显示在这里。")
                } else {
                    WearInfoCard("还没有会话", "点击上方新对话，开始第一段对话。")
                }
            }
        }
        if (archived) {
            sorted.forEach { conversation ->
                item(key = conversation.id) {
                    ConversationRow(
                        conversation, generating, deleteLabel, manageLabel, listState,
                        onOpen, onActions, requestDeleteRow
                    )
                }
            }
        } else {
            pinned.forEach { conversation ->
                item(key = conversation.id) {
                    ConversationRow(
                        conversation, generating, deleteLabel, manageLabel, listState,
                        onOpen, onActions, requestDeleteRow
                    )
                }
            }
            if (older.isNotEmpty() && today.isNotEmpty()) {
                item(key = "today-header") { WearSectionHeader("今天") }
            }
            today.forEach { conversation ->
                item(key = conversation.id) {
                    ConversationRow(
                        conversation, generating, deleteLabel, manageLabel, listState,
                        onOpen, onActions, requestDeleteRow
                    )
                }
            }
            if (older.isNotEmpty()) {
                item(key = "older-toggle") {
                    val expanded = olderShown > 0
                    WearActionButton(
                        label = if (expanded) "折叠先前的会话" else "展开先前的会话",
                        secondary = tr("共 %d 条").format(older.size),
                        icon = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        onClick = {
                            olderPage = if (expanded) 0 else 1
                            olderShown = if (expanded) 0 else OlderHistoryPageSize.coerceAtMost(older.size)
                        }
                    )
                }
                if (olderShown > 0) {
                    var currentDay: String? = null
                    older.take(olderShown).forEach { conversation ->
                        val day = dayLabel(conversation.updatedAt, useChineseDates)
                        if (day != currentDay) {
                            item(key = "day-$day") { WearSectionHeader(day) }
                            currentDay = day
                        }
                        item(key = conversation.id) {
                            ConversationRow(
                                conversation, generating, deleteLabel, manageLabel, listState,
                                onOpen, onActions, requestDeleteRow
                            )
                        }
                    }
                    if (olderShown < older.size) {
                        // This marker moves when a page is appended. A distinct key
                        // prevents it from dragging the scroll anchor to the new end.
                        item(key = "older-more-$olderShown") {
                            WearSectionHeader("↑  ${tr("还剩 %d 条").format(older.size - olderShown)}")
                        }
                    }
                }
            }
        }
    }
    ConfirmActionDialog(
        visible = pendingDelete != null,
        title = "删除会话？",
        message = "删除后，会话及其中的消息将无法恢复。",
        confirmLabel = "确认删除",
        onDismiss = {
            val revealState = pendingRevealState
            pendingDelete = null
            pendingRevealState = null
            scope.launch { revealState?.animateTo(RevealValue.Covered) }
        },
        onConfirm = {
            val conversation = pendingDelete
            pendingDelete = null
            pendingRevealState = null
            conversation?.let(onDelete)
        }
    )
}

@Composable
internal fun HomeActionsRow(
    onNewConversation: () -> Unit,
    newConversationHint: String?,
    onMenu: (() -> Unit)?,
    onSearch: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val compact = maxWidth < 180.dp
        val actionSize = 52.dp
        val labelStyle = if (compact) {
            MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = 0.sp)
        } else MaterialTheme.typography.labelMedium
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onNewConversation,
                modifier = Modifier.weight(1f).height(actionSize).hapticTap(),
                contentPadding = PaddingValues(horizontal = if (compact) 2.dp else 5.dp, vertical = 0.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            ) {
                Column(
                    Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        Modifier.testTag("home-new-conversation-label"),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 1.dp else 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null,
                            modifier = Modifier.size(if (compact) 14.dp else 20.dp).testTag("home-new-conversation-add"))
                        Text(tr("新对话"), style = labelStyle, maxLines = 1,
                            overflow = TextOverflow.Ellipsis)
                    }
                    newConversationHint?.takeIf(String::isNotBlank)?.let { hint ->
                        Text(tr(hint), style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center)
                    }
                }
            }
            onMenu?.let { openMenu ->
                Button(
                    onClick = openMenu,
                    modifier = Modifier.size(actionSize).hapticTap(),
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Menu, contentDescription = tr("打开菜单"), modifier = Modifier.size(24.dp))
                    }
                }
            }
            onSearch?.let { search ->
                Button(
                    onClick = search,
                    modifier = Modifier.size(actionSize).hapticTap(),
                    shape = CircleShape,
                    contentPadding = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Search, contentDescription = tr("全局搜索"), modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
    }
}

// Observe at Initial so this sees the down position before any scrolling in the
// list, without taking touch events away from its scrolling or swipe actions.
private fun Modifier.loadHistoryOnUpwardSwipe(
    listState: TransformingLazyColumnState,
    pageLimit: Int,
    canLoad: () -> Boolean,
    onLoad: () -> Unit
): Modifier = pointerInput(listState, pageLimit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.type != PointerType.Touch || !canLoad() || listState.canScrollForward) {
            return@awaitEachGesture
        }

        var draggedUp = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val touch = event.changes.firstOrNull { it.id == down.id } ?: break
            if (event.changes.any { it.id != down.id && it.pressed }) break
            if (!touch.pressed) {
                // Append only on release, so the same drag cannot scroll through
                // the new page or trigger another increment.
                if (draggedUp && !touch.isConsumed && canLoad() && !listState.canScrollForward) {
                    onLoad()
                }
                break
            }
            if (!draggedUp) {
                val delta = touch.position - down.position
                val slop = viewConfiguration.touchSlop
                if (-delta.y > slop && -delta.y > abs(delta.x)) {
                    draggedUp = true
                } else if (delta.y > slop || abs(delta.x) > slop) {
                    break
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(
    conversation: Conversation,
    generating: Set<String>,
    deleteLabel: String,
    manageLabel: String,
    listState: TransformingLazyColumnState,
    onOpen: (Conversation) -> Unit,
    onActions: (Conversation) -> Unit,
    onRequestDelete: (Conversation, RevealState) -> Unit
) {
    val revealState = rememberRevealState()
    val scope = rememberCoroutineScope()
    val requestDelete = { onRequestDelete(conversation, revealState) }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && revealState.currentValue != RevealValue.Covered) {
            revealState.animateTo(RevealValue.Covered)
        }
    }
    SwipeToReveal(
        revealState = revealState,
        revealDirection = RevealDirection.RightToLeft,
        onSwipePrimaryAction = requestDelete,
        primaryAction = {
            PrimaryActionButton(
                onClick = requestDelete,
                icon = { Icon(Icons.Default.Delete, contentDescription = null) },
                text = { Text(deleteLabel) },
                containerColor = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer
            )
        },
        secondaryAction = {
            SecondaryActionButton(
                onClick = {
                    scope.launch {
                        revealState.snapTo(RevealValue.Covered)
                        onActions(conversation)
                    }
                },
                icon = { Icon(Icons.Default.MoreVert, contentDescription = manageLabel) }
            )
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        WearActionButton(
            label = conversation.title,
            secondary = if (conversation.id in generating) {
                "正在生成…"
            } else {
                conversation.lastMessagePreview
            },
            icon = when {
                conversation.pinned -> Icons.Default.PushPin
                conversation.archived -> Icons.Default.Archive
                else -> Icons.AutoMirrored.Filled.Chat
            },
            onClick = { onOpen(conversation) },
            modifier = Modifier.semantics {
                customActions = listOf(
                    CustomAccessibilityAction(deleteLabel) {
                        requestDelete()
                        true
                    },
                    CustomAccessibilityAction(manageLabel) {
                        onActions(conversation)
                        true
                    }
                )
            }
        )
    }
}

private fun dayLabel(millis: Long, chinese: Boolean): String {
    val zone = java.time.ZoneId.systemDefault()
    val date = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()
    val today = java.time.LocalDate.now(zone)
    return when (java.time.temporal.ChronoUnit.DAYS.between(date, today).toInt()) {
        1 -> "昨天"
        2 -> "前天"
        else -> if (!chinese) {
            date.format(java.time.format.DateTimeFormatter.ofPattern(
                if (date.year == today.year) "MMM d" else "MMM d, yyyy", java.util.Locale.ENGLISH))
        } else if (date.year == today.year) {
            "%d月%d日".format(date.monthValue, date.dayOfMonth)
        } else {
            "%d年%d月%d日".format(date.year, date.monthValue, date.dayOfMonth)
        }
    }
}

private fun startOfTodayMillis(): Long {
    val calendar = java.util.Calendar.getInstance()
    calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
    calendar.set(java.util.Calendar.MINUTE, 0)
    calendar.set(java.util.Calendar.SECOND, 0)
    calendar.set(java.util.Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

@Composable
fun ConversationActionsScreen(
    conversation: Conversation,
    onPin: () -> Unit,
    onArchive: () -> Unit,
    exportMarkdown: suspend (OutputStream) -> Unit,
    exportHtml: suspend (OutputStream) -> Unit,
    onDelete: () -> Unit,
    onRename: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportStatus by remember { mutableStateOf<String?>(null) }
    var confirmingDelete by remember(conversation.id) { mutableStateOf(false) }
    var editingTitle by remember(conversation.id) { mutableStateOf(false) }
    var title by remember(conversation.id, conversation.title) { mutableStateOf(conversation.title) }
    val markdownLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { exportMarkdown(it) }
                    ?: error("无法创建导出文件")
            }.onSuccess { exportStatus = "Markdown 已导出" }
                .onFailure { exportStatus = it.message }
        }
    }
    val htmlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { exportHtml(it) }
                    ?: error("无法创建导出文件")
            }.onSuccess { exportStatus = "HTML 已导出" }
                .onFailure { exportStatus = it.message }
        }
    }
    WearListScreen(conversation.title) {
        item {
            WearActionButton("编辑标题", {
                title = conversation.title
                editingTitle = true
            }, icon = Icons.Default.Edit)
        }
        item {
            WearActionButton(
                label = if (conversation.pinned) "取消置顶" else "置顶",
                icon = Icons.Default.PushPin,
                onClick = onPin
            )
        }
        item {
            WearActionButton(
                "导出 Markdown",
                { markdownLauncher.launch("${conversation.title}.md") },
                icon = Icons.Default.Download
            )
        }
        item {
            WearActionButton(
                "导出 HTML",
                { htmlLauncher.launch("${conversation.title}.html") },
                icon = Icons.Default.Code
            )
        }
        exportStatus?.let { status ->
            item { Text(tr(status), color = MaterialTheme.colorScheme.primary) }
        }
        item {
            WearActionButton(
                label = if (conversation.archived) "移出归档" else "归档",
                icon = Icons.Default.Archive,
                onClick = onArchive
            )
        }
        item {
            WearActionButton(
                label = "删除会话",
                icon = Icons.Default.Delete,
                danger = true,
                onClick = { confirmingDelete = true }
            )
        }
    }
    FullScreenEditor(
        visible = editingTitle,
        title = "编辑标题",
        onDismiss = { editingTitle = false },
        onSave = {
            onRename(title.trim())
            editingTitle = false
        },
        saveEnabled = title.isNotBlank()
    ) {
        item { WearTextField(title, { title = it }, "对话标题") }
    }
    ConfirmActionDialog(
        visible = confirmingDelete,
        title = "删除会话？",
        message = "删除后，会话及其中的消息将无法恢复。",
        confirmLabel = "确认删除",
        onDismiss = { confirmingDelete = false },
        onConfirm = {
            confirmingDelete = false
            onDelete()
        }
    )
}
