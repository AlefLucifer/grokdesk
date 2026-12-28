package ir.morvarid.desk.ai

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API keys never sit in plain text. They are sealed with an AES-GCM key that lives in the
 * Android Keystore (hardware-backed where the phone supports it), so the secret cannot be
 * read out of the app's files even from a backup or a rooted file manager: the key material
 * is not exportable, only the ciphertext is stored.
 */
class SecureKeys(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(KEY_STORE_FILE, Context.MODE_PRIVATE)

    fun save(providerId: String, secret: String) {
        if (secret.isBlank()) {
            prefs.edit().remove(slot(providerId)).apply()
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, aliasKey())
        }
        val iv = cipher.iv
        val body = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        val packed = Base64.encodeToString(iv + body, Base64.NO_WRAP)
        prefs.edit().putString(slot(providerId), packed).apply()
    }

    fun read(providerId: String): String {
        val packed = prefs.getString(slot(providerId), null) ?: return ""
        return try {
            val all = Base64.decode(packed, Base64.NO_WRAP)
            if (all.size <= IV_LENGTH) return ""
            val iv = all.copyOfRange(0, IV_LENGTH)
            val body = all.copyOfRange(IV_LENGTH, all.size)
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, aliasKey(), GCMParameterSpec(128, iv))
            }
            String(cipher.doFinal(body), Charsets.UTF_8)
        } catch (e: Exception) {
            // Corrupt entry or a wiped keystore: drop it so the user can paste the key again.
            prefs.edit().remove(slot(providerId)).apply()
            ""
        }
    }

    fun has(providerId: String): Boolean = prefs.contains(slot(providerId))

    fun erase(providerId: String) {
        prefs.edit().remove(slot(providerId)).apply()
    }

    private fun slot(providerId: String) = "k_$providerId"

    private fun aliasKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val KEY_STORE_FILE = "morvarid_sealed"
        const val ALIAS = "morvarid_ai_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
