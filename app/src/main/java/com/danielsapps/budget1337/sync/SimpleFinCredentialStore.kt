package com.danielsapps.budget1337.sync

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class SimpleFinConnectionState(
    val isConnected: Boolean = false,
    val autoSyncDaily: Boolean = false,
    val matchPostedTransactions: Boolean = false,
    val lastSyncEpochMillis: Long? = null
)

/**
 * Stores the SimpleFIN Access URL encrypted at rest using Android Keystore AES-256-GCM
 * in a dedicated SharedPreferences file (`budget1337_simplefin`) excluded from cloud backup
 * and device-to-device transfer.
 */
class SimpleFinCredentialStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isConnected(): Boolean = !prefs.getString(KEY_CIPHERTEXT, null).isNullOrBlank()

    fun isAutoSyncDailyEnabled(): Boolean = prefs.getBoolean(KEY_AUTO_SYNC_DAILY, false)

    fun setAutoSyncDailyEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_AUTO_SYNC_DAILY, enabled) }
    }

    /** Off by default per user preference. */
    fun isMatchPostedTransactionsEnabled(): Boolean = prefs.getBoolean(KEY_MATCH_POSTED_TX, false)

    fun setMatchPostedTransactionsEnabled(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_MATCH_POSTED_TX, enabled) }
    }

    fun getLastSyncEpochMillis(): Long? {
        val value = prefs.getLong(KEY_LAST_SYNC_MS, -1L)
        return value.takeIf { it > 0L }
    }

    fun setLastSyncEpochMillis(epochMillis: Long) {
        prefs.edit { putLong(KEY_LAST_SYNC_MS, epochMillis) }
    }

    fun getState(): SimpleFinConnectionState = SimpleFinConnectionState(
        isConnected = isConnected(),
        autoSyncDaily = isAutoSyncDailyEnabled(),
        matchPostedTransactions = isMatchPostedTransactionsEnabled(),
        lastSyncEpochMillis = getLastSyncEpochMillis()
    )

    fun saveAccessUrl(accessUrl: String) {
        val trimmed = accessUrl.trim()
        require(trimmed.startsWith("https://")) { "SimpleFIN Access URL must use HTTPS" }
        val secretKey = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val encrypted = cipher.doFinal(trimmed.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        prefs.edit {
            putString(KEY_CIPHERTEXT, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            putString(KEY_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
        }
    }

    fun getAccessUrl(): String? {
        val ciphertextB64 = prefs.getString(KEY_CIPHERTEXT, null) ?: return null
        val ivB64 = prefs.getString(KEY_IV, null) ?: return null
        return try {
            val secretKey = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, Base64.decode(ivB64, Base64.NO_WRAP))
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
            val plainBytes = cipher.doFinal(Base64.decode(ciphertextB64, Base64.NO_WRAP))
            String(plainBytes, Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun clearCredentials() {
        prefs.edit {
            remove(KEY_CIPHERTEXT)
            remove(KEY_IV)
            remove(KEY_LAST_SYNC_MS)
            putBoolean(KEY_AUTO_SYNC_DAILY, false)
            putBoolean(KEY_MATCH_POSTED_TX, false)
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        const val PREFS_NAME = "budget1337_simplefin"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "budget1337_simplefin_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_LENGTH_BITS = 128

        private const val KEY_CIPHERTEXT = "access_url_ciphertext"
        private const val KEY_IV = "access_url_iv"
        private const val KEY_AUTO_SYNC_DAILY = "auto_sync_daily"
        private const val KEY_MATCH_POSTED_TX = "match_posted_transactions"
        private const val KEY_LAST_SYNC_MS = "last_sync_epoch_millis"
    }
}
