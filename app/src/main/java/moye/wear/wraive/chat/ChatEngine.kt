package moye.wear.wraive.chat

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combineTransform
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import moye.wear.wraive.data.AppRepository
import moye.wear.wraive.data.PreferencesStore
import moye.wear.wraive.model.AssistantProfile
import moye.wear.wraive.model.Attachment
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.MessageStatus
import moye.wear.wraive.model.MemoryCategory
import moye.wear.wraive.model.MemoryEntry
import moye.wear.wraive.model.ModelCapability
import moye.wear.wraive.model.ModelConfig
import moye.wear.wraive.model.ReasoningEffort
import moye.wear.wraive.model.RequestLog
import moye.wear.wraive.model.RequestStatus
import moye.wear.wraive.model.StreamEvent
import moye.wear.wraive.model.TokenUsage
import moye.wear.wraive.model.ToolCall
import moye.wear.wraive.model.ProviderMessageContent
import moye.wear.wraive.network.AiGateway
import moye.wear.wraive.network.isOfficialDeepSeek
import moye.wear.wraive.network.CompletionRequest
import moye.wear.wraive.network.ImageGenerationRequest
import moye.wear.wraive.service.GenerationService
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import com.google.gson.JsonParser
import android.net.Uri
import android.os.SystemClock
import java.io.File

