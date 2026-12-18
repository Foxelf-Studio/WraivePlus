package moye.wear.wraive.ui.navigation

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.network.BalanceState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MenuBalanceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun selectionClearsTheOldAmountAndIgnoresLateRefresh() {
        val first = ProviderConfig(id = "a", name = "A", protocol = ProviderProtocol.OPENAI_CHAT, baseUrl = "")
        val selected = mutableStateOf(first)
        val delayed = CompletableDeferred<BalanceState>()
        val second = CompletableDeferred<BalanceState>()
        var requests = 0
        lateinit var balance: MenuBalance
        compose.setContent {
            balance = rememberMenuBalance(selected.value) { provider ->
                when {
                    provider.id == "b" -> second.await()
                    requests++ == 0 -> BalanceState.Amount("1", "A")
                    else -> withContext(NonCancellable) { delayed.await() }
                }
            }
        }
        compose.runOnIdle {
            assertEquals(BalanceState.Amount("1", "A"), balance.value)
            selected.value = first.copy(id = "b", name = "B")
        }
        compose.runOnIdle {
            assertEquals(BalanceState.Loading, balance.value)
            selected.value = first
        }
        compose.runOnIdle { selected.value = first.copy(id = "b", name = "B") }
        compose.runOnIdle { second.complete(BalanceState.Amount("2", "B")) }
        compose.runOnIdle {
            assertEquals(BalanceState.Amount("2", "B"), balance.value)
            delayed.complete(BalanceState.Amount("3", "A"))
        }
        compose.runOnIdle { assertEquals(BalanceState.Amount("2", "B"), balance.value) }
    }
}
