package moye.wear.wraive.ui.screens

import moye.wear.wraive.network.BalanceState
import moye.wear.wraive.ui.components.BalanceCard

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.wear.compose.material3.Dialog
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.ui.components.WearActionButton
import moye.wear.wraive.ui.components.WearBackButton
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.components.WearSectionHeader

@Composable
fun MainMenuScreen(
    onNewConversation: (Boolean) -> Unit,
    onQuickAsk: () -> Unit,
    newConversationHint: String?,
    onOpenArchive: () -> Unit,
    onOpenAssistants: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenGlobalSearch: () -> Unit,
    onOpenTranslate: () -> Unit,
    balanceProviderName: String? = null,
    balanceState: BalanceState = BalanceState.Idle,
    onRefreshBalance: (() -> Unit)? = null,
    providers: List<ProviderConfig> = emptyList(),
    selectedBalanceProviderId: String = "",
    onSelectBalanceProvider: (String) -> Unit = {}
) {
    var choosingProvider by remember { mutableStateOf(false) }
    WearListScreen("菜单") {
        if (balanceProviderName != null && onRefreshBalance != null) {
            item(key = "balance") {
                BalanceCard(
                    providerName = balanceProviderName,
                    state = balanceState,
                    onRefresh = onRefreshBalance,
                    onClick = if (providers.isEmpty()) null else ({ choosingProvider = true })
                )
            }
        }
        item(key = "new-conversation") {
            WearActionButton("新对话", { onNewConversation(false) },
                icon = Icons.Default.Add, primary = true,
                secondary = newConversationHint)
        }
        item(key = "temporary-conversation") {
            WearActionButton("临时对话", { onNewConversation(true) },
                icon = Icons.Default.VisibilityOff, secondary = "关闭后不写入历史记录")
        }
        item(key = "quick-ask") {
            WearActionButton(
                "快速问答模式",
                onQuickAsk,
                icon = Icons.Default.Bolt,
                secondary = "新建对话并关闭模型思考"
            )
        }
        item(key = "assistants") {
            WearActionButton("管理助手", onOpenAssistants, icon = Icons.Default.AutoAwesome)
        }
        item(key = "tools-header") { WearSectionHeader("快捷工具") }
        item(key = "global-search") {
            WearActionButton("全局搜索", onOpenGlobalSearch, icon = Icons.Default.Search)
        }
        item(key = "translate") {
            WearActionButton("翻译工作台", onOpenTranslate, icon = Icons.Default.Translate)
        }
        item(key = "manage-header") { WearSectionHeader("管理") }
        item(key = "archive") {
            WearActionButton("归档会话", onOpenArchive, icon = Icons.Default.Archive)
        }
        item(key = "settings") {
            WearActionButton("设置", onOpenSettings, icon = Icons.Default.Settings)
        }
    }
    Dialog(visible = choosingProvider, onDismissRequest = { choosingProvider = false }) {
        WearListScreen(
            "选择供应商",
            edgeButton = { WearBackButton { choosingProvider = false } }
        ) {
            providers.forEach { provider ->
                item(key = provider.id) {
                    WearActionButton(
                        label = provider.name,
                        secondary = if (provider.id == selectedBalanceProviderId) "当前" else null,
                        primary = provider.id == selectedBalanceProviderId,
                        onClick = {
                            onSelectBalanceProvider(provider.id)
                            choosingProvider = false
                        }
                    )
                }
            }
        }
    }
}
