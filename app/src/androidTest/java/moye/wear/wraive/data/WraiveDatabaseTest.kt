package moye.wear.wraive.data

import android.content.ContextWrapper
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import moye.wear.wraive.model.Attachment
import moye.wear.wraive.model.AttachmentKind
import moye.wear.wraive.model.ChatMessage
import moye.wear.wraive.model.MessageRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

class WraiveDatabaseTest {
    @Test
    fun largeMessagesAndAttachmentsSurviveReopening() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(base.cacheDir, "database-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getDatabasePath(name: String) = File(directory, name)
            override fun openOrCreateDatabase(
                name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?
            ) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
            override fun openOrCreateDatabase(
                name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?,
                errorHandler: DatabaseErrorHandler?
            ) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, errorHandler)
        }
        val gson = Gson()
        val message = ChatMessage(
            conversationId = "conversation", role = MessageRole.USER, content = "图片附件",
            attachments = listOf(Attachment(
                kind = AttachmentKind.IMAGE, name = "photo.jpg", mimeType = "image/jpeg",
                uri = "data:image/jpeg;base64," + "a".repeat(3 * 1024 * 1024)
            )), createdAt = 2L
        )
        val before = message.copy(id = "before", content = "之前", attachments = emptyList(), createdAt = 1L)
        val after = message.copy(
            id = "after", role = MessageRole.ASSISTANT, content = "长回复喵🐈".repeat(300_000),
            attachments = emptyList(), createdAt = 3L
        )
        val expected = listOf(before, message, after)
        try {
            WraiveDatabase(context).use { database ->
                expected.forEach {
                    database.put(WraiveDatabase.KIND_MESSAGE, it.id, gson.toJson(it), it.conversationId, updatedAt = it.createdAt)
                }
            }
            WraiveDatabase(context).use { database ->
                val restored = database.query(WraiveDatabase.KIND_MESSAGE, message.conversationId)
                    .map { gson.fromJson(it, ChatMessage::class.java) }
                assertEquals(expected, restored)
                val latest = database.query(
                    WraiveDatabase.KIND_MESSAGE,
                    message.conversationId,
                    limit = 2,
                    newestFirst = true
                ).map { gson.fromJson(it, ChatMessage::class.java) }
                assertEquals(listOf(message, after), latest)
                database.deleteChildren(WraiveDatabase.KIND_MESSAGE, message.conversationId)
                assertEquals(emptyList<String>(), database.query(WraiveDatabase.KIND_MESSAGE))
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun incrementalPagesUseStableTimestampAndIdCursorAndSqlRank() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(base.cacheDir, "database-page-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getDatabasePath(name: String) = File(directory, name)
            override fun openOrCreateDatabase(
                name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?
            ) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
            override fun openOrCreateDatabase(
                name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?,
                errorHandler: DatabaseErrorHandler?
            ) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, errorHandler)
        }
        try {
            WraiveDatabase(context).use { database ->
                listOf("a", "b", "c", "d", "e").forEachIndexed { index, id ->
                    val createdAt = if (index < 3) 100L else index.toLong()
                    val message = ChatMessage(
                        id = id,
                        conversationId = "conversation",
                        role = MessageRole.USER,
                        content = "message $id",
                        createdAt = createdAt
                    )
                    database.put(
                        WraiveDatabase.KIND_MESSAGE,
                        id,
                        Gson().toJson(message),
                        "conversation",
                        updatedAt = message.createdAt
                    )
                }
                database.put(WraiveDatabase.KIND_MESSAGE, "other", "{broken", "other-conversation", updatedAt = 1000)

                val newest = database.queryMessagePage("conversation", 2)
                assertEquals(listOf("b", "c"), newest.map { it.id })
                assertEquals(listOf("e", "a"), database.queryMessagePageBefore("conversation", 100L, "b", 2).map { it.id })
                assertEquals(1L, database.countMessagesNewerThan("conversation", "b"))
                assertEquals(0L, database.countMessagesNewerThan("conversation", "c"))
                assertEquals(null, database.countMessagesNewerThan("conversation", "other"))
                assertEquals(0L, database.countMessagesNewerThan("other-conversation", "other"))
                assertEquals(4, database.messagePageRowsReadForTest)
            }
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun repositoryExpandsCachedHistoryOnlyByOlderDeltaAndInvalidatesMutations() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(base.cacheDir, "repository-page-test-${UUID.randomUUID()}").apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getDatabasePath(name: String) = File(directory, name)
            override fun openOrCreateDatabase(
                name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?
            ) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name), factory)
            override fun openOrCreateDatabase(
                name: String, mode: Int, factory: SQLiteDatabase.CursorFactory?,
                errorHandler: DatabaseErrorHandler?
            ) = SQLiteDatabase.openOrCreateDatabase(getDatabasePath(name).path, factory, errorHandler)
        }
        val gson = Gson()
        val database = WraiveDatabase(context)
        try {
            val repository = AppRepository(context, gson, database, SecretStore(context))
            repository.loaded.first { it }
            repeat(120) { index ->
                repository.upsertMessage(
                    ChatMessage(
                        id = "m${index.toString().padStart(3, '0')}",
                        conversationId = "conversation",
                        role = MessageRole.USER,
                        content = "message $index",
                        createdAt = 1L // Exercise ID ordering when timestamps collide.
                    )
                )
            }
            // Invalid legacy JSON must not shift valid page rank or crash the timeline scan.
            database.put(
                WraiveDatabase.KIND_MESSAGE,
                "000broken",
                "{broken",
                "conversation",
                updatedAt = 0L
            )
            val timeline = repository.timelineMessages("conversation")
            assertEquals(120, timeline.size)
            assertEquals("m000", timeline.first().id)
            assert(timeline.all { it.snippet.length <= 160 })

            assertEquals(80, repository.messagePageLimitFor("conversation", "m065", 40))
            assertEquals(120, repository.messagePageLimitFor("conversation", "m025", 40))
            assertNull(repository.messagePageLimitFor("conversation", "missing", 40))
            assertNull(repository.messagePageLimitFor("other-conversation", "m025", 40))

            database.resetMessagePageRowsReadForTest()
            repository.resetMessagePageDeserializationsForTest()
            val first = repository.observeMessages("conversation", 55).first()
            assertEquals(55, first.size)
            assertEquals("m065", first.first().id)
            assertEquals("m119", first.last().id)
            assertEquals(55, database.messagePageRowsReadForTest)
            assertEquals(55, repository.messagePageDeserializationsForTest)

            database.resetMessagePageRowsReadForTest()
            repository.resetMessagePageDeserializationsForTest()
            val expanded = repository.observeMessages("conversation", 95).first()
            assertEquals(95, expanded.size)
            assertEquals("m025", expanded.first().id)
            assertEquals("m119", expanded.last().id)
            assertEquals(40, database.messagePageRowsReadForTest)
            assertEquals(40, repository.messagePageDeserializationsForTest)

            val edited = expanded.last().copy(content = "edited")
            repository.upsertMessage(edited)
            assertEquals("edited", repository.cachedMessages("conversation", 95)?.last()?.content)

            repository.deleteMessage("m119")
            assertNull(repository.cachedMessages("conversation", 95))
            val refreshed = repository.observeMessages("conversation", 95).first()
            assertEquals(95, refreshed.size)
            assertEquals("m118", refreshed.last().id)

            repository.deleteMessagesFrom("conversation", timestamp = 1, inclusive = true)
            assertNull(repository.cachedMessages("conversation", 1))
            repository.upsertMessage(
                ChatMessage(
                    id = "regenerated",
                    conversationId = "conversation",
                    role = MessageRole.ASSISTANT,
                    content = "regenerated",
                    createdAt = 2L
                )
            )
            assertEquals(
                listOf("regenerated"),
                repository.observeMessages("conversation", 15).first().map { it.id }
            )

            database.close()
            val reopened = AppRepository(context, gson, WraiveDatabase(context), SecretStore(context))
            assertEquals(
                listOf("regenerated"),
                reopened.observeMessages("conversation", 15).first().map { it.id }
            )
        } finally {
            database.close()
            directory.deleteRecursively()
        }
    }
}
