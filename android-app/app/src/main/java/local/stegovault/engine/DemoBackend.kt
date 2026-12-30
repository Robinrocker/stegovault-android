package local.stegovault.engine

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** 缺库时的降级实现：用 Android Bitmap 编解码，算法见 [DemoCore]。 */
class DemoBackend : StegoBackend {
    override val isNative = false

    private class Pixels(val width: Int, val height: Int, val argb: IntArray)

    private fun decode(bytes: ByteArray): Pixels? = try {
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { bmp ->
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            Pixels(bmp.width, bmp.height, px).also { bmp.recycle() }
        }
    } catch (_: OutOfMemoryError) {
        null
    }

    override fun inspect(image: ByteArray, bitsPerChannel: Int): CarrierInfo {
        val p = decode(image) ?: return CarrierInfo(ok = false, error = ERR_INVALID_IMAGE)
        val header = DemoCore.readHeader(p.argb)
        return CarrierInfo(
            ok = true,
            width = p.width,
            height = p.height,
            maxPayloadBytes = DemoCore.maxSecretBytes(p.argb.size, bitsPerChannel),
            hasStegoHeader = header != null,
            headerVersion = header?.version ?: 0,
            embeddedBytes = header?.payloadLen ?: 0,
        )
    }

    override fun embed(carrier: ByteArray, secret: String, passphrase: String, bitsPerChannel: Int): ByteArray {
        val p = decode(carrier) ?: return ByteArray(0)
        // 半透明像素经预乘 Alpha 会丢失 LSB，Demo 模式统一按不透明输出。
        for (i in p.argb.indices) p.argb[i] = p.argb[i] or (0xFF shl 24)
        if (!DemoCore.embed(p.argb, secret, passphrase, bitsPerChannel)) return ByteArray(0)
        val bmp = Bitmap.createBitmap(p.argb, p.width, p.height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        val ok = bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        return if (ok) out.toByteArray() else ByteArray(0)
    }

    override fun extract(stegoPng: ByteArray, passphrase: String): ExtractResult {
        val p = decode(stegoPng) ?: return ExtractResult(ok = false, error = ERR_INVALID_IMAGE)
        return DemoCore.extract(p.argb, passphrase)
    }

    override fun compare(original: ByteArray, stegoPng: ByteArray): Fidelity {
        val a = decode(original) ?: return Fidelity(ok = false)
        val b = decode(stegoPng) ?: return Fidelity(ok = false)
        return DemoCore.fidelity(a.argb, b.argb)
    }
}
