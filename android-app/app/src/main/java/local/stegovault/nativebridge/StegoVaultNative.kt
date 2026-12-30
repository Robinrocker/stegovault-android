package local.stegovault.nativebridge

/**
 * Rust 引擎 libstegovault_core.so 的 JNI 桥接，签名与 CONTRACT.md 逐字对齐。
 * 缺库时 [isLoaded] 为 false，调用方必须改用 Demo 实现，不得调用 external 方法。
 */
object StegoVaultNative {
    val isLoaded: Boolean = try {
        System.loadLibrary("stegovault_core")
        true
    } catch (_: Throwable) {
        false
    }

    external fun inspectCarrier(imageBytes: ByteArray, bitsPerChannel: Int): String

    external fun embedSecret(
        carrierImageBytes: ByteArray,
        secretText: String,
        passphrase: String,
        bitsPerChannel: Int
    ): ByteArray

    external fun extractSecret(stegoPngBytes: ByteArray, passphrase: String): String

    external fun compareFidelity(originalBytes: ByteArray, stegoPngBytes: ByteArray): String
}