class ChatEngine(
    private val context: Context,
    private val repository: AppRepository,
    private val preferencesStore: PreferencesStore,
    private val gateway: AiGateway,
    private val toolRuntime: ToolRuntime,
    private val promptComposer: PromptComposer = PromptComposer()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jobs = ConcurrentHashMap<String, Job>()
    private val modeWriteLock = Mutex()
    private val _activeMessages = MutableStateFlow<Map<String, ChatMessage>>(emptyMap())
    private val _temporaryMessages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    private val _generatingConversationIds = MutableStateFlow<Set<String>>(emptySet())
    val generatingConversationIds: StateFlow<Set<String>> = _generatingConversationIds

    fun observeMessages(conversationId: String, limit: Int? = null): Flow<List<ChatMessage>> = combineTransform(
        repository.observeMessagePages(conversationId, limit),
        _temporaryMessages,
        _activeMessages
    ) { (revision, stored), temporary, active ->
        // A write invalidates the database page before the streaming overlay is
        // removed. Never emit the old page alone in that gap: doing so disposes
        // the row the user is reading and loses its LazyColumn anchor.
        if (conversationId !in temporary && !repository.isCurrentMessagePage(revision)) return@combineTransform
        val source = temporary[conversationId] ?: stored
        val base = limit?.let { source.takeLast(it) } ?: source
        val current = active[conversationId]
        val merged = if (current == null) base else base.filterNot { it.id == current.id } + current
        emit(if (limit == null) merged else merged.takeLast(limit))
    }

    fun cachedMessages(conversationId: String, limit: Int): List<ChatMessage>? {
        val source = _temporaryMessages.value[conversationId]
            ?: repository.cachedMessages(conversationId, limit)
            ?: return null
        val base = source.takeLast(limit)
        val current = _activeMessages.value[conversationId] ?: return base
        return (base.filterNot { it.id == current.id } + current).takeLast(limit)
    }

    suspend fun createConversation(
        assistantId: String,
        temporary: Boolean = false,
        quickAsk: Boolean = false
    ): Conversation {
        val conversation = Conversation(
            assistantId = assistantId,
            temporary = temporary,
            quickAsk = quickAsk,
            title = if (quickAsk) "快速问答" else "新对话"
        )
        repository.upsertConversation(conversation)
        if (temporary) _temporaryMessages.value += conversation.id to emptyList()
        return conversation
    }

    /** Persist an in-chat reasoning override without changing legacy quickAsk records. */
    suspend fun setReasoningOverride(conversation: Conversation, enabled: Boolean): Conversation = modeWriteLock.withLock {
        val latest = repository.conversations.value.firstOrNull { it.id == conversation.id } ?: conversation
        val updated = latest.copy(
            quickAsk = false,
            reasoningOverride = enabled
        )
        if (!conversation.temporary) {
            repository.upsertConversation(updated)
        }
        updated
    }

    /** Persist a per-conversation reasoning effort override; null inherits the assistant. */
    suspend fun setReasoningEffortOverride(
        conversation: Conversation,
        effort: ReasoningEffort?
    ): Conversation = modeWriteLock.withLock {
        val latest = repository.conversations.value.firstOrNull { it.id == conversation.id } ?: conversation
        val updated = latest.copy(
            quickAsk = if (effort != null) false else latest.quickAsk,
            reasoningEffortOverride = effort
        )
        if (!conversation.temporary) {
            repository.upsertConversation(updated)
        }
        updated
    }

    fun send(
        conversation: Conversation,
        text: String,
        attachments: List<Attachment>,
        reasoningEnabled: Boolean
    ): Job {
        val snapshot = conversation.copy(quickAsk = false, reasoningOverride = reasoningEnabled)
        return send(snapshot, text, attachments)
    }

    fun send(
        conversation: Conversation,
        text: String,
        attachments: List<Attachment> = emptyList()
    ): Job {
        jobs[conversation.id]?.cancel()
        val job = scope.launch {
            val userMessage = ChatMessage(
                conversationId = conversation.id,
                role = MessageRole.USER,
                content = text.trim(),
                attachments = attachments
            )
            repository.upsertMessage(userMessage, conversation.temporary)
            val history = if (conversation.temporary) {
                (_temporaryMessages.value[conversation.id].orEmpty() + userMessage).also {
                    _temporaryMessages.value += conversation.id to it
                }
            } else {
                repository.messages(conversation.id)
            }
            generate(conversation, history)
        }
        jobs[conversation.id] = job
        return job
    }

    fun regenerate(conversation: Conversation, fromMessage: ChatMessage? = null): Job {
        jobs[conversation.id]?.cancel()
        val job = scope.launch {
            val target = if (conversation.temporary) conversation else {
                repository.conversations.value.firstOrNull { it.id == conversation.id } ?: conversation
            }
            val messages = if (conversation.temporary) {
                _temporaryMessages.value[conversation.id].orEmpty()
            } else {
                repository.messages(conversation.id)
            }
            val retained = if (fromMessage?.role == MessageRole.USER) {
                val kept = messages.filter { it.createdAt <= fromMessage.createdAt }
                if (conversation.temporary) {
                    _temporaryMessages.value += conversation.id to kept
                } else {
                    repository.deleteMessagesFrom(
                        conversation.id,
                        fromMessage.createdAt,
                        inclusive = false
                    )
                }
                kept
            } else {
                val lastAssistant = fromMessage?.takeIf { it.role == MessageRole.ASSISTANT }
                    ?: messages.lastOrNull { it.role == MessageRole.ASSISTANT }
                if (lastAssistant != null) {
                    val kept = messages.filter { it.createdAt < lastAssistant.createdAt }
                    if (conversation.temporary) {
                        _temporaryMessages.value += conversation.id to kept
                    } else {
                        repository.deleteMessagesFrom(
                            conversation.id,
                            lastAssistant.createdAt,
                            inclusive = true
                        )
                    }
                    kept
                } else if (messages.any { it.role == MessageRole.USER }) {
                    messages
                } else {
                    return@launch
                }
            }
            generate(target, retained)
        }
        jobs[conversation.id] = job
        return job
    }

    fun editAndResendUserMessage(
        conversation: Conversation,
        message: ChatMessage,
        content: String
    ): Job {
        require(message.role == MessageRole.USER)
        jobs[conversation.id]?.cancel()
        val job = scope.launch {
            val target = if (conversation.temporary) conversation else {
                repository.conversations.value.firstOrNull { it.id == conversation.id } ?: conversation
            }
            val edited = message.copy(
                content = content.trim(), providerContent = null, updatedAt = System.currentTimeMillis()
            )
            val retained = if (conversation.temporary) {
                _temporaryMessages.value[conversation.id].orEmpty()
                    .filter { it.createdAt <= message.createdAt }
                    .map { if (it.id == message.id) edited else it }
                    .also { _temporaryMessages.value += conversation.id to it }
            } else {
                repository.deleteMessagesFrom(conversation.id, message.createdAt, inclusive = false)
                repository.upsertMessage(edited)
                repository.messages(conversation.id)
            }
            generate(target, retained)
        }
        jobs[conversation.id] = job
        return job
    }

    suspend fun editUserMessage(
        conversation: Conversation,
        message: ChatMessage,
        content: String
    ) {
        require(message.role == MessageRole.USER)
        jobs[conversation.id]?.cancel()
        val edited = message.copy(
            content = content.trim(), providerContent = null, updatedAt = System.currentTimeMillis()
        )
        if (conversation.temporary) {
            val retained = _temporaryMessages.value[conversation.id].orEmpty()
                .filter { it.createdAt <= message.createdAt }
                .map { if (it.id == message.id) edited else it }
            _temporaryMessages.value += conversation.id to retained
        } else {
            repository.deleteMessagesFrom(conversation.id, message.createdAt, inclusive = false)
            repository.upsertMessage(edited)
        }
    }

    suspend fun branchConversation(
        conversation: Conversation,
        throughMessageId: String
    ): Conversation {
        val branched = conversation.copy(
            id = UUID.randomUUID().toString(),
            title = "${conversation.title} · 分支",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis(),
            pinned = false
        )
        repository.upsertConversation(branched)
        val sourceMessages = if (conversation.temporary) {
            _temporaryMessages.value[conversation.id].orEmpty()
        } else {
            repository.messages(conversation.id)
        }
        for (message in sourceMessages) {
            repository.upsertMessage(
                message.copy(
                    id = UUID.randomUUID().toString(),
                    conversationId = branched.id
                )
            )
            if (message.id == throughMessageId) break
        }
        return branched
    }

    fun cancel(conversationId: String) {
        jobs.remove(conversationId)?.cancel()
    }

    fun discardTemporary(conversationId: String) {
        cancel(conversationId)
        val messages = _temporaryMessages.value[conversationId].orEmpty()
        messages.flatMap(ChatMessage::attachments)
            .filter { it.uri.startsWith("file:") }
            .forEach { attachment ->
                Uri.parse(attachment.uri).path?.let(::File)?.let { file ->
                    if (file.parentFile == File(context.cacheDir, "generated_images")) {
                        file.delete()
                    }
                }
            }
        _temporaryMessages.value -= conversationId
        _activeMessages.value -= conversationId
    }

    private suspend fun generate(
        originalConversation: Conversation,
        initialHistory: List<ChatMessage>
    ) {
        _generatingConversationIds.value += originalConversation.id
        var background = false
        var requestLog: RequestLog? = null
        var completedUsage = TokenUsage()
        try {
            val configuredAssistant = repository.assistants.value.firstOrNull {
                it.id == originalConversation.assistantId
            } ?: error("助手不存在")
            val reasoningEnabled = when {
                originalConversation.quickAsk -> false
                originalConversation.reasoningOverride != null -> originalConversation.reasoningOverride
                else -> configuredAssistant.reasoningEnabled
            }
            val reasoningEffort = originalConversation.reasoningEffortOverride ?: configuredAssistant.reasoningEffort
            val assistant = configuredAssistant.copy(
                reasoningEnabled = reasoningEnabled,
                reasoningEffort = reasoningEffort
            )
            val modelRef = assistant.model ?: error("请先为助手选择模型")
            val provider = repository.providers.value.firstOrNull {
                it.id == modelRef.providerId && it.enabled
            } ?: error("模型供应商不可用")
            require(provider.apiKey.isNotBlank()) { "请先填写 ${provider.name} 的 API Key" }
            val model = repository.models.value.firstOrNull {
                it.providerId == modelRef.providerId && it.id == modelRef.modelId
            } ?: ModelConfig(id = modelRef.modelId, providerId = modelRef.providerId)
            background = preferencesStore.preferences.value.backgroundGeneration
            if (background) GenerationService.begin(context, originalConversation.title)
            requestLog = RequestLog(
                conversationId = originalConversation.id,
                providerId = provider.id,
                modelId = model.id
            ).also {
                if (!originalConversation.temporary) repository.upsertRequestLog(it)
            }

            if (ModelCapability.IMAGE_GENERATION in model.capabilities) {
                generateImages(
                    conversation = originalConversation,
                    assistant = assistant,
                    provider = provider,
                    model = model,
                    history = initialHistory
                )
                finishConversation(originalConversation, initialHistory, "图片已生成")
                val completedLog = requireNotNull(requestLog).copy(
                    finishedAt = System.currentTimeMillis(),
                    status = RequestStatus.SUCCEEDED,
                    responsePreview = "图片已生成"
                )
                requestLog = completedLog
                if (!originalConversation.temporary) repository.upsertRequestLog(completedLog)
                return
            }

            val compressed = compressIfNeeded(originalConversation, assistant, model, initialHistory)
            val systemPrompt = promptComposer.systemPrompt(
                assistant = assistant,
                model = model,
                memories = repository.memories.value,
                worldBookEntries = repository.worldBookEntries.value,
                history = compressed.history,
                conversationSummary = compressed.summary
            )
            val history = promptComposer.transformHistory(
                compressed.history,
                repository.promptTransforms.value
            ).toMutableList()
            val tools = toolRuntime.prepare(assistant, provider, model)
            var finalPreview = ""
            var generatedTitle: String? = null
            var requestTitle = provider.isOfficialDeepSeek() && preferencesStore.preferences.value.autoTitle &&
                !originalConversation.temporary && originalConversation.title == "新对话" &&
                initialHistory.count { it.role == MessageRole.USER } == 1
            while (true) {
                currentCoroutineContext().ensureActive()
                val messageId = UUID.randomUUID().toString()
                val createdAt = maxOf(System.currentTimeMillis(), (history.lastOrNull()?.createdAt ?: 0) + 1)
                val content = StreamTextBuffer(80L)
                val reasoning = StreamTextBuffer(150L)
                var reasoningStartedAt = 0L
                var reasoningEndedAt = 0L
                var providerContent: ProviderMessageContent? = null
                var usage = TokenUsage()
                val calls = linkedMapOf<String, ToolCall>()
                fun active(status: MessageStatus = MessageStatus.STREAMING): ChatMessage = ChatMessage(
                    id = messageId,
                    conversationId = originalConversation.id,
                    role = MessageRole.ASSISTANT,
                    content = content.snapshot(),
                    reasoning = reasoning.snapshot(),
                    reasoningMs = when {
                        reasoningStartedAt <= 0L -> 0L
                        reasoningEndedAt > 0L -> (reasoningEndedAt - reasoningStartedAt).coerceAtLeast(1L)
                        else -> (SystemClock.elapsedRealtime() - reasoningStartedAt).coerceAtLeast(1L)
                    },
                    providerContent = providerContent,
                    toolCalls = calls.values.toList(),
                    status = status,
                    providerId = provider.id,
                    modelId = model.id,
                    usage = usage,
                    createdAt = createdAt,
                    updatedAt = System.currentTimeMillis()
                )
                _activeMessages.value += originalConversation.id to active()
                try {
                    gateway.stream(
                        CompletionRequest(
                            provider = provider,
                            model = model,
                            assistant = assistant,
                            systemPrompt = systemPrompt,
                            messages = history,
                            toolDefinitions = tools.definitions,
                            forceDisableReasoning = originalConversation.quickAsk,
                            reasoningOverride = originalConversation.reasoningOverride,
                            generateTitle = requestTitle
                        )
                    ).collect { event ->
                        val now = SystemClock.elapsedRealtime()
                        val publish = when (event) {
                            is StreamEvent.TextDelta -> {
                                if (event.text.isNotEmpty() && reasoningStartedAt > 0L && reasoningEndedAt == 0L) {
                                    reasoningEndedAt = now
                                }
                                content.append(event.text, now)
                            }
                            is StreamEvent.ReasoningDelta -> if (!originalConversation.quickAsk && originalConversation.reasoningOverride != false) {
                                if (event.text.isNotEmpty() && reasoningStartedAt == 0L) {
                                    reasoningStartedAt = now
                                }
                                reasoning.append(event.text, now)
                            } else false
                            is StreamEvent.ToolDelta -> {
                                mergeToolDelta(calls, event.call)
                                true
                            }
                            is StreamEvent.ProviderContent -> {
                                providerContent = event.content
                                false
                            }
                            is StreamEvent.Usage -> {
                                usage = usage.merge(event.usage)
                                false
                            }
                            is StreamEvent.ConversationTitle -> {
                                if (requestTitle) generatedTitle = event.title
                                false
                            }
                            StreamEvent.Completed -> false
                        }
                        if (publish) _activeMessages.value += originalConversation.id to active()
                    }
                } finally {
                    if (reasoningStartedAt > 0L && reasoningEndedAt == 0L) {
                        reasoningEndedAt = SystemClock.elapsedRealtime()
                    }
                    // Preserve the final elapsed time before persistInterrupted copies this
                    // snapshot, including silence after the last reasoning delta.
                    _activeMessages.value += originalConversation.id to active()
                }
                requestTitle = false
                val assistantMessage = active(MessageStatus.COMPLETE)
                repository.upsertMessage(assistantMessage, originalConversation.temporary)
                completedUsage += usage
                history += assistantMessage
                if (originalConversation.temporary) {
                    _temporaryMessages.value += originalConversation.id to history.toList()
                }
                finalPreview = assistantMessage.content.ifBlank { assistantMessage.reasoning }
                // Publish COMPLETE before optional memory extraction. That work can be
                // slow; leaving the active STREAMING snapshot in the overlay would make
                // the finished reply continue to display "回复中" until extraction ends.
                _activeMessages.value -= originalConversation.id
                if (calls.isEmpty()) break

                calls.values.forEach { call ->
                    currentCoroutineContext().ensureActive()
                    val completed = toolRuntime.execute(call, tools)
                    val toolMessage = ChatMessage(
                        conversationId = originalConversation.id,
                        role = MessageRole.TOOL,
                        content = completed.result ?: completed.error.orEmpty(),
                        toolCalls = listOf(completed),
                        status = if (completed.error == null) {
                            MessageStatus.COMPLETE
                        } else {
                            MessageStatus.FAILED
                        },
                        providerId = provider.id,
                        modelId = model.id
                    )
                    repository.upsertMessage(toolMessage, originalConversation.temporary)
                    history += toolMessage
                    if (originalConversation.temporary) {
                        _temporaryMessages.value += originalConversation.id to history.toList()
                    }
                }
                _activeMessages.value -= originalConversation.id
            }
            finishConversation(originalConversation, initialHistory, finalPreview, generatedTitle)
            if (
                !originalConversation.temporary &&
                assistant.memoryEnabled &&
                assistant.autoMemoryExtraction
            ) {
                completedUsage += runCatching {
                    extractMemories(
                        conversation = originalConversation,
                        assistant = assistant,
                        provider = provider,
                        model = model,
                        history = history
                    )
                }.getOrDefault(TokenUsage())
            }
            val completedLog = requireNotNull(requestLog).copy(
                finishedAt = System.currentTimeMillis(),
                status = RequestStatus.SUCCEEDED,
                usage = completedUsage,
                responsePreview = finalPreview.take(160)
            )
            requestLog = completedLog
            if (!originalConversation.temporary) repository.upsertRequestLog(completedLog)
        } catch (cancelled: CancellationException) {
            persistInterrupted(originalConversation, MessageStatus.CANCELLED, "已停止")
            requestLog?.copy(
                finishedAt = System.currentTimeMillis(),
                status = RequestStatus.CANCELLED,
                usage = completedUsage,
                error = "已停止"
            )?.let {
                if (!originalConversation.temporary) repository.upsertRequestLog(it)
            }
            throw cancelled
        } catch (error: Exception) {
            val message = error.message ?: error::class.java.simpleName
            persistInterrupted(
                originalConversation,
                MessageStatus.FAILED,
                message
            )
            requestLog?.copy(
                finishedAt = System.currentTimeMillis(),
                status = RequestStatus.FAILED,
                usage = completedUsage,
                error = message
            )?.let {
                if (!originalConversation.temporary) repository.upsertRequestLog(it)
            }
        } finally {
            _activeMessages.value -= originalConversation.id
            _generatingConversationIds.value -= originalConversation.id
            jobs.remove(originalConversation.id)
            if (background) GenerationService.end(context)
        }
    }

    private suspend fun compressIfNeeded(
        conversation: Conversation,
        assistant: AssistantProfile,
        model: ModelConfig,
        history: List<ChatMessage>
    ): CompressedContext {
        if (!preferencesStore.preferences.value.contextCompressionEnabled) {
            return CompressedContext(history, conversation.summary)
        }
        if (estimateTokens(history) < model.maxContextTokens * 3 / 4 || history.size <= 10) {
            return CompressedContext(history, conversation.summary)
        }
        val keep = history.takeLast(8)
        val older = history.dropLast(8)
        val provider = repository.providers.value.first { it.id == model.providerId }
        val summaryRequest = ChatMessage(
            conversationId = conversation.id,
            role = MessageRole.USER,
            content = buildString {
                append("Summarize the following conversation accurately and compactly. ")
                append("Preserve decisions, facts, user preferences, unresolved tasks, and tool results.\n\n")
                older.forEach { append("${it.role}: ${it.content}\n") }
            }
        )
        var summary = ""
        gateway.stream(
            CompletionRequest(
                provider = provider,
                model = model,
                assistant = assistant.copy(
                    reasoningEnabled = false,
                    webSearchEnabled = false,
                    mcpServerIds = emptySet()
                ),
                systemPrompt = "Write only the compact conversation summary.",
                messages = listOf(summaryRequest)
            )
        ).collect { event ->
            if (event is StreamEvent.TextDelta) summary += event.text
        }
        if (summary.isNotBlank()) {
            repository.upsertConversation(
                (repository.conversations.value.firstOrNull { it.id == conversation.id } ?: conversation)
                    .copy(summary = summary, updatedAt = System.currentTimeMillis())
            )
        }
        return CompressedContext(keep, summary.ifBlank { conversation.summary })
    }

    private suspend fun persistInterrupted(
        conversation: Conversation,
        status: MessageStatus,
        error: String
    ) {
        val interrupted = _activeMessages.value[conversation.id]?.copy(
            status = status,
            error = error,
            updatedAt = System.currentTimeMillis()
        ) ?: ChatMessage(
            conversationId = conversation.id,
            role = MessageRole.ASSISTANT,
            content = "",
            status = status,
            error = error
        )
        repository.upsertMessage(interrupted, conversation.temporary)
        if (conversation.temporary) {
            _temporaryMessages.value += conversation.id to (
                _temporaryMessages.value[conversation.id].orEmpty() +
                    interrupted
                )
        }
    }

    private suspend fun generateImages(
        conversation: Conversation,
        assistant: AssistantProfile,
        provider: moye.wear.wraive.model.ProviderConfig,
        model: ModelConfig,
        history: List<ChatMessage>
    ) {
        val promptMessage = history.lastOrNull { it.role == MessageRole.USER }
            ?: error("请先输入图片描述")
        require(promptMessage.content.isNotBlank()) { "图片生成需要文字描述" }
        val pending = ChatMessage(
            conversationId = conversation.id,
            role = MessageRole.ASSISTANT,
            content = "正在生成图片…",
            status = MessageStatus.STREAMING,
            providerId = provider.id,
            modelId = model.id
        )
        _activeMessages.value += conversation.id to pending
        val images = gateway.generateImages(
            ImageGenerationRequest(
                provider = provider,
                model = model,
                assistant = assistant,
                prompt = promptMessage.content,
                referenceImages = promptMessage.attachments,
                temporary = conversation.temporary
            )
        )
        val completed = pending.copy(
            content = if (images.size == 1) "图片已生成" else "已生成 ${images.size} 张图片",
            attachments = images,
            status = MessageStatus.COMPLETE,
            updatedAt = System.currentTimeMillis()
        )
        repository.upsertMessage(completed, conversation.temporary)
        if (conversation.temporary) {
            _temporaryMessages.value += conversation.id to (
                _temporaryMessages.value[conversation.id].orEmpty() + completed
                )
        }
    }

    private suspend fun finishConversation(
        conversation: Conversation,
        history: List<ChatMessage>,
        preview: String,
        generatedTitle: String? = null
    ) {
        val current = repository.conversations.value.firstOrNull { it.id == conversation.id }
            ?: conversation
        val firstUser = history.firstOrNull { it.role == MessageRole.USER }?.content.orEmpty()
        // Recheck the setting and latest saved name after streaming: the user
        // may have renamed the conversation or disabled titles in the meantime.
        val title = if (preferencesStore.preferences.value.autoTitle && current.title == "新对话") {
            generatedTitle ?: firstUser.trim().lineSequence().first().take(24).ifBlank { current.title }
        } else current.title
        repository.upsertConversation(
            current.copy(
                title = title,
                updatedAt = System.currentTimeMillis(),
                lastMessagePreview = preview.take(80)
            )
        )
    }

    private suspend fun extractMemories(
        conversation: Conversation,
        assistant: AssistantProfile,
        provider: moye.wear.wraive.model.ProviderConfig,
        model: ModelConfig,
        history: List<ChatMessage>
    ): TokenUsage {
        val userMessages = history.filter { it.role == MessageRole.USER }
        if (userMessages.size < 3) return TokenUsage()
        val lastUserTime = userMessages.last().createdAt
        val latestMemoryTime = repository.memories.value
            .filter { it.assistantId == assistant.id }
            .maxOfOrNull(MemoryEntry::updatedAt) ?: 0L
        if (latestMemoryTime >= lastUserTime) return TokenUsage()
        val extractionMessage = ChatMessage(
            conversationId = conversation.id,
            role = MessageRole.USER,
            content = buildString {
                append("Extract only durable user facts, preferences, workflows, voice/style, ")
                append("and standing instructions from this conversation. ")
                append("Return a JSON array of objects with category and content. ")
                append("Allowed categories: IDENTITY, WORKFLOW, VOICE, INSTRUCTION. ")
                append("Return [] when nothing is durable.\n\n")
                history.takeLast(12).forEach { append("${it.role}: ${it.content}\n") }
            }
        )
        var output = ""
        var usage = TokenUsage()
        gateway.stream(
            CompletionRequest(
                provider = provider,
                model = model,
                assistant = assistant.copy(
                    reasoningEnabled = false,
                    webSearchEnabled = false,
                    mcpServerIds = emptySet()
                ),
                systemPrompt = "Return valid JSON only.",
                messages = listOf(extractionMessage)
            )
        ).collect { event ->
            when (event) {
                is StreamEvent.TextDelta -> output += event.text
                is StreamEvent.Usage -> usage = usage.merge(event.usage)
                else -> Unit
            }
        }
        val json = output.substringAfter('[', "").substringBeforeLast(']', "")
        if (json.isBlank()) return usage
        val existing = repository.memories.value.map { it.content.trim().lowercase() }.toSet()
        JsonParser.parseString("[$json]").asJsonArray.take(6).forEach { element ->
            val item = element.asJsonObject
            val content = item.get("content")?.asString?.trim().orEmpty()
            val category = runCatching {
                MemoryCategory.valueOf(item.get("category")?.asString.orEmpty().uppercase())
            }.getOrDefault(MemoryCategory.IDENTITY)
            if (content.isNotBlank() && content.lowercase() !in existing) {
                repository.upsertMemory(
                    MemoryEntry(
                        assistantId = assistant.id,
                        category = category,
                        content = content
                    )
                )
            }
        }
        return usage
    }

    private fun mergeToolDelta(
        calls: MutableMap<String, ToolCall>,
        delta: ToolCall
    ) {
        val previous = calls[delta.id]
        calls[delta.id] = if (previous == null) {
            delta
        } else {
            previous.copy(
                name = previous.name.ifBlank { delta.name },
                arguments = previous.arguments + delta.arguments,
                providerCallId = previous.providerCallId.ifBlank { delta.providerCallId }
            )
        }
    }

    private fun TokenUsage.merge(next: TokenUsage): TokenUsage = TokenUsage(
        inputTokens = next.inputTokens.takeIf { it > 0 } ?: inputTokens,
        outputTokens = next.outputTokens.takeIf { it > 0 } ?: outputTokens,
        cachedTokens = next.cachedTokens.takeIf { it > 0 } ?: cachedTokens
    )

    private operator fun TokenUsage.plus(next: TokenUsage): TokenUsage = TokenUsage(
        inputTokens = inputTokens + next.inputTokens,
        outputTokens = outputTokens + next.outputTokens,
        cachedTokens = cachedTokens + next.cachedTokens
    )

    private fun estimateTokens(messages: List<ChatMessage>): Int = messages.sumOf { message ->
        (message.content.length + message.reasoning.length +
            message.attachments.sumOf { it.extractedText?.length ?: 0 }) / 4 + 16
    }

    private data class CompressedContext(
        val history: List<ChatMessage>,
        val summary: String
    )
}

/** Single collector. Publish the first fragment immediately, batch bursts and always
 * take a final snapshot in finally (including cancellation and transport failures). */
internal class StreamTextBuffer(private val intervalMs: Long) {
    private val text = StringBuilder()
    private var nextPublishMs = 0L
    private var previous = ""

    fun append(delta: String, nowMs: Long): Boolean {
        if (delta.isEmpty()) return false
        text.append(delta)
        if (nowMs < nextPublishMs) return false
        nextPublishMs = nowMs + intervalMs
        return true
    }

    fun snapshot(): String {
        if (previous.length != text.length) previous = text.toString()
        return previous
    }
}
