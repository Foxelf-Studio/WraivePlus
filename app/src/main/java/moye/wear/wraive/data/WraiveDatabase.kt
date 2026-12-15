package moye.wear.wraive.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import moye.wear.wraive.BuildConfig

internal data class MessagePageRow(
    val id: String,
    val createdAt: Long,
    val payload: String
)

class WraiveDatabase(context: Context) : SQLiteOpenHelper(
    context,
    "wraive.db",
    null,
    DATABASE_VERSION
) {
    @Volatile
    internal var messagePageRowsReadForTest: Int = 0
        private set

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE entities (
                kind TEXT NOT NULL,
                id TEXT NOT NULL,
                parent_id TEXT,
                sort_order INTEGER NOT NULL DEFAULT 0,
                updated_at INTEGER NOT NULL,
                payload TEXT NOT NULL,
                PRIMARY KEY (kind, id)
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX entities_parent_index ON entities(kind, parent_id, sort_order, updated_at)"
        )
        db.execSQL(
            "CREATE INDEX entities_message_time_index ON entities(kind, parent_id, updated_at, id)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS entities_message_time_index " +
                    "ON entities(kind, parent_id, updated_at, id)"
            )
        }
    }

    fun put(
        kind: String,
        id: String,
        payload: String,
        parentId: String? = null,
        sortOrder: Int = 0,
        updatedAt: Long = System.currentTimeMillis()
    ) {
        val values = ContentValues().apply {
            put("kind", kind)
            put("id", id)
            put("parent_id", parentId)
            put("sort_order", sortOrder)
            put("updated_at", updatedAt)
            put("payload", payload)
        }
        writableDatabase.insertWithOnConflict(
            "entities",
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun query(
        kind: String,
        parentId: String? = null,
        limit: Int? = null,
        newestFirst: Boolean = false
    ): List<String> {
        require(limit == null || limit > 0) { "limit must be positive" }
        val selection = if (parentId == null) "kind = ?" else "kind = ? AND parent_id = ?"
        val order = when {
            newestFirst -> "updated_at DESC, id DESC"
            kind == KIND_MESSAGE -> "updated_at ASC, id ASC"
            else -> "sort_order ASC, updated_at DESC"
        }
        val args = buildList {
            add(kind)
            if (parentId != null) add(parentId)
            if (limit != null) add(limit.toString())
        }.toTypedArray()
        val db = readableDatabase
        val rows = db.query(
            "entities",
            // Keep oversized JSON out of CursorWindow, including rows written by older versions.
            arrayOf("id", "CASE WHEN length(payload) <= $INLINE_PAYLOAD_LIMIT THEN payload END"),
            selection,
            args,
            null,
            null,
            if (limit == null) order else "$order LIMIT ?"
        ).use { cursor ->
            db.compileStatement("SELECT payload FROM entities WHERE kind = ? AND id = ?").use { statement ->
                statement.bindString(1, kind)
                buildList {
                    while (cursor.moveToNext()) {
                        add(if (cursor.isNull(1)) {
                            statement.bindString(2, cursor.getString(0))
                            // A scalar query returns the string directly, without a CursorWindow.
                            statement.simpleQueryForString()
                        } else {
                            cursor.getString(1)
                        })
                    }
                }
            }
        }
        return if (newestFirst) rows.asReversed() else rows
    }

    /** Reads only a newest-first raw page, preserving row coordinates even for invalid JSON. */
    internal fun queryMessagePage(parentId: String, limit: Int): List<MessagePageRow> {
        require(limit > 0)
        return queryMessageRows(
            selection = "kind = ? AND parent_id = ?",
            selectionArgs = arrayOf(KIND_MESSAGE, parentId),
            orderBy = "updated_at DESC, id DESC",
            limit = limit
        )
    }

    /** Reads only rows strictly older than the (createdAt,id) cursor. */
    internal fun queryMessagePageBefore(
        parentId: String,
        createdAt: Long,
        id: String,
        limit: Int
    ): List<MessagePageRow> {
        require(limit > 0)
        return queryMessageRows(
            selection = "kind = ? AND parent_id = ? AND " +
                "(updated_at < ? OR (updated_at = ? AND id < ?))",
            selectionArgs = arrayOf(KIND_MESSAGE, parentId, createdAt.toString(), createdAt.toString(), id),
            orderBy = "updated_at DESC, id DESC",
            limit = limit
        )
    }

    /** Returns the number of rows newer than a target, or null if it is absent in this conversation. */
    internal fun countMessagesNewerThan(parentId: String, messageId: String): Long? {
        val sql = """
            SELECT target.updated_at,
                   (SELECT COUNT(*) FROM entities newer
                    WHERE newer.kind = target.kind
                      AND newer.parent_id = target.parent_id
                      AND (newer.updated_at > target.updated_at
                           OR (newer.updated_at = target.updated_at AND newer.id > target.id)))
            FROM entities target
            WHERE target.kind = ? AND target.parent_id = ? AND target.id = ?
        """.trimIndent()
        return readableDatabase.rawQuery(
            sql,
            arrayOf(KIND_MESSAGE, parentId, messageId)
        ).use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(1) else null
        }
    }

    /** Resolves message ownership without deserializing its payload. */
    internal fun messageParentId(messageId: String): String? =
        readableDatabase.query(
            "entities",
            arrayOf("parent_id"),
            "kind = ? AND id = ?",
            arrayOf(KIND_MESSAGE, messageId),
            null,
            null,
            null
        ).use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    /** Loads one payload using a scalar query so oversized JSON never enters CursorWindow. */
    internal fun messagePayload(messageId: String): String? =
        readableDatabase.compileStatement(
            "SELECT payload FROM entities WHERE kind = ? AND id = ?"
        ).use { statement ->
            statement.bindString(1, KIND_MESSAGE)
            statement.bindString(2, messageId)
            runCatching { statement.simpleQueryForString() }.getOrNull()
        }

    /** Minimal indexed metadata plus one scalar payload at a time; does not use SQLite JSON1. */
    internal fun forEachMessageTimelineRow(
        parentId: String,
        action: (id: String, createdAt: Long, payload: String) -> Unit
    ) {
        val db = readableDatabase
        db.query(
            "entities",
            arrayOf("id", "updated_at"),
            "kind = ? AND parent_id = ?",
            arrayOf(KIND_MESSAGE, parentId),
            null,
            null,
            "updated_at ASC, id ASC"
        ).use { cursor ->
            db.compileStatement("SELECT payload FROM entities WHERE kind = ? AND id = ?").use { statement ->
                statement.bindString(1, KIND_MESSAGE)
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0)
                    statement.bindString(2, id)
                    val payload = runCatching { statement.simpleQueryForString() }.getOrNull() ?: continue
                    action(id, cursor.getLong(1), payload)
                }
            }
        }
    }

    private fun queryMessageRows(
        selection: String,
        selectionArgs: Array<String>,
        orderBy: String,
        limit: Int
    ): List<MessagePageRow> {
        val db = readableDatabase
        val rowsNewestFirst = db.query(
            "entities",
            // Never project message JSON into CursorWindow; even many moderately large rows can
            // exhaust its shared window. Scalar reads preserve the existing oversized-row fix.
            arrayOf("id", "updated_at"),
            selection,
            selectionArgs,
            null,
            null,
            orderBy,
            limit.toString()
        ).use { cursor ->
            db.compileStatement("SELECT payload FROM entities WHERE kind = ? AND id = ?").use { statement ->
                statement.bindString(1, KIND_MESSAGE)
                buildList {
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0)
                        statement.bindString(2, id)
                        val payload = statement.simpleQueryForString()
                        add(MessagePageRow(id, cursor.getLong(1), payload))
                    }
                }
            }
        }
        if (BuildConfig.DEBUG) messagePageRowsReadForTest += rowsNewestFirst.size
        return rowsNewestFirst.asReversed()
    }

    internal fun resetMessagePageRowsReadForTest() {
        messagePageRowsReadForTest = 0
    }

    fun delete(kind: String, id: String) {
        writableDatabase.delete("entities", "kind = ? AND id = ?", arrayOf(kind, id))
    }

    fun deleteKind(kind: String) {
        writableDatabase.delete("entities", "kind = ?", arrayOf(kind))
    }

    fun deleteChildren(kind: String, parentId: String) {
        writableDatabase.delete(
            "entities",
            "kind = ? AND parent_id = ?",
            arrayOf(kind, parentId)
        )
    }

    fun deleteChildrenFrom(kind: String, parentId: String, timestamp: Long, inclusive: Boolean) {
        val operator = if (inclusive) ">=" else ">"
        writableDatabase.delete(
            "entities",
            "kind = ? AND parent_id = ? AND updated_at $operator ?",
            arrayOf(kind, parentId, timestamp.toString())
        )
    }

    fun clearAll() {
        writableDatabase.delete("entities", null, null)
    }

    companion object {
        const val KIND_PROVIDER = "provider"
        const val KIND_MODEL = "model"
        const val KIND_ASSISTANT = "assistant"
        const val KIND_CONVERSATION = "conversation"
        const val KIND_MESSAGE = "message"
        const val KIND_MEMORY = "memory"
        const val KIND_WORLD_BOOK = "world_book"
        const val KIND_QUICK_PHRASE = "quick_phrase"
        const val KIND_SEARCH_PROVIDER = "search_provider"
        const val KIND_MCP_SERVER = "mcp_server"
        const val KIND_PROMPT_TRANSFORM = "prompt_transform"
        const val KIND_SPEECH_CONFIG = "speech_config"
        const val KIND_REQUEST_LOG = "request_log"
        const val KIND_CLOUD_BACKUP = "cloud_backup"
        const val KIND_NETWORK_PROXY = "network_proxy"
        const val KIND_TRANSCRIPTION_CONFIG = "transcription_config"
        private const val DATABASE_VERSION = 2
        private const val INLINE_PAYLOAD_LIMIT = 64 * 1024
    }
}
