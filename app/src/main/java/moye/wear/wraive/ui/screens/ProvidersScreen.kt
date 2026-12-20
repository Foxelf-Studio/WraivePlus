package moye.wear.wraive.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.Dialog
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import moye.wear.wraive.data.ProviderShareCodec
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ModelCapability
import moye.wear.wraive.model.KeyRotationStrategy
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ProviderProtocol
import moye.wear.wraive.model.defaultBaseUrl
import moye.wear.wraive.model.availableApiKeys
import moye.wear.wraive.ui.components.ConfirmActionDialog
import moye.wear.wraive.ui.components.WearActionButton
import moye.wear.wraive.ui.components.FullScreenEditor
import moye.wear.wraive.ui.components.rememberDialogSession
import moye.wear.wraive.ui.components.WearSelectionField
import moye.wear.wraive.ui.components.WearSelectionDialog
import moye.wear.wraive.ui.components.WearCheckboxButton
import moye.wear.wraive.ui.components.WearTextField
import moye.wear.wraive.ui.components.WearInfoCard
import moye.wear.wraive.ui.components.WearSectionHeader
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.tr

@Composable
fun ProvidersScreen(
    providers: List<ProviderConfig>,
    models: List<ModelConfig>,
    gson: Gson,
    shareCodec: ProviderShareCodec,
    onCreate: (ProviderConfig) -> Unit,
    onOpen: (ProviderConfig) -> Unit
) {
    var showNew by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var pendingCreate by remember { mutableStateOf<ProviderConfig?>(null) }
    val createAfterExit: () -> Unit = {
        pendingCreate?.let { created ->
            pendingCreate = null
            onCreate(created)
        }
    }
    WearListScreen("模型供应商") {
        item {
            WearActionButton("添加供应商", { showNew = true },
                icon = Icons.Default.Add, primary = true)
        }
        item {
            WearActionButton("导入分享配置", { showImport = true }, icon = Icons.Default.Download)
        }
        providers.forEach { provider ->
            item(key = provider.id) {
                WearActionButton(
                    label = provider.name,
                    secondary = "${provider.protocol.displayName()} · " +
                        "${models.count { it.providerId == provider.id }} 个模型",
                    icon = Icons.Default.Cloud,
                    onClick = { onOpen(provider) }
                )
            }
        }
    }
    ProviderEditorDialog(
        visible = showNew,
        sourceOriginal = null,
        gson = gson,
        onDismiss = { showNew = false },
        onSave = {
            pendingCreate = it
            showNew = false
        },
        onClosed = createAfterExit
    )
    ImportProviderDialog(
        visible = showImport,
        shareCodec = shareCodec,
        onDismiss = { showImport = false },
        onImport = {
            pendingCreate = it.copy(id = java.util.UUID.randomUUID().toString())
            showImport = false
        },
        onClosed = createAfterExit
    )
}

