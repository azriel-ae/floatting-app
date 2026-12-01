package com.example.dualnet.chat

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Local-only account and message persistence. No global account directory is implied. */
class LocalAccountStore(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "dualnet_local_chat.db", null, DATABASE_VERSION) {

    data class StoredMessage(
        val id: String,
        val conversationKey: String,
        val sender: String,
        val body: String,
        val createdAt: Long,
        val state: DeliveryState,
        val retryCount: Int
    )

    data class TrustedPeer(
        val deviceId: String,
        val publicKeyBase64: String,
        val host: String,
        val port: Int,
        val approvedAt: Long
    )

    enum class DeliveryState { PENDING, SENT, DELIVERED, READ, FAILED }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE account (
                id INTEGER PRIMARY KEY CHECK(id = 1),
                username TEXT NOT NULL UNIQUE,
                salt TEXT NOT NULL,
                password_hash TEXT NOT NULL
            )
        """.trimIndent())
        createMessagesTable(db)
        createPeersTable(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE messages ADD COLUMN retry_count INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE messages ADD COLUMN last_attempt_at INTEGER")
        }
        if (oldVersion < 3) db.execSQL("ALTER TABLE messages ADD COLUMN peer_id TEXT")
        if (oldVersion < 4) createPeersTable(db)
    }

    private fun createMessagesTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE messages (
                message_id TEXT PRIMARY KEY,
                conversation_key TEXT NOT NULL,
                sender TEXT NOT NULL,
                body TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                delivery_state TEXT NOT NULL,
                retry_count INTEGER NOT NULL DEFAULT 0,
                last_attempt_at INTEGER,
                peer_id TEXT
            )
        """.trimIndent())
        db.execSQL("CREATE INDEX messages_conversation_idx ON messages(conversation_key, created_at)")
    }

    private fun createPeersTable(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS trusted_peers (
                device_id TEXT PRIMARY KEY,
                public_key TEXT NOT NULL UNIQUE,
                host TEXT NOT NULL,
                port INTEGER NOT NULL,
                approved_at INTEGER NOT NULL
            )
        """.trimIndent())
    }

    fun createLocalAccount(username: String, password: CharArray): Boolean {
        val cleanName = username.trim()
        if (!cleanName.matches(USERNAME_PATTERN) || password.size < MIN_PASSWORD_LENGTH) return false
        val passwordCopy = password.copyOf()
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val hash = derive(passwordCopy, salt)
        passwordCopy.fill('\u0000')
        val values = ContentValues().apply {
            put("id", 1)
            put("username", cleanName)
            put("salt", salt.toHex())
            put("password_hash", hash.toHex())
        }
        return writableDatabase.insertWithOnConflict("account", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun verifyLocalLogin(username: String, password: CharArray): Boolean {
        readableDatabase.rawQuery(
            "SELECT salt, password_hash FROM account WHERE id = 1 AND username = ?",
            arrayOf(username.trim())
        ).use { cursor ->
            if (!cursor.moveToFirst()) return false
            val actual = derive(password.copyOf(), cursor.getString(0).hexToBytes())
            return MessageDigest.isEqual(cursor.getString(1).hexToBytes(), actual)
        }
    }

    fun localUsername(): String? {
        readableDatabase.rawQuery("SELECT username FROM account WHERE id = 1", null).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }

    fun saveMessage(
        messageId: String,
        conversationKey: String,
        sender: String,
        body: String,
        state: DeliveryState = DeliveryState.PENDING,
        peerId: String? = null,
        createdAt: Long = System.currentTimeMillis()
    ): Boolean {
        if (messageId.length !in 8..128 || conversationKey.length !in 1..128 ||
            sender.length !in 1..64 || body.length !in 1..65536) return false
        val values = ContentValues().apply {
            put("message_id", messageId)
            put("conversation_key", conversationKey)
            put("sender", sender)
            put("body", body)
            put("created_at", createdAt)
            put("delivery_state", state.name)
            put("retry_count", 0)
            peerId?.let { put("peer_id", it) }
        }
        return writableDatabase.insertWithOnConflict("messages", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }

    fun listMessages(conversationKey: String, limit: Int = 200): List<StoredMessage> {
        val result = mutableListOf<StoredMessage>()
        readableDatabase.rawQuery(
            "SELECT message_id, conversation_key, sender, body, created_at, delivery_state, retry_count " +
                "FROM messages WHERE conversation_key = ? ORDER BY created_at ASC LIMIT ?",
            arrayOf(conversationKey, limit.coerceIn(1, 1000).toString())
        ).use { cursor ->
            while (cursor.moveToNext()) result += StoredMessage(
                id = cursor.getString(0), conversationKey = cursor.getString(1), sender = cursor.getString(2),
                body = cursor.getString(3), createdAt = cursor.getLong(4),
                state = runCatching { DeliveryState.valueOf(cursor.getString(5)) }.getOrDefault(DeliveryState.FAILED),
                retryCount = cursor.getInt(6)
            )
        }
        return result
    }

    fun updateDeliveryState(messageId: String, state: DeliveryState, incrementRetry: Boolean = false): Boolean {
        if (incrementRetry) {
            writableDatabase.execSQL(
                "UPDATE messages SET delivery_state = ?, retry_count = retry_count + 1, last_attempt_at = ? WHERE message_id = ?",
                arrayOf(state.name, System.currentTimeMillis(), messageId)
            )
            return true
        }
        return writableDatabase.update(
            "messages", ContentValues().apply { put("delivery_state", state.name) },
            "message_id = ?", arrayOf(messageId)
        ) > 0
    }

    fun approvePeer(deviceId: String, publicKeyBase64: String, host: String, port: Int): Boolean {
        if (deviceId.length !in 3..128 || publicKeyBase64.isBlank() || host.length !in 1..255 || port !in 1..65535) return false
        val values = ContentValues().apply {
            put("device_id", deviceId)
            put("public_key", publicKeyBase64)
            put("host", host)
            put("port", port)
            put("approved_at", System.currentTimeMillis())
        }
        return writableDatabase.insertWithOnConflict("trusted_peers", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L
    }

    fun trustedPeers(): List<TrustedPeer> {
        val peers = mutableListOf<TrustedPeer>()
        readableDatabase.rawQuery(
            "SELECT device_id, public_key, host, port, approved_at FROM trusted_peers ORDER BY approved_at DESC", null
        ).use { cursor ->
            while (cursor.moveToNext()) peers += TrustedPeer(
                cursor.getString(0), cursor.getString(1), cursor.getString(2), cursor.getInt(3), cursor.getLong(4)
            )
        }
        return peers
    }

    private fun derive(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            password.fill('\u0000')
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        private const val DATABASE_VERSION = 4
        private const val SALT_BYTES = 16
        private const val PBKDF2_ITERATIONS = 210_000
        private const val MIN_PASSWORD_LENGTH = 8
        private val USERNAME_PATTERN = Regex("[A-Za-z0-9_]{3,24}")
    }
}
