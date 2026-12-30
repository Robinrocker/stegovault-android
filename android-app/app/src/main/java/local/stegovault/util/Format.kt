package local.stegovault.util

import local.stegovault.engine.ERR_BAD_RESPONSE
import local.stegovault.engine.ERR_INVALID_IMAGE
import local.stegovault.engine.ERR_NO_HEADER
import local.stegovault.engine.ERR_WRONG_PASSPHRASE
import java.util.Locale

fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
}

fun formatDecimal(value: Double, digits: Int = 2): String =
    String.format(Locale.US, "%.${digits}f", value)

fun errorMessage(code: String): String = when (code) {
    ERR_NO_HEADER -> "未检测到 STGV 隐写头：这张图没有藏内容，或已被重新压缩破坏。"
    ERR_WRONG_PASSPHRASE -> "认证失败：口令错误，或图片数据已损坏/被篡改。"
    ERR_INVALID_IMAGE -> "无法识别的图片文件。"
    ERR_BAD_RESPONSE -> "引擎返回了无法解析的结果。"
    else -> "处理失败：${code.ifEmpty { "未知错误" }}"
}
