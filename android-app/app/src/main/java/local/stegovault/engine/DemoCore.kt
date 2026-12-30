package local.stegovault.engine

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.math.log10

/**
 * Demo Mode 的纯 JVM 实现：PBKDF2 + AES-GCM + RGB LSB。
 * 仅用于缺少 .so 时演示流程，**与 Rust 引擎不互通**：头部版本号刻意使用 [VERSION]=0x7F 以区分。
 * 像素一律是 ARGB_8888 的 Int 数组。
 */
object DemoCore {
    const val VERSION = 0x7F
    private const val HEADER_BYTES = 10
    private const val HEADER_CHANNELS = HEADER_BYTES * 8
    private const val SALT = 16
    private const val NONCE = 12
    private const val TAG = 16
    private const val OVERHEAD = SALT + NONCE + TAG
    private val MAGIC = "STGV".toByteArray(Charsets.US_ASCII)

    data class Header(val version: Int, val bits: Int, val payloadLen: Long)

    fun maxSecretBytes(pixelCount: Int, bits: Int): Long =
        ((pixelCount * 3L - HEADER_CHANNELS) * bits / 8 - OVERHEAD).coerceAtLeast(0)

    fun readHeader(px: IntArray): Header? {
        if (px.size * 3L < HEADER_CHANNELS) return null
        val h = read(px, 0, HEADER_BYTES, 1)
        if (!h.copyOfRange(0, 4).contentEquals(MAGIC)) return null
        var len = 0L
        for (i in 6 until 10) len = (len shl 8) or (h[i].toLong() and 0xFF)
        return Header(h[4].toInt() and 0xFF, h[5].toInt() and 0xFF, len)
    }

    /** 原地写入；容量不足、口令为空或参数非法时返回 false 且不改像素。 */
    fun embed(px: IntArray, secret: String, passphrase: String, bits: Int): Boolean {
        if (passphrase.isEmpty() || bits !in 1..2) return false
        val plain = secret.toByteArray(Charsets.UTF_8)
        if (plain.size > maxSecretBytes(px.size, bits)) return false
        val random = SecureRandom()
        val salt = ByteArray(SALT).also(random::nextBytes)
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val payload = salt + nonce + cipher(Cipher.ENCRYPT_MODE, passphrase, salt, nonce).doFinal(plain)
        val len = payload.size
        val header = MAGIC + byteArrayOf(
            VERSION.toByte(), bits.toByte(),
            (len ushr 24).toByte(), (len ushr 16).toByte(), (len ushr 8).toByte(), len.toByte(),
        )
        write(px, 0, header, 1)
        write(px, HEADER_CHANNELS, payload, bits)
        return true
    }

    fun extract(px: IntArray, passphrase: String): ExtractResult {
        val start = System.nanoTime()
        val header = readHeader(px) ?: return ExtractResult(ok = false, error = ERR_NO_HEADER)
        val available = (px.size * 3L - HEADER_CHANNELS) * header.bits / 8
        if (header.version != VERSION || header.bits !in 1..2 ||
            header.payloadLen < OVERHEAD || header.payloadLen > available || passphrase.isEmpty()
        ) {
            return ExtractResult(ok = false, error = ERR_WRONG_PASSPHRASE)
        }
        val payload = read(px, HEADER_CHANNELS, header.payloadLen.toInt(), header.bits)
        val plain = runCatching {
            val salt = payload.copyOfRange(0, SALT)
            val nonce = payload.copyOfRange(SALT, SALT + NONCE)
            cipher(Cipher.DECRYPT_MODE, passphrase, salt, nonce)
                .doFinal(payload, SALT + NONCE, payload.size - SALT - NONCE)
        }.getOrElse { return ExtractResult(ok = false, error = ERR_WRONG_PASSPHRASE) }
        return ExtractResult(
            ok = true,
            secretText = plain.toString(Charsets.UTF_8),
            payloadBytes = header.payloadLen,
            bitsPerChannel = header.bits,
            elapsedMs = (System.nanoTime() - start) / 1e6,
        )
    }

    fun fidelity(a: IntArray, b: IntArray): Fidelity {
        if (a.size != b.size || a.isEmpty()) return Fidelity(ok = false)
        var squared = 0L
        var max = 0
        var changed = 0L
        for (i in a.indices) {
            for (shift in intArrayOf(16, 8, 0)) {
                val d = abs(((a[i] ushr shift) and 0xFF) - ((b[i] ushr shift) and 0xFF))
                if (d != 0) changed++
                if (d > max) max = d
                squared += (d * d).toLong()
            }
        }
        val channels = a.size * 3.0
        // 完全一致时 PSNR 为无穷大，这里封顶 99 dB。
        val psnr = if (squared == 0L) 99.0 else 10 * log10(255.0 * 255.0 / (squared / channels))
        return Fidelity(true, psnr, max, changed * 100.0 / channels)
    }

    private fun cipher(mode: Int, passphrase: String, salt: ByteArray, nonce: ByteArray): Cipher {
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, 120_000, 256)).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG * 8, nonce))
        }
    }

    // 通道序号 c：像素 c/3 的 R、G、B（高位优先）；Alpha 不动。
    private fun shiftOf(channel: Int) = 16 - (channel % 3) * 8

    private fun write(px: IntArray, firstChannel: Int, data: ByteArray, bits: Int) {
        val total = data.size * 8
        var bit = 0
        var c = firstChannel
        while (bit < total) {
            var value = 0
            repeat(bits) {
                val b = if (bit < total) (data[bit / 8].toInt() ushr (7 - bit % 8)) and 1 else 0
                value = (value shl 1) or b
                bit++
            }
            val mask = (1 shl bits) - 1
            px[c / 3] = (px[c / 3] and (mask shl shiftOf(c)).inv()) or (value shl shiftOf(c))
            c++
        }
    }

    private fun read(px: IntArray, firstChannel: Int, size: Int, bits: Int): ByteArray {
        val out = ByteArray(size)
        val total = size * 8
        var bit = 0
        var c = firstChannel
        while (bit < total) {
            val value = px[c / 3] ushr shiftOf(c)
            for (k in bits - 1 downTo 0) {
                if (bit >= total) break
                if ((value ushr k) and 1 == 1) {
                    out[bit / 8] = (out[bit / 8].toInt() or (0x80 ushr (bit % 8))).toByte()
                }
                bit++
            }
            c++
        }
        return out
    }
}
