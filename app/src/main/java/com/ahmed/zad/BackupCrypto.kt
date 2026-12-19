package com.ahmed.zad

import android.content.Context
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * The encrypted backup container.
 *
 * A backup is one file that ends in .zadbak:
 *
 *   "ZADBAK1\n"            8 bytes  magic
 *   1                      1 byte   container version
 *   flags                  1 byte   bit 0: the receipts archive is inside
 *   salt                  16 bytes  random, fresh for every file
 *   iv                    12 bytes  random, fresh for every file
 *   ciphertext            rest      AES-256-GCM over the payload below
 *
 * The payload is [4-byte length][manifest JSON][database bytes][optional ZIP of
 * the receipt images]. The manifest is inside the encrypted part, so nothing
 * about the user's money is readable without the password: it carries only the
 * app version, the Room schema version and identity hash, the creation time, the
 * row counts and whether receipts are included.
 *
 * The key is PBKDF2-HMAC-SHA256 over the user's password with 120,000 rounds and
 * the per-file salt. The IV is new for every file and never reused, and GCM's
 * authentication tag is checked on every read, so a damaged or tampered file is
 * rejected instead of being restored.
 */
internal object BackupCrypto {

    private val MAGIC = "ZADBAK1\n".toByteArray(Charsets.US_ASCII)
    private const val CONTAINER_VERSION: Byte = 1
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val HEADER_BYTES = 8 + 1 + 1 + SALT_BYTES + IV_BYTES

    const val FLAG_RECEIPTS = 1

    data class Manifest(
        val createdAt: Long,
        val appVersion: String,
        val schemaVersion: Int,
        val identityHash: String?,
        val databaseBytes: Long,
        val receiptsBytes: Long,
        val receiptsCount: Int,
        val includesReceipts: Boolean,
        val accounts: Int,
        val transactions: Int,
        val debts: Int,
        val obligations: Int,
        val plans: Int,
        val secretsFound: Int,
    ) {
        fun toJson(): String = JSONObject().apply {
            put("createdAt", createdAt)
            put("appVersion", appVersion)
            put("schemaVersion", schemaVersion)
            put("identityHash", identityHash ?: JSONObject.NULL)
            put("databaseBytes", databaseBytes)
            put("receiptsBytes", receiptsBytes)
            put("receiptsCount", receiptsCount)
            put("includesReceipts", includesReceipts)
            put("accounts", accounts)
            put("transactions", transactions)
            put("debts", debts)
            put("obligations", obligations)
            put("plans", plans)
            put("secretsFound", secretsFound)
        }.toString()

        companion object {
            fun fromJson(text: String): Manifest {
                val o = JSONObject(text)
                return Manifest(
                    createdAt = o.optLong("createdAt"),
                    appVersion = o.optString("appVersion"),
                    schemaVersion = o.optInt("schemaVersion"),
                    identityHash = if (o.isNull("identityHash")) null else o.optString("identityHash"),
                    databaseBytes = o.optLong("databaseBytes"),
                    receiptsBytes = o.optLong("receiptsBytes"),
                    receiptsCount = o.optInt("receiptsCount"),
                    includesReceipts = o.optBoolean("includesReceipts"),
                    accounts = o.optInt("accounts"),
                    transactions = o.optInt("transactions"),
                    debts = o.optInt("debts"),
                    obligations = o.optInt("obligations"),
                    plans = o.optInt("plans"),
                    secretsFound = o.optInt("secretsFound"),
                )
            }
        }
    }

    /** What a backup file claims about itself, read without the password. */
    data class Header(val version: Int, val flags: Int, val salt: ByteArray, val iv: ByteArray) {
        val includesReceipts: Boolean get() = flags and FLAG_RECEIPTS != 0
    }

    fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(raw, "AES")
    }

    private fun cipher(mode: Int, key: SecretKeySpec, iv: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG_BITS, iv))
        }

    fun readHeader(file: File): Header {
        val head = ByteArray(HEADER_BYTES)
        file.inputStream().use { input ->
            var got = 0
            while (got < HEADER_BYTES) {
                val n = input.read(head, got, HEADER_BYTES - got)
                if (n < 0) throw IllegalArgumentException("النسخة مش مكتملة")
                got += n
            }
        }
        if (!head.copyOfRange(0, 8).contentEquals(MAGIC)) {
            throw IllegalArgumentException("الملف ده مش نسخة احتياطية من زاد")
        }
        val version = head[8].toInt()
        if (version != CONTAINER_VERSION.toInt()) throw IllegalArgumentException("إصدار نسخة غير مدعوم")
        val flags = head[9].toInt()
        val salt = head.copyOfRange(10, 10 + SALT_BYTES)
        val iv = head.copyOfRange(10 + SALT_BYTES, HEADER_BYTES)
        return Header(version, flags, salt, iv)
    }

    /**
     * Writes an encrypted backup. [payload] receives a stream it fills with
     * [length][manifest][database][receipts] and returns nothing; the caller keeps
     * ownership of the plaintext sources.
     */
    fun write(
        output: OutputStream,
        password: CharArray,
        flags: Int,
        payload: (OutputStream) -> Unit,
    ) {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        output.write(MAGIC)
        output.write(CONTAINER_VERSION.toInt())
        output.write(flags)
        output.write(salt)
        output.write(iv)
        val cipher = cipher(Cipher.ENCRYPT_MODE, key(password, salt), iv)
        CipherOutputStream(output, cipher).use { encrypted ->
            payload(encrypted)
            encrypted.flush()
        }
    }

    /** Opens the payload for reading; the GCM tag is verified when the stream ends. */
    fun read(input: InputStream, password: CharArray, header: Header): InputStream {
        // Skip the header: the caller may have already consumed it.
        val cipher = cipher(Cipher.DECRYPT_MODE, key(password, header.salt), header.iv)
        return CipherInputStream(input, cipher)
    }

    fun readPayloadLength(input: InputStream): Int {
        val size = ByteArray(4)
        var got = 0
        while (got < 4) {
            val n = input.read(size, got, 4 - got)
            if (n < 0) throw IllegalArgumentException("النسخة مش مكتملة")
            got += n
        }
        return ((size[0].toInt() and 0xFF) shl 24) or
            ((size[1].toInt() and 0xFF) shl 16) or
            ((size[2].toInt() and 0xFF) shl 8) or
            (size[3].toInt() and 0xFF)
    }

    fun writePayloadLength(output: OutputStream, length: Int) {
        output.write(byteArrayOf(
            (length ushr 24).toByte(), (length ushr 16).toByte(),
            (length ushr 8).toByte(), length.toByte(),
        ))
    }

    /** Size a backup will take before it is written, so the user sees it first. */
    fun estimatedSize(databaseBytes: Long, receiptsBytes: Long): Long =
        HEADER_BYTES + 4L + 512L + databaseBytes + receiptsBytes + 16L
}
