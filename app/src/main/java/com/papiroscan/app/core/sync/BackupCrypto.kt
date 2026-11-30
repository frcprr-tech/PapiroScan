package com.papiroscan.app.core.sync

import java.io.DataInputStream
import java.io.EOFException
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Formato de respaldo por bloques (PSB2): permite cifrar/descifrar respaldos de cualquier tamaño
 * sin cargarlos en memoria.
 *
 * Cabecera: "PSB2" | sal(16) | prefijo de nonce(8)
 * Bloques:  longitud(4, big-endian) | AES-256-GCM(bloque ≤ 1 MiB)
 * Cada bloque usa nonce = prefijo + contador(4) y como dato autenticado un byte que indica si es el
 * último: reordenar, quitar o truncar bloques hace fallar el descifrado.
 */
object BackupCrypto {
    val MAGIC_V2 = byteArrayOf(0x50, 0x53, 0x42, 0x32) // "PSB2"
    private const val CHUNK = 1 shl 20
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 210_000
    private const val PBKDF2_BITS = 256

    fun deriveKey(password: String, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, PBKDF2_BITS)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun nonce(prefix: ByteArray, counter: Int): ByteArray =
        ByteBuffer.allocate(12).put(prefix).putInt(counter).array()

    /** Flujo que cifra todo lo que se le escribe. Hay que cerrarlo para emitir el último bloque. */
    class EncryptingOutputStream(private val sink: OutputStream, password: String) : FilterOutputStream(sink) {
        private val random = SecureRandom()
        private val salt = ByteArray(16).also { random.nextBytes(it) }
        private val prefix = ByteArray(8).also { random.nextBytes(it) }
        private val key = deriveKey(password, salt)
        private val buf = ByteArray(CHUNK)
        private var len = 0
        private var counter = 0
        private var closed = false

        init {
            sink.write(MAGIC_V2); sink.write(salt); sink.write(prefix)
        }

        override fun write(b: Int) {
            if (len == CHUNK) flushChunk(false)
            buf[len++] = b.toByte()
        }

        override fun write(b: ByteArray, off: Int, l: Int) {
            var o = off; var rem = l
            while (rem > 0) {
                if (len == CHUNK) flushChunk(false)
                val n = minOf(rem, CHUNK - len)
                System.arraycopy(b, o, buf, len, n)
                len += n; o += n; rem -= n
            }
        }

        private fun flushChunk(last: Boolean) {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, counter++)))
            cipher.updateAAD(byteArrayOf(if (last) 1 else 0))
            val ct = cipher.doFinal(buf, 0, len)
            sink.write(ByteBuffer.allocate(4).putInt(ct.size).array())
            sink.write(ct)
            buf.fill(0, 0, len)
            len = 0
        }

        override fun flush() = sink.flush()

        override fun close() {
            if (closed) return
            closed = true
            flushChunk(true)
            sink.flush()
            sink.close()
        }
    }

    /** Descifra un respaldo PSB2 (sin la cabecera mágica, que ya debe haberse leído). */
    class DecryptingInputStream(source: InputStream, password: String) : InputStream() {
        private val input = DataInputStream(source)
        private val salt = ByteArray(16).also { input.readFully(it) }
        private val prefix = ByteArray(8).also { input.readFully(it) }
        private val key = deriveKey(password, salt)
        private var plain = ByteArray(0)
        private var pos = 0
        private var counter = 0
        private var finished = false

        private fun nextChunk(): Boolean {
            if (finished) return false
            val size = try { input.readInt() } catch (_: EOFException) {
                error("Respaldo incompleto (el archivo está cortado)")
            }
            require(size in 16..(CHUNK + 16)) { "Archivo de respaldo dañado" }
            val ct = ByteArray(size).also { input.readFully(it) }
            val c = counter++
            plain = decrypt(ct, c, last = false) ?: decrypt(ct, c, last = true)?.also { finished = true }
                ?: error("Contraseña incorrecta o archivo de respaldo dañado")
            pos = 0
            return true
        }

        private fun decrypt(ct: ByteArray, c: Int, last: Boolean): ByteArray? = runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, c)))
            cipher.updateAAD(byteArrayOf(if (last) 1 else 0))
            cipher.doFinal(ct)
        }.getOrNull()

        override fun read(): Int {
            while (pos >= plain.size) if (!nextChunk()) return -1
            return plain[pos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (pos >= plain.size) if (!nextChunk()) return -1
            val n = minOf(len, plain.size - pos)
            System.arraycopy(plain, pos, b, off, n)
            pos += n
            return n
        }

        /** true si se llegó al bloque final autenticado (el respaldo está completo). */
        fun reachedAuthenticatedEnd(): Boolean {
            while (!finished) if (!nextChunk()) break
            return finished
        }

        override fun close() = input.close()
    }
}
