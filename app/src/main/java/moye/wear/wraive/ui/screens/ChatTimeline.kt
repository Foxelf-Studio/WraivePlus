package moye.wear.wraive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.ui.LocalUiLocaleTag
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.components.hapticTap
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private sealed interface ChatTimelineEntry {
    val key: String
    data class Date(val label: String) : ChatTimelineEntry { override val key = "date-$label" }
    data class Round(val message: ChatMessage) : ChatTimelineEntry { override val key = "round-${message.id}" }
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
internal fun ChatTimelineScreen(
    loadMessages: suspend () -> List<ChatMessage>,
    onSelect: (String) -> Unit
) {
    var rounds by remember { mutableStateOf<List<ChatMessage>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        failed = false
        try {
            rounds = chatTimelineRounds(loadMessages())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val locale = timelineLocale()
    val title = timelineText("会话时间轴", "Conversation timeline")
    val time = remember(locale) { DateFormat.getTimeInstance(DateFormat.SHORT, locale) }
    val entries = remember(rounds, locale) {
        val date = DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
        buildList {
            var previous: String? = null
            rounds.orEmpty().forEach { message ->
                val label = date.format(Date(message.createdAt))
                if (previous != label) add(ChatTimelineEntry.Date(label))
                previous = label
                add(ChatTimelineEntry.Round(message))
            }
        }
    }
    val listState = rememberTransformingLazyColumnState()
    LaunchedEffect(entries.size) {
        // The shared screen header occupies index zero.
        if (entries.isNotEmpty()) listState.scrollToItem(entries.size)
    }
    WearListScreen(
        title = title,
        modifier = Modifier.testTag("chat-timeline").semantics { paneTitle = title },
        scrollState = listState
    ) {
        when {
            failed -> item {
                TimelineRow(timelineText("加载失败，点击重试", "Loading failed. Retry"),
                    modifier = Modifier.testTag("chat-timeline-retry"), onClick = { retry++ })
            }
            rounds == null -> item { Text(timelineText("正在加载…", "Loading…")) }
            entries.isEmpty() -> item { Text(timelineText("暂无已加载的提问", "No prompts yet")) }
        }
        items(entries, key = { it.key }) { entry ->
            when (entry) {
                is ChatTimelineEntry.Date -> Text(
                    entry.label,
                    Modifier.fillMaxWidth().padding(vertical = 2.dp)
                        .semantics { heading() }.testTag("chat-timeline-date"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
                is ChatTimelineEntry.Round -> {
                    val message = entry.message
                    TimelineRow(
                        title = timelineSnippet(message).ifBlank { timelineText("空白提问", "Empty prompt") },
                        timestamp = remember(message.createdAt, time) { time.format(Date(message.createdAt)) },
                        modifier = Modifier.testTag("chat-timeline-round-${message.id}"),
                        onClick = { onSelect(message.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineRow(
    title: String,
    modifier: Modifier = Modifier,
    timestamp: String? = null,
    onClick: () -> Unit
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .hapticTap().clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (timestamp != null) {
            Text(timestamp, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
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
