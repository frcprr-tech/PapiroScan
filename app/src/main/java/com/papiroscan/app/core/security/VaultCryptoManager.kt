package com.papiroscan.app.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

data class PinCredentials(
    val hashBase64: String,
    val saltBase64: String
)

object VaultCryptoManager {

    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val VAULT_KEY_ALIAS = "PapiroScanVaultMasterKeyV1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 120_000
    private const val PBKDF2_KEY_BITS = 256
    private val MAGIC_HEADER = byteArrayOf(0x50, 0x53, 0x56, 0x31) // "PSV1"

    private val secureRandom = SecureRandom()

    @Synchronized
    private fun getOrCreateMasterKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(VAULT_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            VAULT_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun isEncryptedFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 24L) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(MAGIC_HEADER.size)
                val read = fis.read(header)
                read == MAGIC_HEADER.size && header.contentEquals(MAGIC_HEADER)
            }
        }.getOrDefault(false)
    }

    fun isEncryptedBytes(data: ByteArray): Boolean {
        if (data.size < MAGIC_HEADER.size + 16) return false
        for (i in MAGIC_HEADER.indices) {
            if (data[i] != MAGIC_HEADER[i]) return false
        }
        return true
    }

    fun encryptBytes(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateMasterKey())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain)

        val out = ByteArray(MAGIC_HEADER.size + 1 + iv.size + encrypted.size)
        var pos = 0
        System.arraycopy(MAGIC_HEADER, 0, out, pos, MAGIC_HEADER.size)
        pos += MAGIC_HEADER.size
        out[pos++] = iv.size.toByte()
        System.arraycopy(iv, 0, out, pos, iv.size)
        pos += iv.size
        System.arraycopy(encrypted, 0, out, pos, encrypted.size)
        return out
    }

    fun decryptBytes(payload: ByteArray): ByteArray {
        if (!isEncryptedBytes(payload)) return payload
        var pos = MAGIC_HEADER.size
        val ivLen = payload[pos++].toInt() and 0xFF
        require(ivLen in 12..32 && pos + ivLen < payload.size) {
            "Cabecera de cifrado inválida"
        }
        val iv = payload.copyOfRange(pos, pos + ivLen)
        pos += ivLen
        val cipherText = payload.copyOfRange(pos, payload.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateMasterKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    fun encryptFileInPlace(file: File) {
        if (!file.exists() || !file.isFile || isEncryptedFile(file)) return
        val plain = file.readBytes()
        val encrypted = encryptBytes(plain)
        plain.fill(0)

        val tmp = File(file.parentFile, "${file.name}.enc.tmp")
        FileOutputStream(tmp).use { it.write(encrypted) }
        secureWipeFile(file)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            secureWipeFile(tmp)
        }
    }

    fun decryptFileInPlace(file: File) {
        if (!file.exists() || !file.isFile || !isEncryptedFile(file)) return
        val encrypted = file.readBytes()
        val plain = decryptBytes(encrypted)

        val tmp = File(file.parentFile, "${file.name}.dec.tmp")
        FileOutputStream(tmp).use { it.write(plain) }
        plain.fill(0)
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            secureWipeFile(tmp)
        }
    }

    fun decryptFileToBytes(file: File): ByteArray {
        val raw = file.readBytes()
        return if (isEncryptedBytes(raw)) decryptBytes(raw) else raw
    }

    fun decryptFileToTemp(sourceFile: File, tempOut: File): File {
        tempOut.parentFile?.mkdirs()
        val plain = decryptFileToBytes(sourceFile)
        FileOutputStream(tempOut).use { it.write(plain) }
        plain.fill(0)
        return tempOut
    }

    fun secureWipeFile(file: File) {
        if (!file.exists() || !file.isFile) return
        runCatching {
            val len = file.length()
            if (len > 0) {
                RandomAccessFile(file, "rw").use { raf ->
                    val zeros = ByteArray(8192)
                    var written = 0L
                    raf.seek(0)
                    while (written < len) {
                        val toWrite = minOf(zeros.size.toLong(), len - written).toInt()
                        raf.write(zeros, 0, toWrite)
                        written += toWrite
                    }
                }
            }
            file.delete()
        }
    }

    fun createPinHash(pin: String): PinCredentials {
        val salt = ByteArray(16)
        secureRandom.nextBytes(salt)
        val hash = pbkdf2(pin.toCharArray(), salt)
        return PinCredentials(
            hashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
            saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP)
        )
    }

    fun verifyPin(pin: String, storedHashBase64: String, storedSaltBase64: String): Boolean {
        if (storedHashBase64.isBlank() || storedSaltBase64.isBlank()) return false
        return runCatching {
            val salt = Base64.decode(storedSaltBase64, Base64.NO_WRAP)
            val expected = Base64.decode(storedHashBase64, Base64.NO_WRAP)
            val candidate = pbkdf2(pin.toCharArray(), salt)
            MessageDigest.isEqual(expected, candidate)
        }.getOrDefault(false)
    }

    private fun pbkdf2(chars: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, PBKDF2_KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec)
                .encoded
        } finally {
            spec.clearPassword()
        }
    }
}
