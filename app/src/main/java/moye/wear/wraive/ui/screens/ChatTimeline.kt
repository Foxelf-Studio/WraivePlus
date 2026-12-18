package moye.wear.wraive.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.foundation.hierarchicalFocusGroup
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.ui.LocalUiLocaleTag
import moye.wear.wraive.ui.components.ChatMessageItem
import moye.wear.wraive.ui.components.rememberChatRotaryScrollableBehavior
import moye.wear.wraive.ui.navigation.SwipeBackGuard
import kotlinx.coroutines.withTimeoutOrNull
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private sealed interface ChatTimelineEntry {
    val key: String
    data class Date(val label: String) : ChatTimelineEntry { override val key = "date-$label" }
    data class Round(val message: ChatMessage) : ChatTimelineEntry { override val key = "round-${message.id}" }
}

// A single long body may occupy several rows.
internal fun chatTimelineIndex(items: List<ChatMessageItem>, id: String, hasOlder: Boolean): Int? {
    val index = items.indexOfFirst { it.key == id }
    return if (index >= 0) index + 1 + (if (hasOlder) 1 else 0) else null
}

internal fun chatTimelineRounds(messages: List<ChatMessage>): List<ChatMessage> =
    messages.filter { it.role == MessageRole.USER }.sortedBy { it.createdAt }

/** Observe the actual track bounds without taking scroll drags away from the chat list. */
internal fun Modifier.chatTimelineGesture(
    trackBounds: () -> Rect?,
    onLongPress: () -> Unit
): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (trackBounds()?.contains(down.position) != true) return@awaitEachGesture
        // Observe without consuming the press while waiting. A real drag on the
        // track must remain available to LazyColumn's scroll recognizer.
        val canceled = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val contact = event.changes.firstOrNull { it.id == down.id }
                if (contact == null || !contact.pressed ||
                    event.changes.any { it.id != down.id && it.pressed } ||
                    (contact.position - down.position).getDistance() > viewConfiguration.touchSlop
                ) break
            } while (true)
            true
        }
        if (canceled == null) {
            // Long press has won; consume the tail so neither the indicator's own
            // long-click action nor a parent click can trigger a second action.
            onLongPress()
            var pressed = true
            while (pressed) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.filter { it.id == down.id }.forEach { it.consume() }
                pressed = event.changes.any { it.id == down.id && it.pressed }
            }
        }
    }
}

@Composable
internal fun ChatTimelineIndicator(
    state: LazyListState,
    modifier: Modifier,
    onOpen: () -> Unit
) {
    val title = timelineText("会话时间轴", "Conversation timeline")
    ScrollIndicator(
        state = state,
        modifier = modifier.testTag("chat-timeline-indicator").semantics {
            contentDescription = title
            role = Role.Button
            // Services can activate the indicator without a timed hold.
            onClick(title) { onOpen(); true }
            onLongClick(title) { onOpen(); true }
        }
    )
}