@Composable
fun ProviderDetailsScreen(
    provider: ProviderConfig,
    models: List<ModelConfig>,
    fetchingModels: Boolean,
    gson: Gson,
    shareCodec: ProviderShareCodec,
    onSave: (ProviderConfig) -> Unit,
    onDelete: () -> Unit,
    onFetchModels: () -> Unit,
    onSaveModel: (ModelConfig) -> Unit,
    onDeleteModel: (ModelConfig) -> Unit
) {
    var editing by remember(provider.id) { mutableStateOf(false) }
    var sharing by remember(provider.id) { mutableStateOf(false) }
    var confirmingDelete by remember(provider.id) { mutableStateOf(false) }
    var addingModel by remember(provider.id) { mutableStateOf(false) }
    var editingModel by remember(provider.id) { mutableStateOf<ModelConfig?>(null) }
    var pendingModelSave by remember(provider.id) { mutableStateOf<ModelConfig?>(null) }
    WearListScreen(provider.name) {
        item(key = "configuration") {
            WearActionButton("供应商配置", { editing = true }, icon = Icons.Default.Tune)
        }
        item(key = "models-title") { WearSectionHeader("模型列表") }
        item(key = "fetch-models") {
            WearActionButton(
                label = if (fetchingModels) "正在获取模型…" else "拉取模型列表",
                onClick = onFetchModels,
                icon = Icons.Default.Download,
                enabled = !fetchingModels
            )
        }
        item(key = "add-model") {
            WearActionButton("添加模型", { addingModel = true }, icon = Icons.Default.Add)
        }
        if (models.isEmpty()) {
            item(key = "empty-models") {
                WearInfoCard("还没有模型", "拉取模型列表或手动添加模型。")
            }
        }
        models.forEach { model ->
            item(key = "model:${model.id}") {
                WearActionButton(
                    model.displayName,
                    { editingModel = model },
                    secondary = model.id,
                    marqueeLabel = true,
                    marqueeSecondary = true
                )
            }
        }
        item(key = "management-title") { WearSectionHeader("管理") }
        item(key = "share") {
            WearActionButton("导出配置文本", { sharing = true }, icon = Icons.Default.Share)
        }
        item(key = "delete") {
            WearActionButton("删除供应商", { confirmingDelete = true },
                icon = Icons.Default.Delete, danger = true)
        }
    }
    ProviderEditorDialog(
        visible = editing,
        sourceOriginal = provider,
        gson = gson,
        onDismiss = { editing = false },
        onSave = {
            onSave(it)
            editing = false
        }
    )
    ProviderShareDialog(sharing, provider, shareCodec) { sharing = false }
    ConfirmActionDialog(
        visible = confirmingDelete,
        title = "删除供应商？",
        message = "删除后，这个供应商将无法恢复。",
        confirmLabel = "确认删除",
        onDismiss = { confirmingDelete = false },
        onConfirm = {
            confirmingDelete = false
            onDelete()
        }
    )
    ModelEditorDialog(
        visible = addingModel || editingModel != null,
        sourceProvider = provider,
        sourceOriginal = editingModel,
        onDismiss = {
            addingModel = false
            editingModel = null
        },
        onSave = {
            pendingModelSave = it
            addingModel = false
            editingModel = null
        },
        onClosed = {
            pendingModelSave?.let { saved ->
                pendingModelSave = null
                onSaveModel(saved)
            }
        },
        onDelete = editingModel?.let { model ->
            {
                onDeleteModel(model)
                editingModel = null
            }
        }
    )
}

