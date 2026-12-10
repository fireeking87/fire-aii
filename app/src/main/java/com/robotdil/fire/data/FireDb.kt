package com.robotdil.fire.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Almacenamiento local SQLite (sin librerías externas). Llamar siempre desde Dispatchers.IO. */
class FireDb(context: Context) : SQLiteOpenHelper(context, "fire.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE messages (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, role TEXT NOT NULL, text TEXT NOT NULL, emotion TEXT)")
        db.execSQL("CREATE TABLE facts (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, text TEXT NOT NULL)")
        db.execSQL("CREATE TABLE knowledge (id INTEGER PRIMARY KEY AUTOINCREMENT, ts INTEGER NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, source TEXT NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Versión 1: nada que migrar todavía.
    }

    // ---- Mensajes ----

    fun insertMessage(role: Role, text: String, emotion: String?): Long {
        val cv = ContentValues().apply {
            put("ts", System.currentTimeMillis())
            put("role", role.name)
            put("text", text)
            put("emotion", emotion)
        }
        return writableDatabase.insert("messages", null, cv)
    }

    /** Últimos [limit] mensajes en orden cronológico. */
    fun messages(limit: Int): List<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, ts, role, text, emotion FROM messages ORDER BY id DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ChatMessage(
                        c.getLong(0), c.getLong(1), Role.valueOf(c.getString(2)),
                        c.getString(3), if (c.isNull(4)) null else c.getString(4)
                    )
                )
            }
        }
        return out.reversed()
    }

    fun clearMessages() {
        writableDatabase.delete("messages", null, null)
    }

    // ---- Memoria (datos autorizados) ----

    fun insertFact(text: String): Long {
        val cv = ContentValues().apply {
            put("ts", System.currentTimeMillis())
            put("text", text)
        }
        return writableDatabase.insert("facts", null, cv)
    }

    fun facts(): List<Fact> {
        val out = mutableListOf<Fact>()
        readableDatabase.rawQuery("SELECT id, ts, text FROM facts ORDER BY id ASC", null).use { c ->
            while (c.moveToNext()) out.add(Fact(c.getLong(0), c.getLong(1), c.getString(2)))
        }
        return out
    }

    fun deleteFact(id: Long) {
        writableDatabase.delete("facts", "id = ?", arrayOf(id.toString()))
    }

    fun clearFacts() {
        writableDatabase.delete("facts", null, null)
    }

    // ---- Biblioteca de conocimientos (entradas del usuario) ----

    fun insertKnowledge(title: String, content: String, source: String): Long {
        val cv = ContentValues().apply {
            put("ts", System.currentTimeMillis())
            put("title", title)
            put("content", content)
            put("source", source)
        }
        return writableDatabase.insert("knowledge", null, cv)
    }

    fun knowledge(): List<KnowledgeEntry> {
        val out = mutableListOf<KnowledgeEntry>()
        readableDatabase.rawQuery("SELECT id, ts, title, content, source FROM knowledge ORDER BY id ASC", null).use { c ->
            while (c.moveToNext()) {
                out.add(KnowledgeEntry(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4)))
            }
        }
        return out
    }

    fun deleteKnowledge(id: Long) {
        writableDatabase.delete("knowledge", "id = ?", arrayOf(id.toString()))
    }
}