@Composable
internal fun ChatTimelineOverlay(
    visibility: MutableTransitionState<Boolean>,
    messages: List<ChatMessage>,
    hasOlderMessages: Boolean,
    loading: Boolean = false,
    loadError: Boolean = false,
    onRetry: () -> Unit = {},
    onLoadOlderMessages: () -> Unit,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    // Keep the backdrop and back guard in place through the last frame of exit.
    if (visibility.isIdle && !visibility.targetState) return
    DisposableEffect(Unit) {
        SwipeBackGuard.lock()
        onDispose { SwipeBackGuard.unlock() }
    }
    BackHandler(onBack = onDismiss)
    val reduceMotion = LocalReduceMotion.current
    val enterMs = if (reduceMotion) 0 else 180
    val exitMs = if (reduceMotion) 0 else 150
    AnimatedVisibility(
        visibleState = visibility,
        enter = fadeIn(tween(enterMs)),
        exit = fadeOut(tween(exitMs))
    ) {
        val title = timelineText("会话时间轴", "Conversation timeline")
        val onClose by rememberUpdatedState(onDismiss)
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.66f))
                    .testTag("chat-timeline-scrim")
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            down.consume()
                            // A drag on the scrim is blocked but not treated as a tap.
                            var tap = true
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) tap = false
                                event.changes.forEach { it.consume() }
                                if (!change.pressed && tap) onClose()
                            } while (event.changes.any { it.pressed })
                        }
                    }
            )
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val roundScreen = LocalConfiguration.current.isScreenRound
                // A centered square contained within 68% of the smaller viewport
                // dimension keeps even its corners inside a round display's circle.
                val panelModifier = if (roundScreen) {
                    val safePanelSize = minOf(maxWidth, maxHeight) * 0.68f
                    Modifier.widthIn(max = safePanelSize).fillMaxWidth()
                        .heightIn(max = safePanelSize).fillMaxHeight()
                } else {
                    Modifier.widthIn(max = 410.dp).fillMaxWidth(0.86f)
                        .heightIn(max = 460.dp).fillMaxHeight(0.80f)
                }
                Column(
                    panelModifier
                        .animateEnterExit(
                            enter = scaleIn(tween(enterMs), initialScale = if (reduceMotion) 1f else 0.94f),
                            exit = scaleOut(tween(exitMs), targetScale = if (reduceMotion) 1f else 0.94f)
                        )
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .pointerInput(Unit) {
                            // Shield blank parts of the panel from the backdrop without consuming row gestures.
                            awaitPointerEventScope { while (true) awaitPointerEvent() }
                        }
                        .testTag("chat-timeline")
                        .semantics { paneTitle = title }
                        .hierarchicalFocusGroup(active = visibility.targetState)
                ) {
                    Text(
                        title,
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                            .semantics { heading() }.testTag("chat-timeline-title"),
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    val rounds = remember(messages) { chatTimelineRounds(messages) }
                    val locale = timelineLocale()
                    val timestamp = remember(locale) {
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
                    }
                    val dateHeader = remember(locale) { DateFormat.getDateInstance(DateFormat.MEDIUM, locale) }
                    val timelineEntries = remember(rounds, dateHeader) {
                        buildList {
                            var lastDate: String? = null
                            rounds.forEach { message ->
                                val date = dateHeader.format(Date(message.createdAt))
                                if (date != lastDate) {
                                    add(ChatTimelineEntry.Date(date))
                                    lastDate = date
                                }
                                add(ChatTimelineEntry.Round(message))
                            }
                        }
                    }
                    // Open on the latest prompt. Stable row keys then preserve the
                    // reading position when an older page is prepended.
                    val newest = timelineEntries.lastIndex + listOf(hasOlderMessages, loading, loadError).count { it }
                    val listState = rememberLazyListState(initialFirstVisibleItemIndex =
                        if (rounds.isEmpty()) 0 else newest)
                    var positioned by remember { mutableStateOf(rounds.isNotEmpty()) }
                    LaunchedEffect(rounds.isNotEmpty()) {
                        if (!positioned && rounds.isNotEmpty()) {
                            positioned = true
                            listState.requestScrollToItem(newest)
                        }
                    }
                    val focusRequester = remember { FocusRequester() }
                    // Re-enable the action after the next page arrives, without reacting to streamed replies.
                    var loadRequested by remember(messages.firstOrNull()?.id, hasOlderMessages) { mutableStateOf(false) }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp)
                            .requestFocusOnHierarchyActive()
                            .rotaryScrollable(rememberChatRotaryScrollableBehavior(listState), focusRequester)
                            .testTag("chat-timeline-list"),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp)
                    ) {
                        if (hasOlderMessages) {
                            item(key = "load-older") {
                                val isLoading = loadRequested
                                TimelineRow(
                                    title = if (isLoading) timelineText("正在加载…", "Loading…")
                                    else timelineText("加载更早消息", "Load older messages"),
                                    enabled = visibility.targetState && !isLoading,
                                    modifier = Modifier.testTag("chat-timeline-load-older"),
                                    onClick = {
                                        loadRequested = true
                                        onLoadOlderMessages()
                                    }
                                )
                            }
                        }
                        if (loading) {
                            item(key = "timeline-loading") {
                                Text(timelineText("正在加载…", "Loading…"), Modifier.padding(8.dp),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (loadError) {
                            item(key = "timeline-retry") {
                                TimelineRow(
                                    title = timelineText("加载失败，点击重试", "Loading failed. Retry"),
                                    enabled = visibility.targetState,
                                    modifier = Modifier.testTag("chat-timeline-retry"),
                                    onClick = onRetry
                                )
                            }
                        }
                        if (rounds.isEmpty() && !loading) {
                            item(key = "empty") {
                                Text(
                                    timelineText("暂无已加载的提问", "No loaded prompts"),
                                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        items(timelineEntries, key = { it.key }) { entry ->
                            when (entry) {
                                is ChatTimelineEntry.Date -> Text(
                                    entry.label,
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                                        .semantics { heading() }
                                        .testTag("chat-timeline-date"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                is ChatTimelineEntry.Round -> {
                                    val message = entry.message
                                    val snippet = timelineSnippet(message).ifBlank {
                                        timelineText("空白提问", "Empty prompt")
                                    }
                                    TimelineRow(
                                        title = snippet,
                                        timestamp = remember(message.createdAt, timestamp) {
                                            timestamp.format(Date(message.createdAt))
                                        },
                                        enabled = visibility.targetState,
                                        modifier = Modifier.testTag("chat-timeline-round-${message.id}"),
                                        onClick = { onSelect(message.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineRow(
    title: String,
    enabled: Boolean,
    modifier: Modifier,
    timestamp: String? = null,
    onClick: () -> Unit
) {
    Column(
        modifier.fillMaxWidth().heightIn(min = 48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (timestamp != null) {
            Text(
                timestamp,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun timelineSnippet(message: ChatMessage): String {
    val source = message.content.ifBlank { message.attachments.firstOrNull()?.name.orEmpty() }.trim()
    // Bound the preview even if a pasted prompt is large; don't split a surrogate pair.
    val limit = 144
    val end = if (source.length > limit && source[limit - 1].isHighSurrogate()) limit - 1 else limit
    val text = source.take(end).lineSequence().joinToString(" ") { it.trim() }
    return if (source.length > limit) "$text…" else text
}

@Composable
private fun timelineLocale(): Locale {
    val localeTag = LocalUiLocaleTag.current
    return if (localeTag == "system") LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    else Locale.forLanguageTag(localeTag)
}

@Composable
private fun timelineText(zh: String, en: String): String = if (timelineLocale().language == "zh") zh else en
