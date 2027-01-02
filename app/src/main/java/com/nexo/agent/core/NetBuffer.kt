package com.nexo.agent.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.util.UUID

/** Persistent telemetry outbox. Events are removed only after the server confirms ingestion. */
object NetBuffer {
    private const val DB_NAME = "sincro_net_outbox.db"
    private const val TABLE = "net_events"
    private const val DEFAULT_MAX = 5_000
    @Volatile private var maxEvents = DEFAULT_MAX
    @Volatile private var helper: NetDb? = null

    @Synchronized
    fun initialize(context: Context) {
        if (helper == null) helper = NetDb(context.applicationContext)
    }

    @Synchronized
    fun configure(max: Int) {
        if (max !in 1..100_000) return
        maxEvents = max
        helper?.writableDatabase?.let(::trim)
    }

    @Synchronized
    fun add(event: JSONObject) {
        val db = helper?.writableDatabase ?: return
        val stable = JSONObject(event.toString())
        if (stable.optString("event_id").isBlank()) {
            stable.put("event_id", UUID.randomUUID().toString())
        }
        val values = ContentValues().apply {
            put("event_id", stable.getString("event_id"))
            put("payload_json", stable.toString())
            put("created_at_ms", System.currentTimeMillis())
        }
        db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE)
        trim(db)
    }

    /** Returns a stable snapshot without deleting it. */
    @Synchronized
    fun peek(limit: Int): List<JSONObject> {
        if (limit <= 0) return emptyList()
        val db = helper?.readableDatabase ?: return emptyList()
        val result = ArrayList<JSONObject>()
        db.query(
            TABLE, arrayOf("payload_json"), null, null, null, null,
            "created_at_ms ASC, rowid ASC", limit.toString(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                runCatching { JSONObject(cursor.getString(0)) }.getOrNull()?.let(result::add)
            }
        }
        return result
    }

    /** Removes only events whose IDs were part of a confirmed 2xx batch. */
    @Synchronized
    fun acknowledge(eventIds: Collection<String>): Int {
        if (eventIds.isEmpty()) return 0
        val db = helper?.writableDatabase ?: return 0
        val placeholders = eventIds.joinToString(",") { "?" }
        return db.delete(TABLE, "event_id IN ($placeholders)", eventIds.toTypedArray())
    }

    val size: Int
        @Synchronized get() = helper?.readableDatabase?.let { db ->
            db.rawQuery("SELECT COUNT(*) FROM $TABLE", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        } ?: 0

    private fun trim(db: SQLiteDatabase) {
        db.execSQL(
            "DELETE FROM $TABLE WHERE event_id NOT IN (" +
                "SELECT event_id FROM $TABLE ORDER BY created_at_ms DESC, rowid DESC LIMIT ?)",
            arrayOf(maxEvents),
        )
    }

    private class NetDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE $TABLE (" +
                    "event_id TEXT PRIMARY KEY NOT NULL," +
                    "payload_json TEXT NOT NULL," +
                    "created_at_ms INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX idx_net_events_created ON $TABLE(created_at_ms)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    }
}
