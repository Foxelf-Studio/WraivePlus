package moye.wear.wraive.ui.components

import android.graphics.Bitmap
import android.text.Spanned
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import io.noties.markwon.ext.latex.JLatexAsyncDrawableSpan
import java.io.File
import kotlinx.coroutines.launch
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FormulaRenderUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun formulaCellsRetainTheirFullHeightWhenReasoningIsToggled() {
        val expanded = mutableStateOf(false)
        val body = """
            | 物理量 | 定义 |
            | --- | --- |
            | 电势 | $\varphi=\frac{E_p}{q}$ |
            | 电势差 | ${'$'}U_{AB}=\varphi_A-\varphi_B$ |
            | 电势能 | ${'$'}E_p=q\varphi$ |
            | 电场力做功 | ${'$'}W_{AB}=qU_{AB}$ |
            | 匀强电场 | ${'$'}U=Ed$ |
            | 点电荷电势 | $\varphi=k\frac{Q}{r}$ |
        """.trimIndent()
        val message = ChatMessage(id = "electric", conversationId = "test", role = MessageRole.ASSISTANT,
            content = body, reasoning = "逐项检查公式。\n".repeat(80))
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
                    MessageBubble(message, true, true, {}, reasoningExpanded = expanded.value,
                        onReasoningToggle = { expanded.value = !expanded.value })
                }
            }
        }
        repeat(4) {
            compose.runOnIdle { expanded.value = true }
            compose.runOnIdle { expanded.value = false }
            compose.waitUntil(15_000) {
                val spans = textViews(compose.activity.window.decorView).flatMap(::formulas)
                spans.size == 6 && spans.all { it.drawable.hasResult() }
            }
            compose.waitForIdle()
            compose.runOnIdle {
                textViews(compose.activity.window.decorView).filterIsInstance<MarkdownTextView>().forEach { view ->
                    val available = view.height - view.compoundPaddingTop - view.compoundPaddingBottom
                    assertTrue("Clipped table text: ${view.text}", view.layout.height <= available)
                    formulas(view).forEach { span ->
                        val bounds = requireNotNull(view.formulaBounds(span))
                        assertTrue("Clipped ${view.text}: $bounds in ${view.height}",
                            bounds.top >= -1 && bounds.bottom <= view.height + 1)
                    }
                }
            }
        }
    }

    @Test
    fun realProjectionReplyRendersAbsoluteValuesAndFitsIndentedCoordinates() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val markdown = instrumentation.context.assets.open("projection-reply.txt").bufferedReader().use { it.readText() }
        lateinit var scrollTo: (Int) -> Unit
        var scrollPosition: () -> Int = { 0 }
        compose.setContent {
            val scroll = rememberScrollState()
            val scope = rememberCoroutineScope()
            scrollTo = { value -> scope.launch { scroll.scrollTo(value) } }
            scrollPosition = { scroll.value }
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                Column(
                    Modifier.fillMaxSize().background(Color.Black)
                        .verticalScroll(scroll).padding(horizontal = 20.dp, vertical = 36.dp)
                ) {
                    MarkdownMessageText(markdown, Color.White)
                }
            }
        }
        compose.waitUntil(20_000) {
            val spans = textViews(compose.activity.window.decorView).flatMap(::formulas)
            spans.size == 10 && spans.all { it.drawable.hasResult() }
        }
        compose.waitForIdle()
        compose.runOnIdle {
            val spans = textViews(compose.activity.window.decorView).flatMap(::formulas)
            assertEquals(10, spans.size)
            spans.forEach { assertTrue(it.drawable.destination, it.drawable.hasResult()) }
            textViews(compose.activity.window.decorView).forEach { view ->
                val text = view.text as? Spanned ?: return@forEach
                if (formulas(view).isNotEmpty()) {
                    assertTrue("The last line must fit after async formulas load",
                        view.layout.height + view.compoundPaddingTop + view.compoundPaddingBottom <= view.height)
                }
                formulas(view).forEach { span ->
                    val start = text.getSpanStart(span)
                    val end = text.getSpanEnd(span)
                    val line = view.layout.getLineForOffset(start)
                    val left = view.layout.getPrimaryHorizontal(start)
                    assertEquals("A formula must stay on one line", line, view.layout.getLineForOffset(end - 1))
                    assertTrue("Formula exceeds paragraph: ${span.drawable.destination}, line=$line left=$left bounds=${span.drawable.bounds}", left + span.drawable.bounds.width() <= view.width - view.compoundPaddingRight - view.compoundPaddingLeft + 1)
                    val punctuation = end + if (end < text.length && text[end] == '\u2060') 1 else 0
                    if (punctuation < text.length && text[punctuation] in "，。；、") {
                        assertEquals("Closing punctuation must not start another line: ${span.drawable.destination}", line, view.layout.getLineForOffset(punctuation))
                    }
                }
            }
        }
        fun screenshotAt(source: String, name: String) {
            compose.runOnIdle {
                val view = textViews(compose.activity.window.decorView).first { it.text.contains(source) }
                val line = view.layout.getLineForOffset(view.text.indexOf(source))
                val position = IntArray(2)
                view.getLocationOnScreen(position)
                val targetY = position[1] + view.totalPaddingTop + view.layout.getLineTop(line)
                scrollTo(scrollPosition() + targetY - compose.activity.resources.displayMetrics.heightPixels / 3)
            }
            compose.waitForIdle()
            instrumentation.waitForIdleSync()
            val screenshot = instrumentation.uiAutomation.takeScreenshot()
            val directory = instrumentation.targetContext.getExternalFilesDir(null)!!
            File(directory, name).outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        screenshotAt("结论", "projection-conclusion-device.png")
        screenshotAt("\\frac{\\vec{A}}{|\\vec{A}|}", "projection-table-device.png")
        screenshotAt("x_1x_2", "projection-coordinate-device.png")
        screenshotAt("易错点", "projection-absolute-device.png")
    }

    private fun formulas(view: TextView): List<JLatexAsyncDrawableSpan> {
        val text = view.text as? Spanned ?: return emptyList()
        return text.getSpans(0, text.length, JLatexAsyncDrawableSpan::class.java).toList()
    }

    private fun textViews(view: View): List<TextView> = buildList {
        if (view is TextView) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(textViews(view.getChildAt(it))) }
    }
}
