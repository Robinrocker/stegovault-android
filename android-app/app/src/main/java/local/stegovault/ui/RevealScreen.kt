package local.stegovault.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import local.stegovault.MainViewModel
import local.stegovault.util.formatBytes
import local.stegovault.util.formatDecimal

@Composable
fun RevealScreen(vm: MainViewModel) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.pickRevealImage(uri)
    }
    val image = vm.revealImage

    VaultCard("隐写图 CONTAINER", Amethyst) {
        if (image != null) {
            ImagePreview(image.preview)
            Text(image.label, color = TextDim, fontSize = 12.sp, maxLines = 1)
            StatRow("分辨率", "${image.info.width} × ${image.info.height}")
            if (image.info.hasStegoHeader) {
                Badge("检测到 STGV 隐写容器", Emerald)
                StatRow("密文包大小", formatBytes(image.info.embeddedBytes))
            } else {
                Badge("未检测到 STGV 隐写头", Amber)
            }
        } else {
            Text("选择一张隐写 PNG，或先在「加密藏入」页生成。", color = TextDim)
        }
        OutlinedButton(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("选择隐写 PNG")
        }
    }

    PassphraseField(vm.revealPassphrase, vm::updateRevealPassphrase, !vm.revealBusy)
    PrimaryButton(
        text = "解密提取",
        busy = vm.revealBusy,
        enabled = image != null && image.info.hasStegoHeader && vm.revealPassphrase.isNotEmpty(),
        color = Amethyst,
        onClick = vm::reveal,
    )
    if (vm.revealError.isNotEmpty()) {
        VaultCard("✕ 无法解密", Amber) { Text(vm.revealError, color = Amber) }
    }
    vm.revealResult?.let { result ->
        VaultCard("✓ 认证通过 · 已还原") {
            SelectionContainer { Text(result.secretText, color = TextMain, fontSize = 16.sp) }
            StatRow("耗时", "${formatDecimal(result.elapsedMs, 1)} ms")
            StatRow("密文包", formatBytes(result.payloadBytes))
            StatRow("隐写深度", "${result.bitsPerChannel}-bit")
            OutlinedButton(onClick = { copySensitive(context, result.secretText) }, modifier = Modifier.fillMaxWidth()) {
                Text("一键复制")
            }
        }
    }
}

private fun copySensitive(context: Context, text: String) {
    val clip = ClipData.newPlainText("StegoVault", text)
    // 提示系统不要在剪贴板预览中明文显示（Android 13+ 生效）。
    clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
}
