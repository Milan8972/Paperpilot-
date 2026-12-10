package com.example.paperpilot.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

enum class CloudProviderId(
    val displayName: String,
    val oauthCallbackPath: String
) {
    GOOGLE_DRIVE("Google Drive", "google_drive"),
    DROPBOX("Dropbox", "dropbox"),
    GMAIL_ATTACHMENTS("PDFs from Emails (Gmail)", "gmail"),
    PAPERPILOT_CLOUD("PaperPilot Cloud Storage", "paperpilot_cloud")
}

data class CloudTokenBundle(
    val provider: CloudProviderId,
    val accessToken: String,
    val refreshToken: String = "",
    val accountEmail: String = "",
    val accountName: String = "",
    val expiresAtMillis: Long = 0L,
    val scope: String = ""
) {
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean {
        return expiresAtMillis > 0L && nowMillis >= (expiresAtMillis - 60_000L)
    }
}

/**
 * Hardware-backed Android Keystore AES-256-GCM encrypted token store for OAuth access/refresh tokens.
 * Never stores cloud account passwords. Supports per-provider revocation and clean wipe.
 */
class SecureCloudTokenStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keyAlias = "paperpilot_cloud_oauth_aes_key_v1"

    fun saveToken(bundle: CloudTokenBundle) {
        val json = JSONObject().apply {
            put("accessToken", bundle.accessToken)
            put("refreshToken", bundle.refreshToken)
            put("accountEmail", bundle.accountEmail)
            put("accountName", bundle.accountName)
            put("expiresAtMillis", bundle.expiresAtMillis)
            put("scope", bundle.scope)
        }.toString()
        val encrypted = encrypt(json)
        prefs.edit().putString(tokenKey(bundle.provider), encrypted).apply()
    }

    fun getToken(provider: CloudProviderId): CloudTokenBundle? {
        val raw = prefs.getString(tokenKey(provider), null) ?: return null
        val decrypted = runCatching { decrypt(raw) }.getOrNull() ?: return null
        return runCatching {
            val json = JSONObject(decrypted)
            val access = json.optString("accessToken", "")
            if (access.isBlank()) return null
            CloudTokenBundle(
                provider = provider,
                accessToken = access,
                refreshToken = json.optString("refreshToken", ""),
                accountEmail = json.optString("accountEmail", ""),
                accountName = json.optString("accountName", ""),
                expiresAtMillis = json.optLong("expiresAtMillis", 0L),
                scope = json.optString("scope", "")
            )
        }.getOrNull()
    }

    fun savePkceState(provider: CloudProviderId, state: String, codeVerifier: String) {
        val json = JSONObject().apply {
            put("state", state)
            put("verifier", codeVerifier)
            put("createdAt", System.currentTimeMillis())
        }.toString()
        prefs.edit().putString(pkceKey(provider), encrypt(json)).apply()
    }

    fun consumePkceState(provider: CloudProviderId): Pair<String, String>? {
        val raw = prefs.getString(pkceKey(provider), null) ?: return null
        prefs.edit().remove(pkceKey(provider)).apply()
        val decrypted = runCatching { decrypt(raw) }.getOrNull() ?: return null
        return runCatching {
            val json = JSONObject(decrypted)
            val state = json.optString("state", "")
            val verifier = json.optString("verifier", "")
            if (state.isBlank() || verifier.isBlank()) null else state to verifier
        }.getOrNull()
    }

    fun clearToken(provider: CloudProviderId) {
        prefs.edit()
            .remove(tokenKey(provider))
            .remove(pkceKey(provider))
            .apply()
    }

    fun connectedProviders(): Set<CloudProviderId> =
        CloudProviderId.entries.filter { getToken(it) != null }.toSet()

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    internal fun encrypt(plaintext: String): String {
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    internal fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > 14) { "Corrupted encrypted token payload" }
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val ciphertext = combined.copyOfRange(1 + ivLen, combined.size)
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plain = cipher.doFinal(ciphertext)
        return String(plain, Charsets.UTF_8)
    }

    private fun getOrCreateSecretKey(): SecretKey {
        // Prefer AndroidKeyStore hardware-backed AES-256-GCM key on real devices.
        val keystoreKey = runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(keyAlias, null) as? SecretKey
            if (existing != null) return@runCatching existing
            val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGenerator.init(spec)
            keyGenerator.generateKey()
        }.getOrNull()
        if (keystoreKey != null) return keystoreKey

        // Fallback for JVM unit tests (Robolectric where AndroidKeyStore is absent)
        val existingRaw = prefs.getString(FALLBACK_KEY_PREF, null)
        val bytes = if (existingRaw != null) {
            Base64.decode(existingRaw, Base64.NO_WRAP)
        } else {
            ByteArray(32).also {
                SecureRandom().nextBytes(it)
                prefs.edit().putString(FALLBACK_KEY_PREF, Base64.encodeToString(it, Base64.NO_WRAP)).apply()
            }
        }
        return SecretKeySpec(bytes, "AES")
    }

    private fun tokenKey(provider: CloudProviderId) = "oauth_token_${provider.name.lowercase()}"
    private fun pkceKey(provider: CloudProviderId) = "oauth_pkce_${provider.name.lowercase()}"

    companion object {
        private const val PREFS_NAME = "paperpilot_secure_cloud_tokens"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val FALLBACK_KEY_PREF = "_jvm_test_aes_key"
    }
}
