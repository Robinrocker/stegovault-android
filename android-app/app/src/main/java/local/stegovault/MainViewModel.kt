package local.stegovault

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import local.stegovault.engine.CarrierInfo
import local.stegovault.engine.ExtractResult
import local.stegovault.engine.Fidelity
import local.stegovault.engine.createBackend
import local.stegovault.image.ImageIo
import local.stegovault.util.errorMessage

class LoadedImage(
    val bytes: ByteArray,
    val preview: Bitmap,
    val label: String,
    val info: CarrierInfo,
    val builtIn: Boolean = false,
)

class HideResult(
    val png: ByteArray,
    val fidelity: Fidelity,
    val verified: Boolean,
    val verifyMs: Double,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val backend = createBackend()
    val isNative = backend.isNative

    var tab by mutableIntStateOf(0)

    var carrier by mutableStateOf<LoadedImage?>(null)
        private set
    var secret by mutableStateOf("")
        private set
    var hidePassphrase by mutableStateOf("")
        private set
    var bits by mutableIntStateOf(1)
        private set
    var hideBusy by mutableStateOf(false)
        private set
    var hideError by mutableStateOf("")
        private set
    var hideResult by mutableStateOf<HideResult?>(null)
        private set
    var savedPath by mutableStateOf("")
        private set
    var saving by mutableStateOf(false)
        private set

    var revealImage by mutableStateOf<LoadedImage?>(null)
        private set
    var revealPassphrase by mutableStateOf("")
        private set
    var revealBusy by mutableStateOf(false)
        private set
    var revealResult by mutableStateOf<ExtractResult?>(null)
        private set
    var revealError by mutableStateOf("")
        private set

    /** 解密页载体每换一次递增，用来丢弃过期的异步结果。 */
    private var revealSeq = 0

    init {
        resetCanvas()
    }

    fun updateSecret(value: String) {
        secret = value
        clearHideResult()
    }

    fun updateHidePassphrase(value: String) {
        hidePassphrase = value
        clearHideResult()
    }

    fun updateBits(value: Int) {
        if (value == bits || hideBusy) return
        bits = value
        clearHideResult()
        val current = carrier ?: return
        loadCarrier { LoadedImage(current.bytes, current.preview, current.label, inspect(current.bytes), current.builtIn) }
    }

    fun resetCanvas() = loadCarrier {
        load(ImageIo.builtInCanvas(), "内置深空画布", builtIn = true)
    }

    fun pickCarrier(uri: Uri) = loadCarrier {
        val context = getApplication<Application>()
        val bytes = ImageIo.uprightCarrier(ImageIo.readUri(context, uri))
        load(bytes, ImageIo.displayName(context, uri))
    }

    private fun inspect(bytes: ByteArray): CarrierInfo {
        val info = backend.inspect(bytes, bits)
        check(info.ok) { errorMessage(info.error) }
        return info
    }

    private fun load(bytes: ByteArray, label: String, builtIn: Boolean = false): LoadedImage {
        val info = inspect(bytes)
        val preview = checkNotNull(ImageIo.preview(bytes)) { "无法生成预览" }
        return LoadedImage(bytes, preview, label, info, builtIn)
    }

    private fun loadCarrier(block: () -> LoadedImage) {
        if (hideBusy) return
        hideBusy = true
        clearHideResult()
        viewModelScope.launch {
            try {
                carrier = withContext(Dispatchers.Default) { block() }
            } catch (e: Throwable) {
                hideError = describe(e)
            } finally {
                hideBusy = false
            }
        }
    }

    fun embed() {
        val source = carrier ?: return
        if (hideBusy || secret.isEmpty() || hidePassphrase.isEmpty()) return
        val text = secret
        val pass = hidePassphrase
        val depth = bits
        hideBusy = true
        clearHideResult()
        viewModelScope.launch {
            try {
                val (result, image) = withContext(Dispatchers.Default) {
                    val png = backend.embed(source.bytes, text, pass, depth)
                    check(png.isNotEmpty()) { "写入失败：容量不足、图片损坏或口令为空。" }
                    val fidelity = backend.compare(source.bytes, png)
                    val readBack = backend.extract(png, pass)
                    val result = HideResult(png, fidelity, readBack.ok && readBack.secretText == text, readBack.elapsedMs)
                    result to load(png, "刚生成的隐写 PNG")
                }
                hideResult = result
                applyRevealImage(image)
            } catch (e: Throwable) {
                hideError = describe(e)
            } finally {
                hideBusy = false
            }
        }
    }

    fun save() {
        val result = hideResult ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            try {
                val path = withContext(Dispatchers.IO) { ImageIo.savePng(getApplication(), result.png) }
                if (hideResult === result) savedPath = path
            } catch (e: Throwable) {
                hideError = "保存失败：${describe(e)}"
            } finally {
                saving = false
            }
        }
    }

    fun updateRevealPassphrase(value: String) {
        revealPassphrase = value
        revealResult = null
        revealError = ""
    }

    fun pickRevealImage(uri: Uri) {
        val seq = ++revealSeq
        revealImage = null
        revealResult = null
        revealError = ""
        revealBusy = true
        viewModelScope.launch {
            try {
                val image = withContext(Dispatchers.Default) {
                    val context = getApplication<Application>()
                    // 原始字节原样交给引擎，任何重编码都可能破坏 LSB。
                    load(ImageIo.readUri(context, uri), ImageIo.displayName(context, uri))
                }
                if (seq == revealSeq) revealImage = image
            } catch (e: Throwable) {
                if (seq == revealSeq) revealError = describe(e)
            } finally {
                if (seq == revealSeq) revealBusy = false
            }
        }
    }

    fun reveal() {
        val source = revealImage ?: return
        if (revealBusy || revealPassphrase.isEmpty()) return
        val pass = revealPassphrase
        val seq = revealSeq
        revealBusy = true
        revealResult = null
        revealError = ""
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.Default) { backend.extract(source.bytes, pass) }
                if (seq == revealSeq) {
                    if (result.ok) revealResult = result else revealError = errorMessage(result.error)
                }
            } catch (e: Throwable) {
                if (seq == revealSeq) revealError = describe(e)
            } finally {
                if (seq == revealSeq) revealBusy = false
            }
        }
    }

    private fun applyRevealImage(image: LoadedImage) {
        revealSeq++
        revealImage = image
        revealPassphrase = ""
        revealResult = null
        revealError = ""
        revealBusy = false
    }

    private fun clearHideResult() {
        hideResult = null
        hideError = ""
        savedPath = ""
    }

    private fun describe(e: Throwable): String = when (e) {
        is OutOfMemoryError -> "图片过大，内存不足。"
        else -> e.message ?: e.javaClass.simpleName
    }
}
