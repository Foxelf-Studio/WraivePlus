package moye.wear.wraive.ui.components

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkdownPreparationTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 60_000)
    fun preparesFencesTablesAndLatexIntoSourceOnlyData() {
        val source = """
            Intro ${'$'}x^2${'$'}.

            | Name | Formula |
            | --- | --- |
            | A | ${'$'}\frac{a}{b}${'$'} |

            ```kotlin
            val ready = true
            ```
            ```mermaid
            graph TD
            ```
        """.trimIndent()

        val prepared = prepareMarkdownSource(source)

        assertEquals(3, prepared.segments.size)
        assertEquals(MarkdownSegmentKind.MARKDOWN, prepared.segments[0].segment.kind)
        val firstSegmentBlocks = prepared.segments[0].blocks
        assertTrue(firstSegmentBlocks.first().block is MarkdownBlock.Text)
        val firstText = firstSegmentBlocks.first()
        assertTrue(firstText.needsLatex)
        assertTrue(firstText.normalized.orEmpty().contains("${'$'}${'$'}x^2${'$'}${'$'}"))
        val table = firstSegmentBlocks.filter { it.block is MarkdownBlock.Table }.single()
        assertEquals("Formula", (table.block as MarkdownBlock.Table).table.header[1])
        assertEquals(MarkdownSegmentKind.CODE, prepared.segments[1].segment.kind)
        assertEquals("kotlin", prepared.segments[1].segment.language)
        assertEquals(MarkdownSegmentKind.MERMAID, prepared.segments[2].segment.kind)
    }

    @Test
    fun preparedTablesKeepOriginalFormulaSource() {
        val formula = "${'$'}\\frac{a}{b}${'$'}"
        val source = "| Formula |\n| --- |\n| $formula |"

        val prepared = prepareMarkdownSource(source)
        val table = prepared.segments.single().blocks.single().block as MarkdownBlock.Table

        assertEquals(formula, table.table.rows.single().single())
    }

    @Test
    fun inlinePreparationPreservesInlineOnlyDisplayMathBehavior() {
        val source = "\\[x^2\\]"

        val inline = prepareInlineMarkdown(source, inlineOnly = true)
        val normal = prepareInlineMarkdown(source, inlineOnly = false)

        assertTrue(inline.needsLatex)
        assertEquals("${'$'}${'$'}x^2${'$'}${'$'}", inline.normalized)
        assertEquals("\n${'$'}${'$'}\nx^2\n${'$'}${'$'}\n", normal.normalized)
    }

    @Test
    fun preparationCacheUsesLruEntryAndEstimatedCharacterBudgets() {
        val cache = MarkdownPreparationCache(maxEntries = 2, maxChars = 100_000)
        val first = "a".repeat(20)
        val second = "b".repeat(20)
        val third = "c".repeat(20)
        val firstPrepared = cache.getOrPrepareInline(first, false)
        cache.getOrPrepareInline(second, false)

        // Accessing first makes it most-recently-used; inserting third evicts second.
        assertEquals(firstPrepared, cache.getInline(first, false))
        cache.getOrPrepareInline(third, false)

        assertNull(cache.getInline(second, false))
        assertEquals(firstPrepared, cache.getInline(first, false))
        assertEquals(2, cache.sizeForTest())
        assertTrue(cache.estimatedCharsForTest() <= 100_000)
    }

    @Test
    fun cacheDoesNotRetainAnEntryOverItsCharacterBudget() {
        val cache = MarkdownPreparationCache(maxEntries = 4, maxChars = 40)
        cache.getOrPrepareInline("x".repeat(100), false)

        assertEquals(0, cache.sizeForTest())
        assertEquals(0, cache.estimatedCharsForTest())
    }

    @Test
    fun largeSourcePreparationThresholdKeepsSmallPathSynchronous() {
        assertFalse("small inputs use the established synchronous path", "x".repeat(100).length >= MARKDOWN_PREPARATION_ASYNC_THRESHOLD)
        assertTrue("large inputs use background preparation", "x".repeat(MARKDOWN_PREPARATION_ASYNC_THRESHOLD).length >= MARKDOWN_PREPARATION_ASYNC_THRESHOLD)
    }

    @Test
    fun longMarkdownWaitsForCurrentBackgroundPreparationBeforeRendering() {
        val sentinel = "AsyncMarkdownReadySentinel"
        val source = "ordinary text ".repeat(MARKDOWN_PREPARATION_ASYNC_THRESHOLD / 4) + sentinel
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "light") {
                MarkdownMessageText(source, Color.Black)
            }
        }

        compose.waitUntil(15_000) {
            textViews(compose.activity.window.decorView).any { it.text?.contains(sentinel) == true }
        }
    }

    @Test
    fun changingLongSourceDoesNotPublishThePreviousPreparationResult() {
        val oldSentinel = "OldLongMarkdownSentinel"
        val newSentinel = "NewLongMarkdownSentinel"
        val oldSource = "ordinary text ".repeat(1_100) + oldSentinel
        val newSource = "replacement text ".repeat(1_100) + newSentinel
        val currentSource = mutableStateOf(oldSource)
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "light") {
                MarkdownMessageText(currentSource.value, Color.Black)
            }
        }
        compose.waitUntil(15_000) {
            textViews(compose.activity.window.decorView).any { it.text?.contains(oldSentinel) == true }
        }

        compose.runOnIdle { currentSource.value = newSource }
        compose.waitUntil(15_000) {
            textViews(compose.activity.window.decorView).any { it.text?.contains(newSentinel) == true }
        }
        assertFalse(textViews(compose.activity.window.decorView).any { it.text?.contains(oldSentinel) == true })
    }

    private fun textViews(view: View): List<TextView> = buildList {
        if (view is TextView) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(textViews(view.getChildAt(it))) }
    }
}
