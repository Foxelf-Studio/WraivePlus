package moye.wear.wraive.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.McpServerConfig
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ModelCapability
import moye.wear.wraive.model.ModelRef
import moye.wear.wraive.model.ProviderConfig
import moye.wear.wraive.model.ReasoningEffort
import moye.wear.wraive.model.SearchProviderConfig
import moye.wear.wraive.model.WorldBookEntry
import moye.wear.wraive.ui.components.ConfirmActionDialog
import moye.wear.wraive.ui.components.WearActionButton
import moye.wear.wraive.ui.components.FullScreenEditor
import moye.wear.wraive.ui.components.WearSelectionField
import moye.wear.wraive.ui.components.WearSelectionButton
import moye.wear.wraive.ui.components.WearCheckboxButton
import moye.wear.wraive.ui.components.WearTextField
import moye.wear.wraive.ui.components.WearListScreen
import moye.wear.wraive.ui.tr
import java.util.UUID

@Composable
fun AssistantsScreen(
    assistants: List<AssistantProfile>,
    providers: List<ProviderConfig>,
    models: List<ModelConfig>,
    searchProviders: List<SearchProviderConfig>,
    mcpServers: List<McpServerConfig>,
    worldBookEntries: List<WorldBookEntry>,
    gson: Gson,
    onSave: (AssistantProfile) -> Unit,
    onDelete: (AssistantProfile) -> Unit,
    onOpenProviders: () -> Unit,
    autoOpenSetup: Boolean,
    onAutoOpenSetupHandled: () -> Unit
) {
    var editorVisible by remember { mutableStateOf(false) }
    var editorOriginal by remember { mutableStateOf<AssistantProfile?>(null) }
    var editorRevision by remember { mutableIntStateOf(0) }
    var afterEditorClose by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun openEditor(assistant: AssistantProfile?) {
        editorOriginal = assistant
        editorRevision++
        editorVisible = true
    }
    LaunchedEffect(autoOpenSetup, assistants, providers, models) {
        if (!autoOpenSetup) return@LaunchedEffect
        val enabledProviderIds = providers
            .filter(ProviderConfig::enabled)
            .mapTo(mutableSetOf(), ProviderConfig::id)
        if (models.none { it.enabled && it.providerId in enabledProviderIds }) {
            return@LaunchedEffect
        }
        openEditor(assistants.firstOrNull { it.model == null })
        onAutoOpenSetupHandled()
    }
    WearListScreen("助手") {
        item {
            WearActionButton(
                "创建助手",
                { openEditor(null) },
                icon = Icons.Default.Add,
                primary = true
            )
        }
        assistants.forEach { assistant ->
            item(key = assistant.id) {
                val model = assistant.model?.let { ref ->
                    models.firstOrNull { it.providerId == ref.providerId && it.id == ref.modelId }
                }
                WearActionButton(
                    label = assistant.name,
                    secondary = model?.displayName ?: "尚未选择模型",
                    icon = Icons.Default.AutoAwesome,
                    marqueeSecondary = model != null,
                    onClick = { openEditor(assistant) }
                )
            }
        }
    }
    AssistantEditorDialog(
        visible = editorVisible,
        original = editorOriginal,
        editorRevision = editorRevision,
        providers = providers,
        models = models,
        searchProviders = searchProviders,
        mcpServers = mcpServers,
        worldBookEntries = worldBookEntries,
        gson = gson,
        onDismiss = { editorVisible = false },
        onSave = { saved ->
            afterEditorClose = { onSave(saved) }
            editorVisible = false
        },
        onClosed = {
            val action = afterEditorClose
            afterEditorClose = null
            action?.invoke()
        },
        onDelete = editorOriginal?.let { assistant ->
            {
                onDelete(assistant)
                editorVisible = false
            }
        },
        onOpenProviders = {
            afterEditorClose = onOpenProviders
            editorVisible = false
        }
    )
}

