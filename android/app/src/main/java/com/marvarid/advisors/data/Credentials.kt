package com.marvarid.advisors.data

import com.marvarid.advisors.domain.Account
import com.marvarid.advisors.domain.Role
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Password storage: PBKDF2-HMAC-SHA256 with a per-account random salt.
 * Only the salt and derived hash are persisted; plain-text passwords never are.
 */
object Credentials {
    const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    /** Login name of the head administrator (the agency owner). */
    const val ADMIN_USERNAME = "@\$.Pooria2610.\$@"

    /** Pre-computed PBKDF2 material for the administrator password. The password itself is not in the code. */
    const val ADMIN_SALT_HEX = "ad560fffee7022a3d60987954a678654"
    const val ADMIN_HASH_HEX = "57f18c53e664eddc5fdcb502bc5ad8d29328bb6d06f55823a77c09faa2fefb67"

    private val random = SecureRandom()

    fun newSaltHex(): String {
        val salt = ByteArray(16).also(random::nextBytes)
        return salt.toHex()
    }

    fun hashHex(password: String, saltHex: String): String {
        val spec = PBEKeySpec(password.toCharArray(), saltHex.hexToBytes(), ITERATIONS, KEY_BITS)
        try {
            val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec)
            return key.encoded.toHex()
        } finally {
            spec.clearPassword()
        }
    }

    /** Constant-time comparison of the derived hash against the stored one. */
    fun verify(password: String, account: Account): Boolean {
        val candidate = hashHex(password, account.saltHex).toByteArray()
        return MessageDigest.isEqual(candidate, account.passwordHashHex.toByteArray())
    }

    fun adminAccount(now: Long): Account = Account(
        id = "admin-root",
        username = ADMIN_USERNAME,
        passwordHashHex = ADMIN_HASH_HEX,
        saltHex = ADMIN_SALT_HEX,
        fullName = "مدیر کل آژانس",
        tag = "مدیر کل",
        role = Role.ADMIN,
        active = true,
        createdAt = now,
    )

    fun newAccount(
        id: String,
        username: String,
        password: String,
        fullName: String,
        tag: String,
        now: Long,
    ): Account {
        val salt = newSaltHex()
        return Account(
            id = id,
            username = username,
            passwordHashHex = hashHex(password, salt),
            saltHex = salt,
            fullName = fullName,
            tag = tag,
            role = Role.ADVISOR,
            active = true,
            createdAt = now,
        )
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray =
        ByteArray(length / 2) { i -> substring(i * 2, i * 2 + 2).toInt(16).toByte() }
}
