package moye.wear.wraive.ui.screens

import android.os.Debug
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.wear.compose.material3.AppScaffold
import com.google.gson.Gson
import moye.wear.wraive.data.DraftStore
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.Conversation
import moye.wear.wraive.model.MessageRole
import moye.wear.wraive.model.TranscriptionConfig
import moye.wear.wraive.ui.theme.WraiveTheme
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Offline, repeatable UI-entry measurement; no model requests and no pass/fail speed threshold. */
class ChatEntryPerformanceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun measureLatestPageWithIdenticalMessageCountsAndDifferentBodySizes() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val phase = InstrumentationRegistry.getArguments().getString("perfPhase") ?: "current"
        val materializeAllChunks = InstrumentationRegistry.getArguments().getString("perfMaterializeAllChunks")?.toBoolean() ?: false
        var sample by mutableStateOf<Pair<Int, List<ChatMessage>>?>(null)
        var list: LazyListState? = null
        val conversation = Conversation(id = "offline-perf", assistantId = "fixture", title = "离线性能样本", temporary = true)
        val results = mutableListOf<Map<String, Any>>()
        val frameTimes = mutableListOf<Long>()
        var measuring = false
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (measuring) {
                    frameTimes += frameTimeNanos
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }
        compose.setContent {
            WraiveTheme(dynamicColor = false, localeTag = "zh", themeMode = "dark") {
                AppScaffold {
                    sample?.let { (generation, messages) ->
                        key(generation) {
                            val state = remember { LazyListState() }
                            list = state
                            ChatScreen(conversation, messages, emptyList(), false, false, true,
                                autoFocusInput = false, readAttachment = { emptyList() },
                                transcriptionConfig = TranscriptionConfig(), startRecording = {},
                                stopAndTranscribe = { "" }, cancelRecording = {}, onSend = { _, _ -> },
                                onStop = {}, onMessageActions = {},
                                draftStore = DraftStore(compose.activity, Gson()), listState = state,
                                materializeAllBodyChunks = materializeAllChunks)
                        }
                    }
                }
            }
        }
        val paragraph = "这是固定离线样本，用于测量进入长会话时的正文解析与布局成本。保留段落边界、中文和普通标点。".repeat(6)
        val samples = listOf("short" to 3, "body-30k" to 80, "body-120k" to 320)
        var generation = 0
        try {
            samples.forEach { (name, repeats) ->
                val content = buildString {
                    repeat(repeats) { append("第 $it 段\n\n"); append(paragraph); append("\n\n") }
                    append("ENTRY_PERF_READY")
                }
                val messages = List(14) { index -> ChatMessage(id = "short-$index", conversationId = conversation.id,
                    role = if (index % 2 == 0) MessageRole.USER else MessageRole.ASSISTANT, content = "短消息 $index", createdAt = index.toLong()) } +
                    ChatMessage(id = "latest", conversationId = conversation.id, role = MessageRole.ASSISTANT, content = content, createdAt = 100L)
                repeat(3) { trial ->
                    compose.runOnIdle { sample = null; list = null }
                    compose.waitForIdle()
                    var start = 0L
                    var cpuStart = 0L
                    compose.runOnIdle {
                        frameTimes.clear()
                        measuring = true
                        Choreographer.getInstance().postFrameCallback(callback)
                        cpuStart = Debug.threadCpuTimeNanos()
                        start = SystemClock.elapsedRealtimeNanos()
                        sample = generation++ to messages
                    }
                    compose.waitUntil(60_000) {
                        val state = list
                        state != null && !state.canScrollForward && state.layoutInfo.visibleItemsInfo.any { it.key == "chat-bottom" } &&
                            (materializeAllChunks || state.layoutInfo.visibleItemsInfo.any { it.key == "message-latest" }) &&
                            textViews(compose.activity.window.decorView).any { it.text.contains("ENTRY_PERF_READY") }
                    }
                    var elapsed = 0.0
                    var cpu = 0.0
                    var longest = 0.0
                    compose.runOnIdle {
                        elapsed = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
                        cpu = (Debug.threadCpuTimeNanos() - cpuStart) / 1_000_000.0
                        longest = frameTimes.zipWithNext { a, b -> (b - a) / 1_000_000.0 }.maxOrNull() ?: 0.0
                        measuring = false
                        Choreographer.getInstance().removeFrameCallback(callback)
                    }
                    results += linkedMapOf("sample" to name, "trial" to trial, "chars" to content.length,
                        "messages" to messages.size, "readyMs" to elapsed, "mainCpuMs" to cpu, "maxFrameGapMs" to longest)
                }
            }
        } finally {
            compose.runOnIdle { measuring = false; Choreographer.getInstance().removeFrameCallback(callback) }
            val report = linkedMapOf("phase" to phase, "sdk" to android.os.Build.VERSION.SDK_INT,
                "densityDpi" to compose.activity.resources.displayMetrics.densityDpi, "samples" to results)
            File(instrumentation.targetContext.getExternalFilesDir(null), "chat-entry-perf-$phase.json")
                .writeText(Gson().toJson(report))
        }
    }

    private fun textViews(view: View): List<TextView> = buildList {
        if (view is TextView) add(view)
        if (view is ViewGroup) repeat(view.childCount) { addAll(textViews(view.getChildAt(it))) }
    }
}
