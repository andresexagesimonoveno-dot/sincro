package com.nexo.agent.core

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject

/** Persisted command execution and ACK outbox. A completed side effect is never re-run. */
object CommandLedger {
    private const val DB_NAME = "sincro_command_ledger.db"
    private const val TABLE = "command_ledger"
    @Volatile private var helper: LedgerDb? = null

    data class Record(
        val commandId: String,
        val commandType: String,
        val status: String,
        val ackState: String?,
        val result: JSONObject,
        val ackConfirmed: Boolean,
    )

    @Synchronized
    fun initialize(context: Context) {
        if (helper == null) helper = LedgerDb(context.applicationContext)
    }

    @Synchronized
    fun find(commandId: String): Record? {
        val db = helper?.readableDatabase ?: return null
        db.query(
            TABLE,
            arrayOf("command_type", "status", "ack_state", "result_json", "ack_confirmed"),
            "command_id=?", arrayOf(commandId), null, null, null, "1",
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            return Record(
                commandId = commandId,
                commandType = cursor.getString(0),
                status = cursor.getString(1),
                ackState = cursor.getString(2),
                result = runCatching { JSONObject(cursor.getString(3) ?: "{}") }
                    .getOrDefault(JSONObject()),
                ackConfirmed = cursor.getInt(4) != 0,
            )
        }
    }

    @Synchronized
    fun begin(commandId: String, commandType: String): Boolean {
        val db = helper?.writableDatabase ?: return false
        val values = ContentValues().apply {
            put("command_id", commandId)
            put("command_type", commandType)
            put("status", "running")
            put("ack_state", "")
            put("result_json", "{}")
            put("ack_confirmed", 0)
            put("updated_at_ms", System.currentTimeMillis())
        }
        val inserted = db.insertWithOnConflict(TABLE, null, values, SQLiteDatabase.CONFLICT_IGNORE)
        prune(db)
        return inserted != -1L
    }

    @Synchronized
    fun complete(commandId: String, commandType: String, state: String, result: JSONObject) {
        val db = helper?.writableDatabase ?: return
        val values = ContentValues().apply {
            put("status", "complete")
            put("ack_state", state)
            put("result_json", result.toString())
            put("ack_confirmed", 0)
            put("updated_at_ms", System.currentTimeMillis())
        }
        db.update(TABLE, values, "command_id=? AND command_type=?", arrayOf(commandId, commandType))
        prune(db)
    }

    @Synchronized
    fun pendingAcks(limit: Int = 50): List<Record> {
        val db = helper?.readableDatabase ?: return emptyList()
        val records = ArrayList<Record>()
        db.query(
            TABLE,
            arrayOf("command_id", "command_type", "status", "ack_state", "result_json", "ack_confirmed"),
            "status='complete' AND ack_confirmed=0", null, null, null,
            "updated_at_ms ASC", limit.toString(),
        ).use { cursor ->
            while (cursor.moveToNext()) {
                records += Record(
                    commandId = cursor.getString(0),
                    commandType = cursor.getString(1),
                    status = cursor.getString(2),
                    ackState = cursor.getString(3),
                    result = runCatching { JSONObject(cursor.getString(4) ?: "{}") }
                        .getOrDefault(JSONObject()),
                    ackConfirmed = cursor.getInt(5) != 0,
                )
            }
        }
        return records
    }

    @Synchronized
    fun markAckConfirmed(commandId: String) {
        val db = helper?.writableDatabase ?: return
        val values = ContentValues().apply {
            put("ack_confirmed", 1)
            put("updated_at_ms", System.currentTimeMillis())
        }
        db.update(TABLE, values, "command_id=? AND status='complete'", arrayOf(commandId))
        prune(db)
    }

    private fun prune(db: SQLiteDatabase) {
        val cutoff = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
        db.delete(
            TABLE,
            "updated_at_ms < ? AND status='complete' AND ack_confirmed=1",
            arrayOf(cutoff.toString()),
        )
    }

    private class LedgerDb(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE $TABLE (" +
                    "command_id TEXT PRIMARY KEY NOT NULL," +
                    "command_type TEXT NOT NULL," +
                    "status TEXT NOT NULL," +
                    "ack_state TEXT NOT NULL," +
                    "result_json TEXT NOT NULL," +
                    "ack_confirmed INTEGER NOT NULL DEFAULT 0," +
                    "updated_at_ms INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX idx_command_ledger_updated ON $TABLE(updated_at_ms)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) {
                db.execSQL("ALTER TABLE $TABLE ADD COLUMN ack_confirmed INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
