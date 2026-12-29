package com.example.core.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.core.common.Formatters
import com.example.core.common.VaultEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Android Keystore backed AES-256-GCM authenticated encryption vault
 * with PBKDF2-HMAC-SHA256 salted PIN verification.
 * Plaintext PINs and vault file names/contents are never logged or stored unencrypted.
 */
class VaultCrypto(private val context: Context) {

    private val vaultDir: File
        get() = File(context.filesDir, "UniFilesVault").apply { mkdirs() }

    private val indexFile: File
        get() = File(vaultDir, "vault_index.enc")

    private val prefs by lazy {
        context.getSharedPreferences("unifiles_vault_auth", Context.MODE_PRIVATE)
    }

    fun isPinConfigured(): Boolean = prefs.contains(KEY_PIN_HASH) && prefs.contains(KEY_PIN_SALT)

    fun setPin(pin: String): Result<Unit> = runCatching {
        require(pin.length in 4..8 && pin.all { it.isDigit() }) { "PIN must be 4 to 8 digits." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .apply()
    }

    fun verifyPin(pin: String): Boolean {
        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return false
        val hashB64 = prefs.getString(KEY_PIN_HASH, null) ?: return false
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expected = Base64.decode(hashB64, Base64.NO_WRAP)
        val actual = hashPin(pin, salt)
        return MessageDigest.isEqual(expected, actual)
    }

    fun changePin(currentPin: String, newPin: String): Result<Unit> {
        if (!verifyPin(currentPin)) return Result.failure(IllegalArgumentException("Current PIN is incorrect."))
        return setPin(newPin)
    }

    fun resetVaultCompletely() {
        vaultDir.listFiles()?.forEach { it.delete() }
        prefs.edit().clear().apply()
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 65_536, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return factory.generateSecret(spec).encoded
    }

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plain)
        return byteArrayOf(iv.size.toByte()) + iv + cipherText
    }

    private fun decryptBytes(blob: ByteArray): ByteArray {
        require(blob.size > 2) { "Encrypted payload is invalid or corrupted." }
        val ivLen = blob[0].toInt() and 0xFF
        require(blob.size > 1 + ivLen) { "Encrypted payload IV length is invalid." }
        val iv = blob.copyOfRange(1, 1 + ivLen)
        val cipherText = blob.copyOfRange(1 + ivLen, blob.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(cipherText)
    }

    fun listEntries(): List<VaultEntry> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val raw = decryptBytes(indexFile.readBytes())
            val arr = JSONArray(String(raw, Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val ext = obj.getString("originalExtension")
                    add(
                        VaultEntry(
                            id = obj.getString("id"),
                            originalName = obj.getString("originalName"),
                            originalExtension = ext,
                            originalSizeBytes = obj.getLong("originalSizeBytes"),
                            encryptedFileName = obj.getString("encryptedFileName"),
                            addedAt = obj.getLong("addedAt"),
                            category = Formatters.categoryFor(ext, Formatters.mimeTypeFor(obj.getString("originalName")))
                        )
                    )
                }
            }.sortedByDescending { it.addedAt }
        }.getOrDefault(emptyList())
    }

    private fun saveEntries(entries: List<VaultEntry>) {
        val arr = JSONArray()
        entries.forEach { entry ->
            arr.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("originalName", entry.originalName)
                    put("originalExtension", entry.originalExtension)
                    put("originalSizeBytes", entry.originalSizeBytes)
                    put("encryptedFileName", entry.encryptedFileName)
                    put("addedAt", entry.addedAt)
                }
            )
        }
        val encrypted = encryptBytes(arr.toString().toByteArray(Charsets.UTF_8))
        FileOutputStream(indexFile).use { it.write(encrypted) }
    }

    fun encryptIntoVault(sourceBytes: ByteArray, originalName: String): Result<VaultEntry> = runCatching {
        val id = UUID.randomUUID().toString()
        val encName = "$id.uvf"
        val encBytes = encryptBytes(sourceBytes)
        FileOutputStream(File(vaultDir, encName)).use { it.write(encBytes) }
        val ext = Formatters.extensionOf(originalName)
        val entry = VaultEntry(
            id = id,
            originalName = originalName,
            originalExtension = ext,
            originalSizeBytes = sourceBytes.size.toLong(),
            encryptedFileName = encName,
            addedAt = System.currentTimeMillis(),
            category = Formatters.categoryFor(ext, Formatters.mimeTypeFor(originalName))
        )
        val updated = listEntries() + entry
        saveEntries(updated)
        entry
    }

    fun decryptEntryToBytes(entry: VaultEntry): Result<ByteArray> = runCatching {
        val encFile = File(vaultDir, entry.encryptedFileName)
        require(encFile.exists()) { "Encrypted vault file not found." }
        val raw = FileInputStream(encFile).use { it.readBytes() }
        decryptBytes(raw)
    }

    fun removeEntry(entry: VaultEntry): Result<Unit> = runCatching {
        File(vaultDir, entry.encryptedFileName).delete()
        val updated = listEntries().filterNot { it.id == entry.id }
        saveEntries(updated)
    }

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "unifiles_vault_master_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
    }
}
