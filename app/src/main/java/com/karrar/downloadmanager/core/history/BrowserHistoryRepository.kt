package com.karrar.downloadmanager.core.history

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
data class BrowserHistoryEntry(
    val url: String,
    val title: String,
    val visitedAt: Long,
)

/**
 * Permanent browser history. Entries are added only when pages finish
 * loading (or a user-submitted link was analyzed); nothing is ever removed
 * automatically. The only clear paths are [remove] (single) and [clear]
 * (called from the one Settings privacy button, which also wipes sessions).
 *
 * DataStore preferences, encrypted. The JSON list inside `history_enc` is
 * AES-256-GCM ciphertext; the key never leaves Android Keystore and a
 * decrypt/decode failure safely reads back an empty list instead of crashing.
 * Nothing in app backup copies it (`allowBackup=false`).
 */
class BrowserHistoryRepository(appContext: Context) {
    private val context = appContext.applicationContext

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Unified private app folder: everything karrar keeps starts here. */
    private val karrarDir: File
        get() = File(context.filesDir, KARRAR_DIR).apply { mkdirs() }

    private val dataStore: DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { File(karrarDir, HISTORY_FILE).apply { parentFile?.mkdirs() } },
    )

    private val entriesKey = stringPreferencesKey("history_enc")
    private val json = Json { ignoreUnknownKeys = true }

    val history: Flow<List<BrowserHistoryEntry>> = dataStore.data.map { prefs ->
        readEntries(prefs[entriesKey])
    }

    suspend fun record(url: String, title: String) {
        val target = normalize(url) ?: return
        val rawTitle = title.trim().take(MAX_TITLE)
        val now = System.currentTimeMillis()
        dataStore.edit { prefs ->
            val current = readEntries(prefs[entriesKey]).toMutableList()
            val existing = current.indexOfFirst { it.url == target }
            val existingTitle = current.getOrNull(existing)?.title.orEmpty()
            val finalTitle = rawTitle.ifBlank { existingTitle.ifBlank { target } }
            if (existing >= 0) current.removeAt(existing)
            current.add(0, BrowserHistoryEntry(url = target, title = finalTitle, visitedAt = now))
            prefs[entriesKey] = encrypt(json.encodeToString(ListSerializer(BrowserHistoryEntry.serializer()), current))
        }
    }

    suspend fun remove(url: String) {
        val target = normalize(url) ?: url.trim()
        dataStore.edit { prefs ->
            val current = readEntries(prefs[entriesKey]).filterNot { it.url == target }
            prefs[entriesKey] = encrypt(json.encodeToString(ListSerializer(BrowserHistoryEntry.serializer()), current))
        }
    }

    /** The one permanent-clear entry point. Removes every recorded URL. */
    suspend fun clear() {
        dataStore.edit { prefs -> prefs.remove(entriesKey) }
    }

    private fun readEntries(raw: String?): List<BrowserHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val plain = decrypt(raw) ?: return emptyList()
            json.decodeFromString(ListSerializer(BrowserHistoryEntry.serializer()), plain)
                .sortedByDescending { it.visitedAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun normalize(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) return null
        return trimmed
    }

    private fun encrypt(plain: String): String = KeystoreCrypto.encrypt(plain)

    private fun decrypt(blob: String): String? = KeystoreCrypto.decrypt(blob)

    private companion object {
        const val KARRAR_DIR = "karrar"
        const val HISTORY_FILE = "history.preferences_pb"
        const val MAX_TITLE = 300
    }
}

/** AES-256-GCM at rest; the 256-bit key is created and held by Android Keystore. */
internal object KeystoreCrypto {
    private const val ALIAS = "karrar_history_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val KEYSTORE = "AndroidKeyStore"

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val body = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val packed = ByteArray(iv.size + body.size)
        System.arraycopy(iv, 0, packed, 0, iv.size)
        System.arraycopy(body, 0, packed, iv.size, body.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    fun decrypt(blob: String): String? = try {
        val packed = Base64.decode(blob, Base64.NO_WRAP)
        if (packed.size < 13) return null
        val iv = packed.copyOfRange(0, 12)
        val body = packed.copyOfRange(12, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
        String(cipher.doFinal(body), Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        val spec = android.security.keystore.KeyGenParameterSpec.Builder(
            ALIAS,
            android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(false)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}
