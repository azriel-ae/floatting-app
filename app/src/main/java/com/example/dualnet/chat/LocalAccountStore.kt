package com.example.dualnet.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Device-local account store. It is not a central account directory:
 * each phone stores its own local login. Passwords are salted and hashed.
 */
class LocalAccountStore(context: Context) :
    SQLiteOpenHelper(context, "dualnet_local_chat.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE account (
                id INTEGER PRIMARY KEY CHECK(id = 1),
                username TEXT NOT NULL UNIQUE,
                salt TEXT NOT NULL,
                password_hash TEXT NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE messages (
                message_id TEXT PRIMARY KEY,
                conversation_key TEXT NOT NULL,
                sender TEXT NOT NULL,
                body TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                delivery_state TEXT NOT NULL
            )
        """.trimIndent())
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Add explicit migrations here when the schema changes.
    }

    fun createLocalAccount(username: String, password: CharArray): Boolean {
        val cleanName = username.trim()
        if (!cleanName.matches(Regex("[A-Za-z0-9_]{3,24}")) || password.size < 8) {
            return false
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(password, salt)
        val values = ContentValues().apply {
            put("id", 1)
            put("username", cleanName)
            put("salt", salt.toHex())
            put("password_hash", hash.toHex())
        }
        return writableDatabase.insertWithOnConflict(
            "account", null, values, SQLiteDatabase.CONFLICT_IGNORE
        ) != -1L
    }

    fun verifyLocalLogin(username: String, password: CharArray): Boolean {
        readableDatabase.rawQuery(
            "SELECT salt, password_hash FROM account WHERE id = 1 AND username = ?",
            arrayOf(username.trim())
        ).use { cursor ->
            if (!cursor.moveToFirst()) return false
            val salt = cursor.getString(0).hexToBytes()
            val expected = cursor.getString(1).hexToBytes()
            val actual = derive(password, salt)
            return MessageDigest.isEqual(expected, actual)
        }
    }

    fun localUsername(): String? {
        readableDatabase.rawQuery(
            "SELECT username FROM account WHERE id = 1", null
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    private fun derive(password: CharArray, salt: ByteArray): ByteArray {
        val spec = javax.crypto.spec.PBEKeySpec(password, salt, 120_000, 256)
        return try {
            javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            password.fill('\u0000')
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray =
        chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
