package com.wangzan101.mika.backup

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal class BackupAuthenticationFailed : BackupException("Wrong password or damaged backup")

/**
 * MIKABK01 | salt[16] | nonce prefix[8] | records.
 * Each record is u32 length | ciphertext | 128-bit tag, with the header and length
 * as AAD and prefix || u32 sequence as nonce. A zero-length authenticated record
 * MUST terminate the stream, including the central directory. Integers are big endian.
 *
 * One doFinal per record: some Android/JVM providers buffer an entire GCM message;
 * CipherInputStream can suppress tag failures. Never hand out provisional plaintext.
 * The caller owns the password. Only ciphertext is ever staged on disk.
 */
internal class BackupEnvelope(
    private val file: File,
    private val checkActive: () -> Unit,
) {
    companion object {
        private val magic = "MIKABK01".encodeToByteArray()
        private val random = SecureRandom()
        private const val BLOCK = 64 * 1024
        private const val TAG = 16
        private const val SALT = 16
        private const val PREFIX = 8
        // Physical cap independent of the engine's decompressed limit (including metadata).
        private const val MAX_STREAM = BackupEngine.MAX_BACKUP_BYTES + 16L * 1024 * 1024

        fun isProtected(input: InputStream): Boolean {
            val bytes = ByteArray(magic.size)
            try {
                DataInputStream(input).readFully(bytes)
            } catch (_: EOFException) {
                throw BackupException("Incomplete backup header")
            }
            if (bytes.contentEquals(magic)) return true
            if (ByteBuffer.wrap(bytes).int == 0x504b0304) return false
            throw BackupException("Unknown backup format")
        }

        private fun derive(password: CharArray?, salt: ByteArray): SecretKey {
            // Legacy ZIPs also get a random one-use staging key, never persisted.
            val raw = if (password == null) ByteArray(32).also(random::nextBytes) else {
                if (password.isEmpty() || password.all { it.isWhitespace() }) throw BackupAuthenticationFailed()
                val spec = PBEKeySpec(password, salt, 600_000, 256)
                try {
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
                } finally {
                    spec.clearPassword()
                }
            }
            return try { SecretKeySpec(raw, "AES") } finally { raw.fill(0) }
        }
    }

    private val header = ByteArray(magic.size + SALT + PREFIX)
    private lateinit var key: SecretKey

    private fun init(password: CharArray?) {
        key = derive(password, header.copyOfRange(magic.size, magic.size + SALT))
        checkActive()
    }

    private fun crypt(mode: Int, index: Int, size: Int, data: ByteArray): ByteArray {
        checkActive()
        val nonce = ByteBuffer.allocate(12).put(header, magic.size + SALT, PREFIX).putInt(index).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(mode, key, GCMParameterSpec(128, nonce))
        cipher.updateAAD(header)
        cipher.updateAAD(ByteBuffer.allocate(4).putInt(size).array())
        return cipher.doFinal(data, 0, if (mode == Cipher.ENCRYPT_MODE) size else size + TAG)
    }

    private inner class Encoder(output: OutputStream) : OutputStream() {
        private val sink = DataOutputStream(output)
        private val block = ByteArray(BLOCK)
        private var count = 0
        private var index = 0
        private var total = 0L

        private fun emit() {
            total += count
            if (total > MAX_STREAM) throw BackupTooLargeException()
            sink.writeInt(count)
            sink.write(crypt(Cipher.ENCRYPT_MODE, index++, count, block))
            count = 0
        }

        override fun write(b: Int) {
            block[count++] = b.toByte()
            if (count == BLOCK) emit()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            var pos = off
            while (pos < off + len) {
                val n = minOf(BLOCK - count, off + len - pos)
                b.copyInto(block, count, pos, pos + n)
                count += n
                pos += n
                if (count == BLOCK) emit()
            }
        }

        fun finish() {
            if (count > 0) emit()
            emit()
            block.fill(0)
        }
    }

    private inner class Decoder(
        private val source: DataInputStream,
        private val mirror: DataOutputStream? = null,
    ) : InputStream() {
        private var index = 0
        private var total = 0L
        private var short = false
        private var finished = false
        private var block = ByteArray(0)
        private var pos = 0

        private fun availableBlock(): Boolean {
            if (pos < block.size) return true
            if (finished) return false
            try {
                val size = source.readInt()
                if (size !in 0..BLOCK || (short && size != 0)) throw BackupAuthenticationFailed()
                total += size
                if (total > MAX_STREAM) throw BackupTooLargeException()
                short = size < BLOCK
                val sealed = ByteArray(size + TAG)
                source.readFully(sealed)
                block = crypt(Cipher.DECRYPT_MODE, index++, size, sealed)
                pos = 0
                finished = size == 0
                if (finished && source.read() != -1) throw BackupAuthenticationFailed()
                mirror?.writeInt(size)
                mirror?.write(sealed)
                return !finished
            } catch (_: GeneralSecurityException) {
                throw BackupAuthenticationFailed()
            } catch (_: EOFException) {
                throw BackupAuthenticationFailed()
            }
        }

        override fun read(): Int = if (availableBlock()) block[pos++].toInt() and 255 else -1
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!availableBlock()) return -1
            val n = minOf(len, block.size - pos)
            block.copyInto(b, off, pos, pos + n)
            pos += n
            return n
        }

        override fun close() = source.close()
    }

    fun <T> encode(password: CharArray?, write: (OutputStream) -> T): T {
        random.nextBytes(header)
        magic.copyInto(header)
        init(password)
        return file.outputStream().buffered().use { output ->
            output.write(header)
            val encoder = Encoder(output)
            write(encoder).also { encoder.finish() }
        }
    }

    /** Snapshot once, authenticating *every* record before ZIP parsing, recovery or KeyStore access. */
    fun receive(input: InputStream, password: CharArray?) {
        val source = DataInputStream(input.buffered())
        source.mark(header.size)
        val encrypted = isProtected(source)
        source.reset()
        if (encrypted != (password != null)) throw BackupAuthenticationFailed()
        if (!encrypted) {
            encode(null) { output -> source.copyTo(output) }
            return
        }
        try {
            source.readFully(header)
        } catch (_: EOFException) {
            throw BackupAuthenticationFailed()
        }
        init(password)
        DataOutputStream(file.outputStream().buffered()).use { mirror ->
            mirror.write(header)
            val reader = Decoder(source, mirror)
            val buffer = ByteArray(BLOCK)
            while (reader.read(buffer) != -1) { /* verify through final tag and physical EOF */ }
            buffer.fill(0)
        }
    }

    fun open(): InputStream {
        val source = DataInputStream(file.inputStream().buffered())
        try {
            val actual = ByteArray(header.size)
            source.readFully(actual)
            if (!actual.contentEquals(header)) throw BackupAuthenticationFailed()
            return Decoder(source)
        } catch (failure: Exception) {
            source.close()
            throw failure
        }
    }

    fun publish(encrypted: Boolean, openOutput: () -> OutputStream) {
        checkActive()
        val source = if (encrypted) file.inputStream() else open()
        source.use { input -> openOutput().use { output -> input.copyTo(output) } }
    }
}
