package local.stegovault.image

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val MAX_FILE_BYTES = 50 * 1024 * 1024
const val SAVE_DIR = "Pictures/StegoVault"

object ImageIo {
    /** 内置 640×480 深空几何渐变载体图，只存在于内存。 */
    fun builtInCanvas(): ByteArray {
        val w = 640
        val h = 480
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val random = Random(7)

        paint.shader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            intArrayOf(0xFF090A0F.toInt(), 0xFF171337.toInt(), 0xFF062A2A.toInt()),
            null, Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)

        fun glow(x: Float, y: Float, r: Float, color: Int) {
            paint.shader = RadialGradient(x, y, r, color, color and 0x00FFFFFF, Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, r, paint)
        }
        glow(170f, 130f, 260f, 0x708B5CF6)
        glow(500f, 360f, 280f, 0x6010B981)
        glow(520f, 80f, 120f, 0x40F59E0B)

        paint.shader = null
        repeat(170) {
            paint.color = ((random.nextInt(60, 220)) shl 24) or 0x00E5E7FF
            canvas.drawCircle(random.nextFloat() * w, random.nextFloat() * h, random.nextFloat() * 1.6f + 0.4f, paint)
        }

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.5f
        for (i in 0 until 5) {
            val r = 56f + i * 34f
            val path = Path()
            for (k in 0..6) {
                val a = Math.PI / 3 * k + i * 0.12
                val x = w / 2f + (r * cos(a)).toFloat()
                val y = h / 2f + (r * sin(a)).toFloat()
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            paint.color = if (i % 2 == 0) 0x8010B981.toInt() else 0x808B5CF6.toInt()
            canvas.drawPath(path, paint)
        }
        return toPng(bmp).also { bmp.recycle() }
    }

    fun readUri(context: Context, uri: Uri): ByteArray {
        val input = context.contentResolver.openInputStream(uri) ?: throw IOException("无法打开所选文件")
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_FILE_BYTES) throw IOException("图片超过 50 MB")
            }
            return out.toByteArray()
        }
    }

    fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull() ?: "相册图片"

    /**
     * 引擎按原始像素解码，不处理 EXIF 方向；相机照片带旋转标记时，先转正并转成无损 PNG。
     * 仅用于**载体图**；隐写 PNG 绝不能走这里。
     */
    fun uprightCarrier(bytes: ByteArray): ByteArray {
        val orientation = runCatching {
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        if (orientation <= ExifInterface.ORIENTATION_NORMAL) return bytes
        val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        return toPng(bmp).also { bmp.recycle() }
    }

    fun preview(bytes: ByteArray, maxSide: Int = 1080): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** 原样写入 PNG 字节（不重新编码），返回相对路径。 */
    fun savePng(context: Context, png: ByteArray): String {
        val name = "stego_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".png"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, SAVE_DIR)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("无法创建相册文件")
        try {
            val output = resolver.openOutputStream(uri) ?: throw IOException("无法写入相册文件")
            output.use { it.write(png) }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Exception) {
            // 只清理本次刚创建的半成品条目。
            resolver.delete(uri, null, null)
            throw e
        }
        return "$SAVE_DIR/$name"
    }

    private fun toPng(bmp: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) throw IOException("PNG 编码失败")
        return out.toByteArray()
    }
}