@Composable
private fun AssistantEditorDialog(
    visible: Boolean,
    original: AssistantProfile?,
    editorRevision: Int,
    providers: List<ProviderConfig>,
    models: List<ModelConfig>,
    searchProviders: List<SearchProviderConfig>,
    mcpServers: List<McpServerConfig>,
    worldBookEntries: List<WorldBookEntry>,
    gson: Gson,
    onDismiss: () -> Unit,
    onSave: (AssistantProfile) -> Unit,
    onDelete: (() -> Unit)?,
    onOpenProviders: () -> Unit,
    onClosed: () -> Unit
) {
    val readyProviders = providers.filter(ProviderConfig::enabled)
    val readyProviderIds = readyProviders.mapTo(mutableSetOf(), ProviderConfig::id)
    val readyModels = models.filter { it.enabled && it.providerId in readyProviderIds }
    val suggestedModel = readyModels.singleOrNull()?.let {
        ModelRef(providerId = it.providerId, modelId = it.id)
    }
    var name by remember(editorRevision) { mutableStateOf(original?.name.orEmpty()) }
    var description by remember(editorRevision) {
        mutableStateOf(original?.description.orEmpty())
    }
    var systemPrompt by remember(editorRevision) {
        mutableStateOf(original?.systemPrompt.orEmpty())
    }
    var model by remember(editorRevision, suggestedModel) {
        mutableStateOf(original?.model ?: suggestedModel)
    }
    var temperature by remember(editorRevision) {
        mutableStateOf((original?.temperature ?: 0.7).toString())
    }
    var reasoning by remember(editorRevision) {
        mutableStateOf(original?.reasoningEnabled ?: false)
    }
    var reasoningEffort by remember(editorRevision) {
        mutableStateOf(original?.reasoningEffort ?: ReasoningEffort.HIGH)
    }
    var webSearch by remember(editorRevision) {
        mutableStateOf(original?.webSearchEnabled ?: false)
    }
    var memory by remember(editorRevision) {
        mutableStateOf(original?.memoryEnabled ?: true)
    }
    var autoMemory by remember(editorRevision) {
        mutableStateOf(original?.autoMemoryExtraction ?: false)
    }
    var searchProviderId by remember(editorRevision) {
        mutableStateOf(original?.searchProviderId)
    }
    var mcpIds by remember(editorRevision) {
        mutableStateOf(original?.mcpServerIds ?: emptySet())
    }
    var bookIds by remember(editorRevision) {
        mutableStateOf(original?.worldBookIds ?: emptySet())
    }
    var imageSize by remember(editorRevision) {
        mutableStateOf(original?.imageSize ?: "1024x1024")
    }
    var imageQuality by remember(editorRevision) {
        mutableStateOf(original?.imageQuality ?: "auto")
    }
    var imageCount by remember(editorRevision) {
        mutableStateOf((original?.imageCount ?: 1).toString())
    }
    var headers by remember(editorRevision) {
        mutableStateOf(gson.toJson(original?.customHeaders ?: emptyMap<String, String>()))
    }
    var customBody by remember(editorRevision) {
        mutableStateOf(gson.toJson(original?.customBody ?: emptyMap<String, Any?>()))
    }
    var showAdvanced by remember(editorRevision) { mutableStateOf(false) }
    var error by remember(editorRevision) { mutableStateOf<String?>(null) }
    var confirmingDelete by remember(editorRevision) { mutableStateOf(false) }
    val selectedModel = model?.let { selected ->
        readyModels.firstOrNull {
            it.providerId == selected.providerId && it.id == selected.modelId
        }
    }
    val modelIsReady = selectedModel != null
    FullScreenEditor(
        visible = visible,
        title = original?.name ?: "创建助手",
        onDismiss = onDismiss,
        onClosed = onClosed,
        saveEnabled = modelIsReady,
        onSave = {
            runCatching {
                val headerType = object : TypeToken<Map<String, String>>() {}.type
                val bodyType = object : TypeToken<Map<String, Any?>>() {}.type
                onSave(AssistantProfile(
                    id = original?.id ?: UUID.randomUUID().toString(),
                    name = name.trim().ifBlank { "新助手" },
                    description = description.trim(),
                    avatarUri = original?.avatarUri,
                    systemPrompt = systemPrompt.trim(),
                    model = model,
                    temperature = temperature.toDoubleOrNull()?.coerceIn(0.0, 2.0)
                        ?: 0.7,
                    topP = original?.topP ?: 1.0,
                    maxOutputTokens = original?.maxOutputTokens,
                    reasoningEnabled = reasoning,
                    reasoningEffort = reasoningEffort,
                    webSearchEnabled = webSearch,
                    searchProviderId = searchProviderId,
                    memoryEnabled = memory,
                    autoMemoryExtraction = autoMemory,
                    worldBookIds = bookIds,
                    mcpServerIds = mcpIds,
                    customHeaders = gson.fromJson(headers, headerType),
                    customBody = gson.fromJson(customBody, bodyType),
                    imageSize = imageSize,
                    imageQuality = imageQuality,
                    imageCount = imageCount.toIntOrNull()?.coerceIn(1, 4) ?: 1,
                    sortOrder = original?.sortOrder ?: 0
                ))
            }.onFailure { error = it.message }
        }
    ) {
        item {
            Text(
                tr("选择模型"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (readyModels.isEmpty()) {
            item {
                Text(
                    tr("还没有可用模型"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                WearActionButton(
                    label = "先添加模型",
                    secondary = "连接供应商后添加或拉取模型",
                    icon = Icons.Default.CloudOff,
                    primary = true,
                    onClick = onOpenProviders
                )
            }
        } else {
            item {
                WearSelectionField(
                    label = "选择模型",
                    value = model,
                    options = readyModels.map { ModelRef(it.providerId, it.id) },
                    onSelect = { model = it },
                    optionLabel = { ref ->
                        val candidate = readyModels.firstOrNull { it.providerId == ref?.providerId && it.id == ref.modelId }
                        val provider = readyProviders.firstOrNull { it.id == ref?.providerId }
                        candidate?.let { "${it.displayName} · ${provider?.name.orEmpty()}" } ?: "尚未选择模型"
                    },
                    marqueeValue = model != null,
                    marqueeOptions = true
                )
            }
            if (!modelIsReady) {
                item {
                    Text(
                        tr("选择一个模型后即可保存"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
        item {
            WearActionButton(
                label = if (showAdvanced) {
                    "收起个性与高级设置"
                } else {
                    "个性与高级设置"
                },
                secondary = "名称、提示词、工具与生成参数",
                icon = Icons.Default.Tune,
                onClick = { showAdvanced = !showAdvanced }
            )
        }
        if (showAdvanced) {
            item { WearTextField(name, { name = it }, "名称") }
            item { WearTextField(description, { description = it }, "描述", 3) }
            item {
                WearTextField(
                    systemPrompt,
                    { systemPrompt = it },
                    "系统提示词",
                    8
                )
            }
            item {
                WearTextField(
                    temperature,
                    { temperature = it },
                    "Temperature"
                )
            }
            if (
                selectedModel?.capabilities
                    ?.contains(ModelCapability.IMAGE_GENERATION) == true
            ) {
                item {
                    Text(
                        tr("图片生成"),
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                item {
                    WearSelectionField("图片尺寸", imageSize,
                        listOf("1024x1024", "1024x1536", "1536x1024", "auto"),
                        onSelect = { imageSize = it })
                }
                item {
                    WearSelectionField("图片质量", imageQuality,
                        listOf("auto", "low", "medium", "high"),
                        onSelect = { imageQuality = it })
                }
                item {
                    WearTextField(imageCount, { imageCount = it }, "图片数量 1–4")
                }
            }
            item {
                WearTextField(headers, { headers = it }, "自定义请求头 JSON", 5)
            }
            item {
                WearTextField(
                    customBody,
                    { customBody = it },
                    "自定义请求体 JSON",
                    6
                )
            }
            error?.let {
                item { Text(tr(it), color = MaterialTheme.colorScheme.error) }
            }
            item {
                SwitchButton(
                    checked = reasoning,
                    onCheckedChange = { reasoning = it },
                    label = { Text(tr("推理 / 思考")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (reasoning) {
                item {
                    WearSelectionField(
                        label = "思考强度",
                        value = reasoningEffort,
                        options = ReasoningEffort.entries.toList(),
                        onSelect = { reasoningEffort = it },
                        optionLabel = ::reasoningEffortLabel
                    )
                }
            }
            if (memory) {
                item {
                    SwitchButton(
                        checked = autoMemory,
                        onCheckedChange = { autoMemory = it },
                        label = { Text(tr("自动提炼记忆")) },
                        secondaryLabel = {
                            Text(tr("从对话中保存稳定偏好与事实"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            item {
                SwitchButton(
                    checked = webSearch,
                    onCheckedChange = { webSearch = it },
                    label = { Text(tr("联网搜索")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (webSearch) {
                searchProviders.filter(SearchProviderConfig::enabled)
                    .forEach { search ->
                        item(key = search.id) {
                            WearSelectionButton(
                                label = search.name,
                                selected = searchProviderId == search.id,
                                onClick = { searchProviderId = search.id }
                            )
                        }
                    }
            }
            item {
                SwitchButton(
                    checked = memory,
                    onCheckedChange = { memory = it },
                    label = { Text(tr("长期记忆")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (mcpServers.isNotEmpty()) {
                item {
                    Text(
                        "MCP",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                mcpServers.forEach { server ->
                    item(key = server.id) {
                        WearCheckboxButton(
                            label = server.name,
                            checked = server.id in mcpIds,
                            onCheckedChange = {
                                mcpIds = if (server.id in mcpIds) {
                                    mcpIds - server.id
                                } else {
                                    mcpIds + server.id
                                }
                            }
                        )
                    }
                }
            }
            val distinctBooks = worldBookEntries.distinctBy(
                WorldBookEntry::bookId
            )
            if (distinctBooks.isNotEmpty()) {
                item {
                    Text(
                        tr("世界书"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                distinctBooks.forEach { entry ->
                    item(key = entry.bookId) {
                        WearCheckboxButton(
                            label = entry.bookId,
                            checked = entry.bookId in bookIds,
                            onCheckedChange = {
                                bookIds = if (entry.bookId in bookIds) {
                                    bookIds - entry.bookId
                                } else {
                                    bookIds + entry.bookId
                                }
                            }
                        )
                    }
                }
            }
            onDelete?.let {
                item {
                    WearActionButton(
                        "删除助手",
                        { if (visible) confirmingDelete = true },
                        icon = Icons.Default.Delete,
                        danger = true,
                        enabled = visible
                    )
                }
            }
        }
    }
    ConfirmActionDialog(
        visible = confirmingDelete,
        title = "删除助手？",
        message = "删除后，这个助手将无法恢复。",
        confirmLabel = "确认删除",
        onDismiss = { confirmingDelete = false },
        onConfirm = {
            confirmingDelete = false
            onDelete?.invoke()
        }
    )
}

internal fun reasoningEffortLabel(effort: ReasoningEffort): String = when (effort) {
    ReasoningEffort.MINIMAL -> "极低 · minimal"
    ReasoningEffort.LOW -> "低 · low"
    ReasoningEffort.MEDIUM -> "中 · medium"
    ReasoningEffort.HIGH -> "高 · high"
    ReasoningEffort.XHIGH -> "超高 · xhigh"
    ReasoningEffort.MAX -> "最高 · max"
}

internal fun reasoningEffortShortLabel(effort: ReasoningEffort): String = when (effort) {
    ReasoningEffort.MINIMAL -> "MIN"
    ReasoningEffort.LOW -> "LOW"
    ReasoningEffort.MEDIUM -> "MED"
    ReasoningEffort.HIGH -> "HIGH"
    ReasoningEffort.XHIGH -> "XH"
    ReasoningEffort.MAX -> "MAX"
}