@Composable
private fun ProviderEditorDialog(
    visible: Boolean,
    sourceOriginal: ProviderConfig?,
    gson: Gson,
    onDismiss: () -> Unit,
    onSave: (ProviderConfig) -> Unit,
    onClosed: () -> Unit = {}
) {
    val session = rememberDialogSession(visible, sourceOriginal)
    val original = session.value
    var protocol by remember(session.revision) {
        mutableStateOf(original?.protocol ?: ProviderProtocol.OPENAI_CHAT)
    }
    var name by remember(session.revision) { mutableStateOf(original?.name.orEmpty()) }
    var baseUrl by remember(session.revision) {
        mutableStateOf(original?.baseUrl ?: protocol.defaultBaseUrl())
    }
    var apiKeys by remember(session.revision) {
        mutableStateOf(original?.availableApiKeys()?.joinToString("\n").orEmpty())
    }
    var group by remember(session.revision) { mutableStateOf(original?.group.orEmpty()) }
    var keyRotation by remember(session.revision) {
        mutableStateOf(original?.keyRotation ?: KeyRotationStrategy.ROUND_ROBIN)
    }
    var headers by remember(session.revision) {
        mutableStateOf(gson.toJson(original?.customHeaders ?: emptyMap<String, String>()))
    }
    var body by remember(session.revision) {
        mutableStateOf(gson.toJson(original?.customBody ?: emptyMap<String, Any?>()))
    }
    var showAdvanced by remember(session.revision) { mutableStateOf(false) }
    var error by remember(session.revision) { mutableStateOf<String?>(null) }
    FullScreenEditor(
        visible = visible,
        title = original?.name ?: "添加供应商",
        onDismiss = onDismiss,
        saveEnabled = baseUrl.isNotBlank(),
        onClosed = onClosed,
        onSave = {
            runCatching {
                val parsedKeys = apiKeys.lineSequence().map(String::trim)
                    .filter(String::isNotBlank).distinct().toList()
                val headerType = object : TypeToken<Map<String, String>>() {}.type
                val bodyType = object : TypeToken<Map<String, Any?>>() {}.type
                onSave(
                    ProviderConfig(
                        id = original?.id ?: java.util.UUID.randomUUID().toString(),
                        name = name.trim().ifBlank { protocol.displayName() },
                        protocol = protocol,
                        baseUrl = baseUrl.trim().trimEnd('/'),
                        apiKey = parsedKeys.firstOrNull().orEmpty(),
                        apiKeys = parsedKeys.drop(1),
                        keyRotation = keyRotation,
                        group = group.trim(),
                        enabled = original?.enabled ?: true,
                        customHeaders = gson.fromJson(headers, headerType),
                        customBody = gson.fromJson(body, bodyType),
                        usePromptCaching = original?.usePromptCaching ?: false,
                        sortOrder = original?.sortOrder ?: 0
                    )
                )
            }.onFailure { error = it.message }
        }
    ) {
        item {
            Text(
                tr("基础设置"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            WearSelectionField("接口类型", protocol, ProviderProtocol.entries,
                onSelect = { selected ->
                    val oldDefault = protocol.defaultBaseUrl()
                    protocol = selected
                    if (baseUrl == oldDefault) baseUrl = selected.defaultBaseUrl()
                }, optionLabel = { it.displayName() })
        }
        item {
            WearTextField(
                apiKeys,
                { apiKeys = it },
                "API Keys（每行一个）",
                maxLines = 6,
                password = true
            )
        }
        item { WearTextField(baseUrl, { baseUrl = it }, "API Base URL") }
        item {
            WearActionButton(
                label = if (showAdvanced) "收起高级设置" else "高级设置",
                secondary = if (showAdvanced) {
                    "名称、分组、密钥策略与 JSON"
                } else {
                    "名称、分组与自定义参数"
                },
                icon = Icons.Default.Tune,
                onClick = { showAdvanced = !showAdvanced }
            )
        }
        if (showAdvanced) {
            item { WearTextField(name, { name = it }, "名称") }
            item { WearTextField(group, { group = it }, "分组") }
            item {
                WearSelectionField("密钥策略", keyRotation, KeyRotationStrategy.entries,
                    onSelect = { keyRotation = it }, optionLabel = {
                        if (it == KeyRotationStrategy.ROUND_ROBIN) "密钥轮询" else "随机密钥"
                    })
            }
            item {
                WearTextField(headers, { headers = it }, "自定义请求头 JSON", 4)
            }
            item {
                WearTextField(body, { body = it }, "自定义请求体 JSON", 5)
            }
        }
        error?.let { item { Text(tr(it), color = MaterialTheme.colorScheme.error) } }
    }
}


@Composable
private fun ProviderShareDialog(
    visible: Boolean,
    sourceProvider: ProviderConfig,
    codec: ProviderShareCodec,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val session = rememberDialogSession(visible, sourceProvider)
    val provider = session.value
    val shareText = remember(session.revision) { codec.encode(provider) }
    var copied by remember(session.revision) { mutableStateOf(false) }
    Dialog(visible = visible, onDismissRequest = onDismiss) {
        WearListScreen(provider.name, edgeButton = {
            EdgeButton(onClick = onDismiss) { Text(tr("完成")) }
        }) {
            item {
                WearInfoCard("配置分享文本", "内容已加密，复制后发给对方，在导入页粘贴即可。加密可防止 API Key 以明文出现。")
            }
            item {
                Text(
                    text = shareText.take(120) + if (shareText.length > 120) "…" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            item {
                WearActionButton(
                    label = if (copied) "已复制" else "复制文本",
                    secondary = "放入剪贴板",
                    icon = Icons.Default.ContentCopy,
                    primary = true,
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Wraive+ 配置", shareText))
                        copied = true
                    }
                )
            }
            item {
                WearActionButton(
                    label = "系统分享",
                    icon = Icons.Default.Share,
                    onClick = {
                        runCatching {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(
                                Intent.createChooser(send, "分享配置")
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ImportProviderDialog(
    visible: Boolean,
    shareCodec: ProviderShareCodec,
    onDismiss: () -> Unit,
    onImport: (ProviderConfig) -> Unit,
    onClosed: () -> Unit = {}
) {
    val session = rememberDialogSession(visible, Unit)
    val context = LocalContext.current
    var text by remember(session.revision) { mutableStateOf("") }
    var error by remember(session.revision) { mutableStateOf<String?>(null) }
    val afterClose = rememberUpdatedState(onClosed)
    val isVisible = rememberUpdatedState(visible)
    Dialog(visible = visible, onDismissRequest = onDismiss) {
        DisposableEffect(Unit) { onDispose { if (!isVisible.value) afterClose.value() } }
        WearListScreen("导入分享配置", edgeButton = {
            EdgeButton(onClick = {
                if (visible) runCatching { shareCodec.decode(text) }
                    .onSuccess(onImport)
                    .onFailure { error = it.message ?: "导入失败" }
            }, enabled = visible && text.isNotBlank()) { Text(tr("导入")) }
        }) {
            item { WearTextField(text, { text = it }, "粘贴 Wraive+ 分享文本", 6) }
            item {
                WearActionButton(
                    label = "从剪贴板粘贴",
                    secondary = "读取已复制的分享文本",
                    icon = Icons.Default.ContentPaste,
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val clip = clipboard?.primaryClip
                        val pasted = if (clip != null && clip.itemCount > 0) {
                            clip.getItemAt(0)?.coerceToText(context)?.toString()
                        } else {
                            null
                        }
                        if (pasted.isNullOrBlank()) {
                            error = "剪贴板里没有文本"
                        } else {
                            text = pasted.trim()
                            error = null
                        }
                    }
                )
            }
            error?.let { item { Text(tr(it), color = MaterialTheme.colorScheme.error) } }
        }
    }
}

private fun ProviderProtocol.displayName(): String = when (this) {
    ProviderProtocol.OPENAI_CHAT -> "OpenAI Chat Completions"
    ProviderProtocol.OPENAI_RESPONSES -> "OpenAI Responses"
    ProviderProtocol.ANTHROPIC -> "Anthropic Messages"
    ProviderProtocol.GOOGLE -> "Google Gemini"
}

internal val contextLimits = mapOf("128k" to 128_000, "272k" to 272_000, "600k" to 600_000, "1M" to 1_000_000)
internal val outputLimits = mapOf("4k" to 4_096, "8k" to 8_192, "16k" to 16_384, "32k" to 32_768, "64k" to 65_536)

private fun ModelCapability.label() = when (this) {
    ModelCapability.TEXT -> "文本"
    ModelCapability.VISION -> "视觉识别"
    ModelCapability.REASONING -> "推理思考"
    ModelCapability.TOOLS -> "工具调用"
    ModelCapability.WEB_SEARCH -> "联网搜索"
    ModelCapability.IMAGE_GENERATION -> "图片生成"
}

@Composable
internal fun TokenLimitField(
    title: String, value: String, presets: Map<String, Int>, custom: Boolean,
    onSelect: (Int?) -> Unit, onEdit: (String) -> Unit
) {
    var choosing by remember { mutableStateOf(false) }
    val selected = if (custom) null else presets.entries.firstOrNull { it.value == value.toIntOrNull() }?.key
    androidx.compose.foundation.layout.Column {
        WearActionButton(label = title, onClick = { choosing = true },
            secondary = selected?.let { "$it · $value" } ?: "自定义")
        if (custom) {
            WearTextField(value, { raw -> if (raw.all { it in '0'..'9' }) onEdit(raw) },
                "自定义 Token 数", maxLines = 1)
            if ((value.toIntOrNull() ?: 0) <= 0) {
                Text(tr("请输入有效的正整数"), color = MaterialTheme.colorScheme.error)
            }
        }
    }
    WearSelectionDialog(
        visible = choosing, title = title, selected = selected ?: "自定义",
        options = presets.keys.toList() + "自定义", onDismiss = { choosing = false },
        onSelect = { onSelect(presets[it]) }
    )
}

@Composable
private fun ModelEditorDialog(
    visible: Boolean,
    sourceProvider: ProviderConfig,
    sourceOriginal: ModelConfig?,
    onDismiss: () -> Unit,
    onSave: (ModelConfig) -> Unit,
    onDelete: (() -> Unit)?,
    onClosed: () -> Unit
) {
    val session = rememberDialogSession(visible, Triple(sourceProvider, sourceOriginal, onDelete))
    val (provider, original, deleteAction) = session.value
    var id by remember(session.revision) { mutableStateOf(original?.id.orEmpty()) }
    var displayName by remember(session.revision) {
        mutableStateOf(original?.displayName.orEmpty())
    }
    var contextTokens by remember(session.revision) {
        mutableStateOf((original?.maxContextTokens ?: 128_000).toString())
    }
    var outputTokens by remember(session.revision) {
        mutableStateOf((original?.maxOutputTokens ?: 8_192).toString())
    }
    var customContext by remember(session.revision) { mutableStateOf(contextTokens.toInt() !in contextLimits.values) }
    var customOutput by remember(session.revision) { mutableStateOf(outputTokens.toInt() !in outputLimits.values) }
    var capabilities by remember(session.revision) {
        mutableStateOf(original?.capabilities ?: setOf(ModelCapability.TEXT))
    }
    var showAdvanced by remember(session.revision) { mutableStateOf(false) }
    var confirmingDelete by remember(session.revision) { mutableStateOf(false) }
    FullScreenEditor(
        visible = visible,
        title = original?.displayName ?: "添加模型",
        marqueeTitle = original != null,
        onDismiss = onDismiss,
        onClosed = onClosed,
        saveEnabled = id.isNotBlank() && (contextTokens.toIntOrNull() ?: 0) > 0 && (outputTokens.toIntOrNull() ?: 0) > 0,
        onSave = {
            onSave(
                ModelConfig(
                    id = id.trim(),
                    providerId = provider.id,
                    displayName = displayName.trim().ifBlank { id.trim() },
                    capabilities = capabilities + ModelCapability.TEXT,
                    maxContextTokens = contextTokens.toInt(),
                    maxOutputTokens = outputTokens.toInt(),
                    enabled = original?.enabled ?: true,
                    sortOrder = original?.sortOrder ?: 0
                )
            )
        }
    ) {
        item {
            WearTextField(
                id,
                { id = it },
                "模型 ID"
            )
        }
        item {
            WearTextField(
                displayName,
                { displayName = it },
                "显示名称"
            )
        }
        item {
            WearActionButton(
                label = if (showAdvanced) "收起高级设置" else "高级设置",
                secondary = "Token 限制与模型能力",
                icon = Icons.Default.Tune,
                onClick = { showAdvanced = !showAdvanced }
            )
        }
        if (showAdvanced) {
            item(key = "context-limit") {
                TokenLimitField("上下文 Token", contextTokens, contextLimits, customContext,
                    onSelect = { limit ->
                        customContext = limit == null
                        if (limit != null) contextTokens = limit.toString()
                    }, onEdit = { contextTokens = it })
            }
            item(key = "output-limit") {
                TokenLimitField("最大输出 Token", outputTokens, outputLimits, customOutput,
                    onSelect = { limit ->
                        customOutput = limit == null
                        if (limit != null) outputTokens = limit.toString()
                    }, onEdit = { outputTokens = it })
            }
            ModelCapability.entries.filterNot { it == ModelCapability.TEXT }.forEach { capability ->
                item(key = capability.name) {
                    WearCheckboxButton(
                        label = capability.label(),
                        checked = capability in capabilities,
                        onCheckedChange = {
                            capabilities = if (capability in capabilities) {
                                capabilities - capability
                            } else {
                                capabilities + capability
                            }
                        }
                    )
                }
            }
        }
        deleteAction?.let {
            item {
                WearActionButton(
                    "删除模型",
                    { if (visible) confirmingDelete = true },
                    icon = Icons.Default.Delete,
                    danger = true,
                    enabled = visible
                )
            }
        }
    }
    ConfirmActionDialog(
        visible = confirmingDelete,
        title = "删除模型？",
        message = "删除后，这个模型配置将无法恢复。",
        confirmLabel = "确认删除",
        onDismiss = { confirmingDelete = false },
        onConfirm = {
            confirmingDelete = false
            deleteAction?.invoke()
        }
    )
}
