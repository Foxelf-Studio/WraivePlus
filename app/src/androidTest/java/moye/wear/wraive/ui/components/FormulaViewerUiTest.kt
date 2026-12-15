package moye.wear.wraive.ui.components

import android.graphics.Bitmap
import android.graphics.RectF
import android.os.SystemClock
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

class FormulaViewerUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var messageLongPresses = 0
    private lateinit var messageScroll: ScrollState
    private lateinit var messageScope: CoroutineScope

    @Test
    fun inlineDisplayAndTableFormulasOpenAndVectorViewerZoomsAndResets() {
        showMessage()
        listOf("\\frac{a}{b}", "\\operatorname{proj}_{b}a=\\frac{a\\cdot b}{|b|^2}b",
            "\\sum_{n=1}^{8}\\frac{1}{n^2}", "\\sqrt{x^2+y^2}").forEachIndexed { index, source ->
            tapFormula(source)
            compose.onNodeWithTag("formula-viewer").assertIsDisplayed()
            compose.waitUntil(10_000) {
                compose.onNodeWithTag("formula-zoom-in").fetchSemanticsNode().config
                    .contains(SemanticsProperties.Disabled).not()
            }
            assertZoom("100%")
            compose.onNodeWithTag("formula-viewer-canvas").performTouchInput { click(center) }
            compose.onNodeWithTag("formula-viewer").assertIsDisplayed()
            compose.onNodeWithTag("formula-zoom-in").performClick()
            assertZoom("150%")
            compose.onNodeWithTag("formula-reset").performClick()
            assertZoom("100%")
            compose.onNodeWithTag("formula-viewer-canvas").performTouchInput { doubleClick(center) }
            assertZoom("250%")
            compose.onNodeWithTag("formula-viewer-canvas").performTouchInput {
                val a = Offset(center.x - 60f, center.y)
                val b = Offset(center.x + 60f, center.y)
                down(0, a)
                down(1, b)
                moveTo(0, a - Offset(60f, 0f), delayMillis = 100)
                moveTo(1, b + Offset(60f, 0f), delayMillis = 100)
                up(0)
                up(1)
            }
            val zoom = compose.onNodeWithTag("formula-viewer-canvas").fetchSemanticsNode()
                .config[SemanticsProperties.StateDescription].removeSuffix("%").toInt()
            assertTrue("Pinch must zoom the vector formula without dismissing", zoom > 250)
            if (index == 1) saveScreenshot("formula-viewer-zoomed-phone.png")
            compose.onNodeWithTag("formula-reset").performClick()
            assertZoom("100%")
            compose.onNodeWithTag("formula-close").performClick()
            compose.onNodeWithTag("formula-viewer").assertDoesNotExist()
        }
        assertEquals(0, messageLongPresses)
    }

    @Test
    fun longPressKeepsNativeSelectionAndDoesNotOpenViewerOrMessageActions() {
        showMessage()
        val (view, bounds) = formulaOnScreen("\\frac{a}{b}")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val time = SystemClock.uptimeMillis()
        instrumentation.sendPointerSync(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY(), 0))
        SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout().toLong() + 150)
        instrumentation.sendPointerSync(MotionEvent.obtain(time, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY(), 0))
        instrumentation.waitForIdleSync()
        compose.onNodeWithTag("formula-viewer").assertDoesNotExist()
        compose.runOnIdle { assertTrue("Long press must enter native text selection", view.hasSelection()) }
        assertEquals("The message's long-press action must not steal formula selection", 0, messageLongPresses)
    }

    @Test
    fun freePanAtResetZoomCanMoveFormulaOffScreenAndResetRestoresItWithoutBlankTapExit() {
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                var visible by remember { mutableStateOf(true) }
                if (visible) FormulaViewer(FormulaPreview("\\left(x+\\frac{E}{2}\\right)^2=\\frac{a+b}{c+d}", 24f, android.graphics.Color.WHITE)) { visible = false }
            }
        }
        compose.waitUntil(10_000) {
            compose.onNodeWithTag("formula-viewer-canvas").fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "100%"
        }
        fun centerInk(): Int {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            instrumentation.waitForIdleSync()
            val bitmap = instrumentation.uiAutomation.takeScreenshot()
            val pixels = IntArray(bitmap.width * bitmap.height)
            bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
            val ink = (bitmap.height * 2 / 5 until bitmap.height * 3 / 5).sumOf { y ->
                (bitmap.width / 8 until bitmap.width * 7 / 8).count { x ->
                    val color = pixels[y * bitmap.width + x]
                    android.graphics.Color.red(color) > 150 && android.graphics.Color.green(color) > 150
                }
            }
            bitmap.recycle()
            return ink
        }
        // Ready semantics can be published before the compositor presents that frame.
        compose.waitUntil(5_000) { centerInk() > 50 }
        compose.onNodeWithTag("formula-viewer-canvas").performTouchInput { click(center) }
        compose.onNodeWithTag("formula-viewer").assertIsDisplayed()
        repeat(4) {
            compose.onNodeWithTag("formula-viewer-canvas").performTouchInput {
                val start = Offset(width * 0.2f, height * 0.5f)
                down(start)
                moveTo(Offset(width * 0.8f, start.y), delayMillis = 200)
                up()
            }
        }
        assertZoom("100%")
        assertTrue("Free pan at 1x must not be clamped to the screen", centerInk() < 10)
        compose.onNodeWithTag("formula-reset").performClick()
        compose.waitUntil(5_000) { centerInk() > 50 }
        saveScreenshot("formula-viewer-free-pan-reset.png")
        compose.onNodeWithTag("formula-close").performClick()
        compose.onNodeWithTag("formula-viewer").assertDoesNotExist()
    }

    private fun showMessage() {
        val source = "行内公式 ${'$'}\\frac{a}{b}${'$'}，可点击查看。\n\n" +
            "- 列表中的完整公式：${'$'}\\operatorname{proj}_{b}a=\\frac{a\\cdot b}{|b|^2}b${'$'}。\n\n" +
            "${'$'}${'$'}\n\\sum_{n=1}^{8}\\frac{1}{n^2}\n${'$'}${'$'}\n\n" +
            "| 公式 | 说明 |\n|---|---|\n| ${'$'}\\sqrt{x^2+y^2}${'$'} | 表格公式 |"
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                messageScroll = rememberScrollState()
                messageScope = rememberCoroutineScope()
                Column(Modifier.fillMaxSize().background(Color.Black).verticalScroll(messageScroll).padding(24.dp)) {
                    MessageBubble(ChatMessage(conversationId = "viewer", role = MessageRole.ASSISTANT, content = source),
                        showReasoning = false, markdownEnabled = true, onLongClick = { messageLongPresses++ },
                        onReasoningToggle = {}, reasoningExpanded = false)
                }
            }
        }
        compose.waitUntil(20_000) {
            val spans = views(compose.activity.window.decorView).flatMap { view ->
                val text = view.text as? Spanned ?: return@flatMap emptyList<JLatexAsyncDrawableSpan>()
                text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).toList()
            }
            spans.size == 4 && spans.all { it.drawable.hasResult() }
        }
    }

    private fun tapFormula(source: String) {
        val (_, bounds) = formulaOnScreen(source)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val time = SystemClock.uptimeMillis()
        instrumentation.sendPointerSync(MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, bounds.centerX(), bounds.centerY(), 0))
        instrumentation.sendPointerSync(MotionEvent.obtain(time, time + 70, MotionEvent.ACTION_UP, bounds.centerX(), bounds.centerY(), 0))
        instrumentation.waitForIdleSync()
        compose.waitForIdle()
    }

    private fun formulaOnScreen(source: String): Pair<MarkdownTextView, RectF> {
        lateinit var result: Pair<MarkdownTextView, RectF>
        fun locate() = compose.runOnIdle {
            val view = views(compose.activity.window.decorView).filterIsInstance<MarkdownTextView>().first { view ->
                val text = view.text as? Spanned ?: return@first false
                text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).any { it.drawable.destination.trim() == source }
            }
            val text = view.text as Spanned
            val span = text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).first { it.drawable.destination.trim() == source }
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            result = view to requireNotNull(view.formulaBounds(span)).apply { offset(location[0].toFloat(), location[1].toFloat()) }
        }
        locate()
        compose.runOnIdle {
            // The same fixture is taller than a 192dp watch. Bring the target into view
            // before injecting touch, rather than tapping another window/off-screen content.
            val target = messageScroll.value + result.second.centerY() - compose.activity.resources.displayMetrics.heightPixels / 2f
            messageScope.launch { messageScroll.scrollTo(target.toInt().coerceIn(0, messageScroll.maxValue)) }
        }
        compose.waitForIdle()
        locate()
        return result
    }

    private fun assertZoom(expected: String) {
        compose.waitForIdle()
        assertEquals(expected, compose.onNodeWithTag("formula-viewer-canvas").fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    private fun views(view: View): List<TextView> = buildList {
        if (view is TextView) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(views(view.getChildAt(it))) }
    }

    private fun saveScreenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.waitForIdleSync()
        val image = instrumentation.uiAutomation.takeScreenshot()
        File(instrumentation.targetContext.getExternalFilesDir(null), name).outputStream().use {
            image.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
