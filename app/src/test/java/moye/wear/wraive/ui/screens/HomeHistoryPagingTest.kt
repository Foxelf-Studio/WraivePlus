package moye.wear.wraive.ui.screens

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performRotaryScrollInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.wear.compose.material3.AppScaffold
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w240dp-h240dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeHistoryPagingTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun reachingBottomDoesNotPageAndEachFreshUpwardSwipeRevealsOneBatch() {
        showHome(olderCount = 44)
        compose.onNodeWithText("展开先前的会话").performClick()

        scrollToBottom()
        assertAtBottom(last = 5, remaining = 39)

        // Start ABOVE the edge, then keep dragging well past it without lifting.
        scrollBy(-48f)
        swipeUpWithTwoMoves()
        assertAtBottom(last = 5, remaining = 39)

        // Release before reaching the edge; only the fling covers the rest.
        scrollBy(-175f)
        swipeUpWithTwoMoves(moveMillis = 8, releaseDelayMillis = 0)
        compose.mainClock.advanceTimeBy(1_000)
        assertAtBottom(last = 5, remaining = 39)

        scrollBy(-48f)
        list().performRotaryScrollInput {
            repeat(6) {
                rotateToScrollVertically(48f)
                advanceEventTime(16)
            }
        }
        compose.mainClock.advanceTimeBy(500)
        assertAtBottom(last = 5, remaining = 39)

        // Tapping the footer does not bypass the required upward gesture.
        compose.onNodeWithText(remainingText(39)).performTouchInput {
            down(center)
            up()
        }
        assertAtBottom(last = 5, remaining = 39)

        appendWithoutMovingReadingPosition(last = 5, newLast = 15)
        scrollToBottom()
        assertAtBottom(last = 15, remaining = 29)

        appendWithoutMovingReadingPosition(last = 15, newLast = 30)
        scrollToBottom()
        assertAtBottom(last = 30, remaining = 14)

        // The last page shows only the remaining row; repeated swipes do not
        // create an extra footer or add any rows.
        appendWithoutMovingReadingPosition(last = 30, newLast = 44)
        scrollToBottom()
        compose.onNodeWithText(rowTitle(44)).assertIsDisplayed()
        compose.onNodeWithText(remainingText(14)).assertDoesNotExist()
        swipeUpWithTwoMoves()
        compose.onNodeWithText(rowTitle(44)).assertIsDisplayed()
    }

    @Test
    fun collapseResetsThePageSizeToFiveWhenReopened() {
        showHome(olderCount = 25)
        compose.onNodeWithText("展开先前的会话").performClick()
        scrollToBottom()
        swipeUpWithTwoMoves()
        scrollToBottom()
        assertAtBottom(last = 15, remaining = 10)

        scrollBy(-10_000f)
        compose.onNodeWithText("折叠先前的会话").performClick()
        compose.onNodeWithText(rowTitle(1)).assertDoesNotExist()
        compose.onNodeWithText("展开先前的会话").performClick()
        scrollToBottom()
        assertAtBottom(last = 5, remaining = 20)
        appendWithoutMovingReadingPosition(last = 5, newLast = 15)
        scrollToBottom()
        assertAtBottom(last = 15, remaining = 10)
    }

    @Test
    @Config(qualifiers = "w240dp-h240dp-round-mdpi")
    fun roundScreenKeepsTheOldRowInPlaceAsLargerPagesAreAppended() {
        showHome(olderCount = 46)
        compose.onNodeWithText("展开先前的会话").performClick()
        scrollToBottom()
        assertAtBottom(last = 5, remaining = 41)
        appendWithoutMovingReadingPosition(last = 5, newLast = 15)
        scrollToBottom()
        assertAtBottom(last = 15, remaining = 31)
        appendWithoutMovingReadingPosition(last = 15, newLast = 30)
        scrollToBottom()
        assertAtBottom(last = 30, remaining = 16)
    }

    @Test
    @Config(qualifiers = "w192dp-h192dp-round-mdpi")
    fun smallRoundScreenKeepsTheOldRowWhenTheFooterIsNearTheViewportCenter() {
        showHome(olderCount = 46)
        compose.onNodeWithText("展开先前的会话").performClick()
        scrollToBottom()
        assertAtBottom(last = 5, remaining = 41)
        appendWithoutMovingReadingPosition(last = 5, newLast = 15)
        scrollToBottom()
        assertAtBottom(last = 15, remaining = 31)
    }

    @Test
    @Config(qualifiers = "w240dp-h240dp-round-mdpi")
    fun fastLoadGestureDoesNotFlingThroughTheNewlyAppendedPage() {
        showHome(olderCount = 46)
        compose.onNodeWithText("展开先前的会话").performClick()
        scrollToBottom()
        appendWithoutMovingReadingPosition(last = 5, newLast = 15, fast = true)
        scrollToBottom()
        assertAtBottom(last = 15, remaining = 31)
    }

    private fun showHome(olderCount: Int) {
        val conversations = List(olderCount) { index ->
            Conversation(
                id = "history-$index",
                assistantId = "assistant",
                title = rowTitle(index + 1),
                updatedAt = 1_000_000L - index * 1_000L
            )
        }
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    ConversationsScreen(
                        conversations = conversations,
                        generating = emptySet(),
                        onOpen = {},
                        onActions = {},
                        onDelete = {},
                        onMenu = {},
                        onNewConversation = {}
                    )
                }
            }
        }
    }

    private fun rowTitle(number: Int): String = "历史会话 ${number.toString().padStart(2, '0')}"
    private fun remainingText(count: Int): String = "↑  还剩 $count 条"
    private fun list() = compose.onNode(hasScrollAction())

    private fun assertAtBottom(last: Int, remaining: Int) {
        compose.onNodeWithText(rowTitle(last)).assertIsDisplayed()
        compose.onNodeWithText(remainingText(remaining)).assertIsDisplayed()
        compose.onNodeWithText(rowTitle(last + 1)).assertDoesNotExist()
    }

    private fun scrollToBottom() = scrollBy(10_000f)

    private fun appendWithoutMovingReadingPosition(last: Int, newLast: Int, fast: Boolean = false) {
        val previous = compose.onNodeWithText(rowTitle(last)).fetchSemanticsNode().boundsInRoot
        swipeUpWithTwoMoves(moveMillis = if (fast) 8 else 64, releaseDelayMillis = if (fast) 0 else 250)
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText(rowTitle(last)).assertIsDisplayed()
        val after = compose.onNodeWithText(rowTitle(last)).fetchSemanticsNode().boundsInRoot
        assertEquals("Appending must retain the old row's screen position", previous.top, after.top, 1f)
        compose.onNodeWithText(rowTitle(newLast)).assertDoesNotExist()
    }

    private fun scrollBy(distance: Float) {
        list().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
        compose.waitForIdle()
    }

    private fun swipeUpWithTwoMoves(moveMillis: Long = 64, releaseDelayMillis: Long = 250) {
        list().performTouchInput {
            val start = Offset(center.x, height * 0.78f)
            down(start)
            moveTo(Offset(start.x, height * 0.45f), delayMillis = moveMillis)
            moveTo(Offset(start.x, height * 0.18f), delayMillis = moveMillis)
            if (releaseDelayMillis > 0) advanceEventTime(releaseDelayMillis)
            up()
        }
        compose.waitForIdle()
    }
}
