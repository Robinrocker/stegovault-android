package local.stegovault.engine

import local.stegovault.nativebridge.StegoVaultNative

/** 全部方法为耗时同步调用，必须在后台线程执行。 */
interface StegoBackend {
    val isNative: Boolean
    fun inspect(image: ByteArray, bitsPerChannel: Int): CarrierInfo

    /** 失败返回空数组。 */
    fun embed(carrier: ByteArray, secret: String, passphrase: String, bitsPerChannel: Int): ByteArray
    fun extract(stegoPng: ByteArray, passphrase: String): ExtractResult
    fun compare(original: ByteArray, stegoPng: ByteArray): Fidelity
}

private class NativeBackend : StegoBackend {
    override val isNative = true

    // runCatching 同时兜住 .so 符号缺失（UnsatisfiedLinkError）。
    override fun inspect(image: ByteArray, bitsPerChannel: Int) = runCatching {
        EngineJson.carrier(StegoVaultNative.inspectCarrier(image, bitsPerChannel))
    }.getOrElse { CarrierInfo(ok = false, error = it.javaClass.simpleName) }

    override fun embed(carrier: ByteArray, secret: String, passphrase: String, bitsPerChannel: Int) =
        runCatching { StegoVaultNative.embedSecret(carrier, secret, passphrase, bitsPerChannel) }
            .getOrElse { ByteArray(0) }

    override fun extract(stegoPng: ByteArray, passphrase: String) = runCatching {
        EngineJson.extract(StegoVaultNative.extractSecret(stegoPng, passphrase))
    }.getOrElse { ExtractResult(ok = false, error = it.javaClass.simpleName) }

    override fun compare(original: ByteArray, stegoPng: ByteArray) = runCatching {
        EngineJson.fidelity(StegoVaultNative.compareFidelity(original, stegoPng))
    }.getOrElse { Fidelity(ok = false) }
}

fun createBackend(): StegoBackend =
    if (StegoVaultNative.isLoaded) NativeBackend() else DemoBackend()
