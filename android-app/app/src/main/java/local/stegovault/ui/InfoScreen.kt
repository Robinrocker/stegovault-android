package local.stegovault.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp

@Composable
fun InfoScreen(isNative: Boolean) {
    if (!isNative) {
        Section(
            "当前为 Demo Mode", Amber,
            "未加载到 Rust 引擎。现在使用 Kotlin 演示实现（PBKDF2 + AES-GCM），仅供体验流程；" +
                "生成的图片与正式版不互通，请勿用于真实机密。下面描述的是正式版引擎。",
        )
    }
    Section(
        "① Argon2id 密钥派生", Amethyst,
        "口令与每次随机生成的 16 字节 salt 一起，经 Argon2id（16 MB 内存、2 轮）派生密钥。" +
            "内存硬特性让批量猜口令的代价更高，但弱口令仍然可能被猜中。",
    )
    Section(
        "② ChaCha20-Poly1305 认证加密", Amethyst,
        "使用随机 12 字节 nonce 加密，并附 16 字节认证标签。口令错误或密文被改动时直接认证失败，不会输出乱码。",
    )
    Section(
        "③ RGB LSB 隐写", Emerald,
        "密文写进每个像素 R、G、B 的最低 1 位（或 2 位），Alpha 通道不变。输出为无损 PNG。",
    )
    Section(
        "为什么肉眼看不出来", Emerald,
        "1-bit 模式下每个通道最多变化 ±1（满分 255）。即使写满容量，PSNR 也约 51 dB，内容越短数值越高，" +
            "远超人眼可分辨的范围。2-bit 模式最多变化 ±3，写满时约 44 dB，容量翻倍但隐蔽性略低。",
    )
    Section(
        "不要经普通压缩发送", Amber,
        "微信、朋友圈及多数社交平台会把图片重新压缩（常转为 JPEG），最低位全部被改写，内容永久丢失。" +
            "请以「文件」方式发送（最稳妥）或勾选「原图」，收到后先在「解密提取」页确认能检出隐写头。截图、裁剪、缩放、滤镜同样会破坏。",
    )
    Section(
        "安全边界", Amber,
        "加密保护的是内容，不保证隐藏“藏了东西”这件事：图片开头有明文的 STGV 标识，专业隐写分析也能发现 LSB 改动。" +
            "本应用不联网、不申请任何权限。",
    )
}

@Composable
private fun Section(title: String, accent: Color, body: String) {
    VaultCard(title, accent) {
        Text(body, color = TextMain, fontSize = 14.sp, lineHeight = 21.sp)
    }
}
