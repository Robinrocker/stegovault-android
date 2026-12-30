package local.stegovault.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import local.stegovault.HideResult
import local.stegovault.MainViewModel
import local.stegovault.util.formatBytes
import local.stegovault.util.formatDecimal

@Composable
fun HideScreen(vm: MainViewModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) vm.pickCarrier(uri)
    }
    val carrier = vm.carrier
    val secretBytes = remember(vm.secret) { vm.secret.toByteArray(Charsets.UTF_8).size.toLong() }
    val overflow = carrier != null && secretBytes > carrier.info.maxPayloadBytes

    VaultCard("载体图 CARRIER") {
        if (carrier != null) {
            ImagePreview(carrier.preview)
            Text(carrier.label, color = TextDim, fontSize = 12.sp, maxLines = 1)
            StatRow("分辨率", "${carrier.info.width} × ${carrier.info.height}")
            StatRow("最大可藏", formatBytes(carrier.info.maxPayloadBytes), Emerald)
        } else {
            Text("正在准备载体图…", color = TextDim)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch("image/*") }, enabled = !vm.hideBusy) { Text("选相册图片") }
            OutlinedButton(onClick = vm::resetCanvas, enabled = !vm.hideBusy) { Text("重置内置画布") }
        }
    }

    VaultCard("机密内容 SECRET", Amethyst) {
        OutlinedTextField(
            value = vm.secret,
            onValueChange = vm::updateSecret,
            enabled = !vm.hideBusy,
            label = { Text("秘密文本（支持中英文 / Emoji）") },
            minLines = 3,
            maxLines = 8,
            isError = overflow,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            "${formatBytes(secretBytes)} (UTF-8)" + if (overflow) " · 超出容量" else "",
            color = if (overflow) Amber else TextDim,
            fontSize = 12.sp,
        )
        PassphraseField(vm.hidePassphrase, vm::updateHidePassphrase, !vm.hideBusy)
        Text("口令无法找回；建议使用较长且不重复使用的口令。", color = TextDim, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = vm.bits == 1,
                onClick = { vm.updateBits(1) },
                enabled = !vm.hideBusy,
                label = { Text("1-bit 极高隐蔽") },
            )
            FilterChip(
                selected = vm.bits == 2,
                onClick = { vm.updateBits(2) },
                enabled = !vm.hideBusy,
                label = { Text("2-bit 双倍容量") },
            )
        }
    }

    PrimaryButton(
        text = "加密并写入 PNG",
        busy = vm.hideBusy,
        enabled = carrier != null && vm.secret.isNotEmpty() && vm.hidePassphrase.isNotEmpty() && !overflow,
        onClick = vm::embed,
    )
    if (vm.hideError.isNotEmpty()) Text(vm.hideError, color = Amber)
    vm.hideResult?.let { ResultCard(vm, it) }
}

@Composable
private fun ResultCard(vm: MainViewModel, result: HideResult) {
    VaultCard(if (result.verified) "✓ 写入完成 · 回读验证通过" else "写入完成 · 回读验证失败") {
        if (!result.verified) Text("回读内容与原文不一致，请勿使用这张图。", color = Amber)
        StatRow("文件大小", formatBytes(result.png.size.toLong()))
        val f = result.fidelity
        if (f.ok) {
            StatRow("PSNR", "${formatDecimal(f.psnrDb)} dB", Emerald)
            StatRow("最大单通道差值", "±${f.maxChannelDiff}", Emerald)
            StatRow("已改通道占比", "${formatDecimal(f.modifiedChannelsPct, 3)} %")
        } else {
            Text("保真度指标计算失败。", color = Amber, fontSize = 13.sp)
        }
        if (result.verified) StatRow("回读解密耗时", "${formatDecimal(result.verifyMs, 1)} ms")
        PrimaryButton(
            text = "保存到相册 (PNG)",
            busy = vm.saving,
            enabled = result.verified && vm.savedPath.isEmpty(),
            onClick = vm::save,
        )
        if (vm.savedPath.isNotEmpty()) Text("已保存：${vm.savedPath}", color = Emerald, fontSize = 13.sp)
        Text(
            "发送给他人时务必选「原图」或以「文件」方式发送。微信等的普通压缩会破坏 LSB，内容将永久无法提取。",
            color = Amber,
            fontSize = 12.sp,
        )
        OutlinedButton(onClick = { vm.tab = 1 }, modifier = Modifier.fillMaxWidth()) { Text("送去解密验真 →") }
    }
}
