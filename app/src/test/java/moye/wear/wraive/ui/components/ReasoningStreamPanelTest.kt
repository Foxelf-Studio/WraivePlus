package moye.wear.wraive.ui.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.LocalReduceMotion
import androidx.wear.compose.material3.MaterialTheme
import com.google.gson.Gson
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.ui.theme.LocalScreenRound
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-notround-night-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReasoningStreamPanelTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun edgeStretchReboundsAndOnlyANewWatchDragCanMoveChat() {
        lateinit var scope: kotlinx.coroutines.CoroutineScope
        compose.setContent { scope = rememberCoroutineScope() }
        for (watch in listOf(true, false)) {
            for (direction in listOf(-1f, 1f)) {
                val edge = ReasoningEdgeScroll(watch, scope, false).apply { height = 180 }
                val delta = Offset(0f, direction * 30f)
                compose.runOnIdle {
                    edge.beginGesture(false, false)
                    assertEquals(delta, edge.onPostScroll(delta, delta, NestedScrollSource.UserInput))
                    assertTrue(edge.stretch * direction > 0)
                    scope.launch { edge.onPreFling(Velocity.Zero) }
                }
                compose.mainClock.advanceTimeBy(1_000)
                compose.runOnIdle {
                    assertEquals(0f, edge.stretch, 0.001f)
                    assertEquals(delta, edge.onPostScroll(Offset.Zero, delta, NestedScrollSource.SideEffect))
                    assertTrue(edge.stretch * direction > 0)
                }
                compose.mainClock.advanceTimeBy(1_000)
                compose.runOnIdle {
                    assertEquals(0f, edge.stretch, 0.001f)
                    edge.beginGesture(top = direction > 0, bottom = direction < 0)
                    val blocked = edge.onPostScroll(Offset.Zero, delta, NestedScrollSource.UserInput)
                    assertEquals(if (watch) Offset.Zero else delta, blocked)
                    if (!watch) assertTrue(edge.stretch * direction > 0)
                }
            }
        }
    }

    @Test
    fun scrollbarKeepsItsLengthAtTheOneLineFinalChunk() {
        var primary = Color.Unspecified
        compose.setContent {
            WraiveTheme(dynamicColor = false, themeMode = "dark") {
                primary = MaterialTheme.colorScheme.primary
                ExpandedReasoning("推理\n".repeat(512) + "末尾")
            }
        }
        val panel = compose.onNodeWithTag("reasoning-scroll", useUnmergedTree = true)
        val track = compose.onNodeWithTag("reasoning-scrollbar", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        fun thumbRows(): List<Int> {
            val bitmap = captureScreen()
            return try {
                (track.top.roundToInt() until track.bottom.roundToInt()).filter { y ->
                    bitmap.getPixel(track.center.x.toInt(), y) == primary.toArgb()
                }
            } finally {
                bitmap.recycle()
            }
        }
        val start = thumbRows()
        assertTrue(start.isNotEmpty())
        assertEquals(track.top.roundToInt(), start.first())
        panel.performScrollToIndex(1)
        val middle = thumbRows()
        panel.performScrollToIndex(2)
        val end = thumbRows()
        assertTrue(start.first() < middle.first() && middle.first() < end.first())
        assertEquals(track.bottom.roundToInt() - 1, end.last())
        assertEquals(start.size.toFloat(), middle.size.toFloat(), 1f)
        assertEquals(start.size.toFloat(), end.size.toFloat(), 1f)
    }

    @Test
    fun previewUsesThreeRoundRowsOrFiveSquareRowsAndReducesRowsToFitTheScreen() {
        assertEquals(3, reasoningPreviewRows(round = true, screenHeightPx = 240f, lineHeightPx = 12f))
        assertEquals(5, reasoningPreviewRows(round = false, screenHeightPx = 240f, lineHeightPx = 12f))
        assertEquals(3, reasoningPreviewRows(round = false, screenHeightPx = 192f, lineHeightPx = 16f))
        assertEquals(2, reasoningPreviewRows(round = true, screenHeightPx = 192f, lineHeightPx = 26f))
        for (screen in listOf(192f, 240f)) {
            for (round in listOf(true, false)) {
                for (scale in listOf(0.8f, 1.3f)) {
                    val linePx = 16f * scale
                    val rows = reasoningPreviewRows(round, screen, linePx)
                    assertTrue("Scaled lines must stay under 30% of the physical display", rows * linePx <= screen * 0.30f)
                    assertTrue("Shape determines the maximum row count", rows in 1..if (round) 3 else 5)
                }
            }
        }
    }

    @Test
    fun roundInsetsKeepBothEdgesInsideTheNarrowestVisibleChordAndAwayFromTheTimeline() {
        for (size in listOf(192f, 240f)) {
            val panel = Rect(0f, size * 0.64f, size, size * 0.90f)
            val (start, end) = reasoningPreviewInsets(true, size, size, size, panel, 4f, 12f)
            val safe = Rect(panel.left + start, panel.top, panel.right - end, panel.bottom)
            assertCornersInsideCircle("$size dp content", safe, Rect(0f, 0f, size, size))
            assertTrue("The bar must move inward with the text", start > 4f)
            assertTrue("The timeline retains its horizontal reserve", safe.right <= size - 12f)
        }
        val (start, end) = reasoningPreviewInsets(true, 240f, 240f, 240f, Rect(0f, 90f, 240f, 150f), 4f, 60f)
        assertTrue("Timeline reserve also wins when it is wider than the circular inset", 240f - end <= 180f)
        assertTrue(start >= 4f)
        assertEquals(4f to 4f, reasoningPreviewInsets(false, 240f, 240f, 240f, null, 4f, 12f))
    }

    @Test
    fun absentOrOffscreenBoundsUseTheSafeFallbackWidth() {
        for (bounds in listOf(null, Rect(0f, 250f, 240f, 300f))) {
            val (start, end) = reasoningPreviewInsets(true, 240f, 240f, 240f, bounds, 4f, 12f)
            assertEquals("Unknown and fully offscreen windows keep the 66% fallback", 44.8f, start, 0.01f)
            assertEquals("Fallback remains symmetric outside the timeline reserve", 44.8f, end, 0.01f)
            assertTrue("Fallback content fits within the 66% chord plus margins", 240f - start - end <= 240f * 0.66f - 8f + 0.01f)
            assertTrue("Fallback keeps readable positive width", 240f - start - end > 0f)
        }
    }

    @Test
    fun partiallyVisiblePanelsAtTheCircularEdgeNeverRevertToTheWideFallbackChord() {
        val fallback = reasoningPreviewInsets(true, 240f, 240f, 240f, null, 4f, 12f)
        for (bounds in listOf(Rect(0f, 200f, 240f, 240f), Rect(0f, 220f, 240f, 260f),
            Rect(0f, -20f, 240f, 20f))) {
            val (start, end) = reasoningPreviewInsets(true, 240f, 240f, 240f, bounds, 4f, 12f)
            assertTrue("A panel touching or crossing the circle edge must shrink rather than jump to fallback: $bounds",
                240f - start - end < 240f - fallback.first - fallback.second)
            assertTrue("Edge insets must still leave a nonnegative layout width", 240f - start - end >= 0f)
        }
    }

    @Test
    fun tailBoundsLongInputsPreservesCompleteLinesAndKeepsTheLatestCharacters() {
        for (length in listOf(0, 1, 199, 200)) {
            val source = "甲".repeat(length)
            assertEquals(source, reasoningPreviewTail(source))
        }
        val lines = (1..2_000).map { "第${it}行🙂" }
        val source = lines.joinToString("\n")
        val tail = reasoningPreviewTail(source)
        assertTrue("Only a small suffix should be laid out", tail.length in 144..248)
        assertTrue(source.endsWith(tail))
        assertTrue("The tail must begin at a complete line", tail.substringBefore('\n') in lines)
        assertTrue(tail.endsWith(lines.last()))

        val unbroken = "甲".repeat(20_000) + "最新尾部"
        val unbrokenTail = reasoningPreviewTail(unbroken)
        assertTrue(unbrokenTail.length in 200..247)
        assertTrue(unbroken.endsWith(unbrokenTail))
        assertTrue(unbrokenTail.endsWith("最新尾部"))
    }

    @Test
    fun tailDoesNotSplitASurrogatePairOrMoveItsStartForEveryToken() {
        val source = "甲".repeat(47) + "🙂" + "乙".repeat(200)
        val tail = reasoningPreviewTail(source)
        assertFalse(tail.first().isLowSurrogate())
        assertFalse(tail.last().isHighSurrogate())
        assertTrue(source.endsWith(tail))

        val before = "甲".repeat(900)
        val suffix = "继续分析最新内容"
        assertEquals("Sub-line token updates must not continually shift the truncation boundary",
            reasoningPreviewTail(before) + suffix, reasoningPreviewTail(before + suffix))
    }

    @Test
    fun durationFormattingHandlesUnknownSubsecondMinuteBoundariesAndBothLocales() {
        val cases = listOf(
            Triple(-1L, "", ""), Triple(0L, "", ""), Triple(999L, "0 秒", "0 s"),
            Triple(1_000L, "1 秒", "1 s"), Triple(59_999L, "59 秒", "59 s"),
            Triple(60_000L, "1 分 0 秒", "1 m 0 s"), Triple(63_000L, "1 分 3 秒", "1 m 3 s"),
            Triple(960_000L, "16 分 0 秒", "16 m 0 s")
        )
        cases.forEach { (elapsed, chinese, english) ->
            assertEquals(chinese, formatReasoningDuration(elapsed))
            assertEquals(english, formatReasoningDuration(elapsed, chinese = false))
        }
    }

    @Test
    fun reasoningDurationReadsOldJsonAndItsCompactAliasAndSurvivesStatusCopies() {
        val gson = Gson()
        val message = ChatMessage(id = "reply", conversationId = "chat", role = MessageRole.ASSISTANT,
            content = "", reasoning = "思考", status = MessageStatus.STREAMING)
        val oldJson = gson.toJsonTree(message).asJsonObject.apply { remove("reasoningMs") }
        val oldMessage = gson.fromJson(oldJson, ChatMessage::class.java)
        assertEquals("Old messages without the new field remain valid", 0L, oldMessage.reasoningMs)
        oldJson.addProperty("o", 63_000L)
        val aliased = gson.fromJson(oldJson, ChatMessage::class.java)
        assertEquals(63_000L, aliased.reasoningMs)
        assertEquals(63_000L, aliased.copy(status = MessageStatus.CANCELLED).reasoningMs)
        assertEquals(63_000L, gson.fromJson(gson.toJson(aliased), ChatMessage::class.java).reasoningMs)
    }

    @Test
    fun streamingAcrossChunkThresholdRetainsRowsAndAcceptsSameLengthEdits() {
        val message = mutableStateOf(ChatMessage(
            id = "reply", conversationId = "chat", role = MessageRole.ASSISTANT,
            content = "文字。".repeat(1_333), status = MessageStatus.STREAMING
        ))
        var emptyFrame = false
        var rendered = ""
        compose.setContent {
            val current = message.value
            val prepared = rememberPreparedChatItems("chat", listOf(current), true)
            SideEffect {
                if (prepared.items.isEmpty()) emptyFrame = true
                rendered = prepared.items.joinToString("") { it.bodyText ?: it.message.content }
            }
        }
        compose.runOnIdle { message.value = message.value.copy(content = message.value.content + "。") }
        compose.waitUntil(15_000) {
            compose.waitForIdle()
            rendered == message.value.content
        }
        compose.runOnIdle { message.value = message.value.copy(content = message.value.content.dropLast(1) + "！") }
        compose.waitUntil(15_000) {
            compose.waitForIdle()
            rendered == message.value.content
        }
        assertFalse("Background preparation must not remove the visible reply", emptyFrame)
    }

    @Test
    fun everyLongStreamingCompositionHasTheCurrentFullItemWithoutAnEmptyPreparationFrame() {
        val message = mutableStateOf(ChatMessage(
            id = "reply", conversationId = "chat", role = MessageRole.ASSISTANT,
            content = "", reasoning = "长思考\n".repeat(2_100), status = MessageStatus.STREAMING
        ))
        val observations = mutableListOf<PreparationObservation>()
        compose.setContent {
            val current = message.value
            val prepared = rememberPreparedChatItems("chat", listOf(current), false)
            SideEffect {
                observations += PreparationObservation(
                    length = current.reasoning.length,
                    ready = prepared.matches(listOf(current), false),
                    parts = prepared.items.map { it.part },
                    currentText = prepared.items.singleOrNull()?.message?.reasoning == current.reasoning
                )
            }
        }
        val expectedLengths = mutableSetOf(message.value.reasoning.length)
        repeat(12) { index ->
            compose.runOnIdle {
                message.value = message.value.copy(reasoning = message.value.reasoning + "\n最新增量 $index",
                    updatedAt = message.value.updatedAt + 1)
                expectedLengths += message.value.reasoning.length
            }
            compose.waitForIdle()
        }
        compose.runOnIdle {
            assertTrue("The observer must see the initial input and every update", observations.map { it.length }.toSet().containsAll(expectedLengths))
            observations.forEach { observed ->
                assertTrue("Exercise the >=8000-character path", observed.length >= 8_000)
                // SideEffect sees every committed composition, including the empty frame that
                // the former worker path published before its asynchronous result arrived.
                assertTrue("No placeholder frame at length ${observed.length}", observed.ready)
                assertEquals(listOf(MessagePart.FULL), observed.parts)
                assertTrue("Each frame must render the current reasoning rather than a stale plan", observed.currentText)
            }
        }
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-night-mdpi")
    fun round192SupportsBothDisplayScalesAndLightDarkAndDynamicPalettes() = assertPanelMatrix(192, round = true)

    @Test
    @Config(qualifiers = "w240dp-h240dp-round-night-mdpi")
    fun round240SupportsBothDisplayScalesAndLightDarkAndDynamicPalettes() = assertPanelMatrix(240, round = true)

    @Test
    fun square240SupportsBothDisplayScalesAndLightDarkAndDynamicPalettes() = assertPanelMatrix(240, round = false)

    @Test
    fun rowCountUsesTheProvidedScreenShapeInsteadOfTheDeviceConfiguration() {
        assertFalse(compose.activity.resources.configuration.isScreenRound)
        val round = mutableStateOf(true)
        compose.setContent {
            WraiveTheme(dynamicColor = false, themeMode = "dark") {
                CompositionLocalProvider(LocalScreenRound provides round.value, LocalReduceMotion provides true) {
                    MaterialTheme(typography = MaterialTheme.typography.copy(
                        bodySmall = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp, lineHeight = 12.sp)
                    )) {
                        ReasoningStreamPanel("甲\n".repeat(30))
                    }
                }
            }
        }
        assertEquals("LocalScreenRound=true must cap at three 12px lines", 36f, panelBounds().height, 1f)
        compose.runOnIdle { round.value = false }
        assertEquals("LocalScreenRound=false must allow five 12px lines", 60f, panelBounds().height, 1f)
    }

    @Test
    fun completeNewLinesSlideForAtMost150msWhileTokensAndReducedMotionStayStill() {
        // 679 UTF-16 units: the next complete line crosses the bounded-tail batch
        // threshold, so truncating old measured lines must preserve its animation.
        val reasoning = mutableStateOf("甲\n".repeat(339) + "乙")
        val reduceMotion = mutableStateOf(false)
        compose.setContent {
            WraiveTheme(dynamicColor = false, themeMode = "dark") {
                CompositionLocalProvider(LocalScreenRound provides false, LocalReduceMotion provides reduceMotion.value) {
                    MaterialTheme(typography = MaterialTheme.typography.copy(
                        bodySmall = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp, lineHeight = 12.sp)
                    )) {
                        ReasoningStreamPanel(reasoning.value)
                    }
                }
            }
        }
        compose.waitForIdle()
        fun textBottom(): Float {
            val text = compose.onNodeWithTag("reasoning-stream-text", useUnmergedTree = true).fetchSemanticsNode()
            return text.positionInRoot.y + text.size.height
        }
        val bottom = panelBounds().bottom
        assertEquals("Initial content must align to the window bottom", bottom, textBottom(), 1f)
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnIdle { reasoning.value += "\n丙" }
            // Text measurement runs in the Android layout pass, which the Compose
            // clock does not drive. Flush that pass before sampling the next effect.
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(64)
            compose.waitForIdle()
            val animatedBottom = textBottom()
            assertTrue("Adding a whole line must start a downward offset that slides back upward: bottom=$bottom, animated=$animatedBottom",
                animatedBottom > bottom + 1f)
            compose.mainClock.advanceTimeBy(150)
            assertEquals("Line animation must finish within 150ms", bottom, textBottom(), 1f)

            compose.runOnIdle { reasoning.value += "丁" }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(64)
            assertEquals("A token that does not wrap must not restart the line animation", bottom, textBottom(), 1f)

            compose.runOnIdle { reduceMotion.value = true; reasoning.value += "\n戊" }
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.mainClock.advanceTimeBy(64)
            assertEquals("Reduced motion must place the newest line immediately", bottom, textBottom(), 1f)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    private fun assertPanelMatrix(sizeDp: Int, round: Boolean) {
        val appearances = listOf(0.8f, 1.3f).flatMap { scale ->
            listOf(PanelAppearance(scale, "light", false), PanelAppearance(scale, "dark", false),
                PanelAppearance(scale, "dark", true))
        }
        val appearance = mutableStateOf(appearances.first())
        val reasoning = mutableStateOf("甲")
        lateinit var metrics: PanelMetrics
        val physicalDensity = compose.activity.resources.displayMetrics.density
        val physicalSize = sizeDp * physicalDensity
        val bottomReservePx = physicalSize * 0.12f
        compose.setContent {
            val current = appearance.value
            WraiveTheme(dynamicColor = current.dynamic, themeMode = current.theme, displayScale = current.scale) {
                CompositionLocalProvider(LocalScreenRound provides round, LocalReduceMotion provides true) {
                    val density = LocalDensity.current
                    val style = MaterialTheme.typography.bodySmall
                    val line = style.lineHeight.takeIf { it.isSp && it.value > 0f }
                        ?: ((style.fontSize.takeIf { it.isSp } ?: 14.sp) * 1.45f)
                    val scheme = MaterialTheme.colorScheme
                    SideEffect {
                        metrics = PanelMetrics(
                            linePx = with(density) { line.toPx() }, density = density.density,
                            fontScale = density.fontScale, textColor = scheme.onSurfaceVariant,
                            background = scheme.surfaceContainerLow
                        )
                    }
                    Box(Modifier.fillMaxSize().background(scheme.surfaceContainerLow).testTag("panel-test-screen")) {
                        Box(Modifier.fillMaxSize().padding(bottom = with(density) { bottomReservePx.toDp() })) {
                            ReasoningStreamPanel(reasoning.value, Modifier.align(Alignment.BottomCenter))
                        }
                    }
                }
            }
        }
        appearances.forEach { current ->
            compose.runOnIdle { appearance.value = current; reasoning.value = "甲" }
            compose.waitForIdle()
            val label = "$sizeDp dp, round=$round, $current"
            assertEquals("$label must scale density", physicalDensity * current.scale, metrics.density, 0.001f)
            assertEquals("$label must preserve fontScale", compose.activity.resources.configuration.fontScale, metrics.fontScale, 0.001f)
            val singleLineHeight = panelBounds().height

            compose.runOnIdle { reasoning.value = "甲\n乙" }
            val twoLineHeight = panelBounds().height
            val expectedRows = minOf(if (round) 3 else 5, floor(physicalSize * 0.30f / metrics.linePx).toInt().coerceAtLeast(1))
            assertTrue("$label should naturally grow while below its row cap", twoLineHeight > singleLineHeight)
            compose.runOnIdle { reasoning.value = "旧行\n".repeat(100) + "最新尾行" }
            compose.waitForIdle()
            val panel = panelBounds()
            assertEquals("$label must cap to the shape and physical-height row budget", expectedRows * metrics.linePx, panel.height, 1f)
            assertTrue("$label must occupy no more than 30% of the physical display", panel.height <= physicalSize * 0.30f + 1f)
            assertTrue("$label must leave the bottom control reserve free", panel.bottom <= physicalSize - bottomReservePx + 1f)
            assertTrue("$label starts compact rather than reserving the full window for one line", singleLineHeight < panel.height)
            assertPassiveAndSilent()

            val screen = compose.onNodeWithTag("panel-test-screen").fetchSemanticsNode().boundsInRoot
            assertEquals(physicalSize, screen.width, 1f)
            assertEquals(physicalSize, screen.height, 1f)
            val text = compose.onNodeWithTag("reasoning-stream-text", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            val bar = compose.onNodeWithTag("reasoning-stream-bar", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertEquals("$label bar retains its own narrow width", 2f * metrics.density, bar.width, 1f)
            assertTrue("$label leaves a gap between bar and text", text.left - bar.right >= 6f * metrics.density)
            if (round) {
                assertCornersInsideCircle("$label text", text, screen)
                assertCornersInsideCircle("$label bar", bar, screen)
                assertTrue("$label reserves room at the timeline edge", text.right <= screen.right - 12f * metrics.density + 1f)
            }

            val before = captureScreen()
            try {
                val output = File("build/reports/reasoning-stream").apply { mkdirs() }
                val imageName = "panel-${sizeDp}-${if (round) "round" else "square"}-${current.scale}-${current.theme}-${current.dynamic}.png"
                File(output, imageName).outputStream().use { stream ->
                    assertTrue(before.compress(Bitmap.CompressFormat.PNG, 100, stream))
                }
                val lastLine = Rect(text.left, panel.bottom - metrics.linePx, text.right, panel.bottom)
                assertTrue("$label must paint the last line with the active onSurfaceVariant role",
                    countPixelsBlendedWithRole(before, lastLine, metrics.textColor, metrics.background) > 2)
                assertTrue("$label bar must remain visible against the active surface",
                    countPixelsDifferentFrom(before, bar, metrics.background) > 2)
                compose.runOnIdle { reasoning.value = "旧行\n".repeat(100) + "龘龘龘龘" }
                compose.waitForIdle()
                val after = captureScreen()
                try {
                    assertTrue("$label must visibly replace the newest line at the bottom despite cleared text semantics",
                        countChangedPixels(before, after, lastLine) > 2)
                    assertEquals("$label completed lines above the latest line must not jump with a same-line update", 0,
                        countChangedPixels(before, after, Rect(text.left, panel.top + metrics.linePx * 0.4f,
                            text.right, panel.bottom - metrics.linePx * 1.1f)))
                } finally { after.recycle() }
            } finally { before.recycle() }
        }
    }

    private fun assertPassiveAndSilent() {
        compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true).assertIsDisplayed()
        // Cleared semantics are part of the accessibility contract; visual content is
        // checked from rendered pixels rather than by querying its hidden text.
        compose.onNodeWithText("最新尾行", substring = true, useUnmergedTree = true).assertDoesNotExist()
        for (tag in listOf("reasoning-stream-panel", "reasoning-stream-text", "reasoning-stream-bar")) {
            val config = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().config
            assertFalse("$tag must not receive scrolling gestures", config.contains(SemanticsActions.ScrollBy))
            assertFalse("$tag must not expose a nested scroll container", config.contains(SemanticsProperties.VerticalScrollAxisRange))
            assertFalse("$tag must not announce token updates", config.contains(SemanticsProperties.LiveRegion))
            assertFalse("$tag must not expose preview text to TalkBack", config.contains(SemanticsProperties.Text))
            assertFalse("$tag must not enable selection", config.contains(SemanticsActions.SetSelection))
        }
    }

    private fun panelBounds() = compose.onNodeWithTag("reasoning-stream-panel", useUnmergedTree = true)
        .fetchSemanticsNode().boundsInRoot

    private fun assertCornersInsideCircle(label: String, bounds: Rect, screen: Rect) {
        val center = screen.center
        val radius = minOf(screen.width, screen.height) / 2f
        listOf(bounds.topLeft, bounds.topRight, bounds.bottomLeft, bounds.bottomRight).forEach { corner ->
            assertTrue("$label escapes the safe circular chord: bounds=$bounds, corner=$corner",
                (corner - center).getDistance() <= radius + 1f)
        }
    }

    private fun captureScreen(): Bitmap = compose.runOnIdle {
        val decor = compose.activity.window.decorView
        Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888).also { decor.draw(Canvas(it)) }
    }

    private fun countPixelsBlendedWithRole(bitmap: Bitmap, bounds: Rect, color: Color, background: Color): Int {
        val expected = color.toArgb()
        val backdrop = background.toArgb()
        val foregroundChannels = listOf(android.graphics.Color.red(expected), android.graphics.Color.green(expected), android.graphics.Color.blue(expected))
        val backgroundChannels = listOf(android.graphics.Color.red(backdrop), android.graphics.Color.green(backdrop), android.graphics.Color.blue(backdrop))
        val strongestChannel = (0..2).maxBy { abs(foregroundChannels[it] - backgroundChannels[it]) }
        return countPixels(bitmap, bounds) { pixel ->
            val actual = listOf(android.graphics.Color.red(pixel), android.graphics.Color.green(pixel), android.graphics.Color.blue(pixel))
            val alpha = (actual[strongestChannel] - backgroundChannels[strongestChannel]).toFloat() /
                (foregroundChannels[strongestChannel] - backgroundChannels[strongestChannel])
            // Small glyphs contain antialiased edges rather than a fully opaque ink pixel.
            // DstIn also attenuates the bottom fade. Both must blend along this exact role's
            // color vector; an unrelated hardcoded ink has a different channel ratio.
            alpha in 0.35f..1.01f && (0..2).all { channel ->
                abs(actual[channel] - (backgroundChannels[channel] + alpha *
                    (foregroundChannels[channel] - backgroundChannels[channel]))) <= 3f
            }
        }
    }

    private fun countPixelsDifferentFrom(bitmap: Bitmap, bounds: Rect, color: Color): Int =
        countPixels(bitmap, bounds) { it != color.toArgb() }

    private fun countChangedPixels(before: Bitmap, after: Bitmap, bounds: Rect): Int {
        var changed = 0
        for (y in bounds.top.roundToInt().coerceAtLeast(0) until bounds.bottom.roundToInt().coerceAtMost(before.height)) {
            for (x in bounds.left.roundToInt().coerceAtLeast(0) until bounds.right.roundToInt().coerceAtMost(before.width)) {
                if (before.getPixel(x, y) != after.getPixel(x, y)) changed++
            }
        }
        return changed
    }

    private fun countPixels(bitmap: Bitmap, bounds: Rect, predicate: (Int) -> Boolean): Int {
        var count = 0
        for (y in bounds.top.roundToInt().coerceAtLeast(0) until bounds.bottom.roundToInt().coerceAtMost(bitmap.height)) {
            for (x in bounds.left.roundToInt().coerceAtLeast(0) until bounds.right.roundToInt().coerceAtMost(bitmap.width)) {
                if (predicate(bitmap.getPixel(x, y))) count++
            }
        }
        return count
    }

    private data class PanelAppearance(val scale: Float, val theme: String, val dynamic: Boolean)
    private data class PanelMetrics(val linePx: Float, val density: Float, val fontScale: Float, val textColor: Color, val background: Color)
    private data class PreparationObservation(val length: Int, val ready: Boolean, val parts: List<MessagePart>, val currentText: Boolean)
}
