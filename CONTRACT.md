# 07_StegoVault 接口契约（Rust 加密隐写引擎 ↔ Kotlin/Compose 暗黑保险箱前端）

本项目是「手机软件 Rust 重写实验」第 7 站：**PNG 图片加密隐写保险箱（StegoVault）**，使用 Argon2id + ChaCha20-Poly1305 加密私密文字/备忘录，并无损隐写到普通图片像素的最低有效位（LSB），输出视觉完全无差别的标准 PNG 文件。

## 目录分工
- 后端（Codex / Rust）：`rust-core/`（纯 Rust `argon2` + `chacha20poly1305` + `png`/`image` 解码编码 + LSB 隐写/提取 + 容量/PSNR 计算 + JNI 导出 `libstegovault_core.so`）
- 前端（Claude / Android Compose）：`android-app/`（Jetpack Compose 暗黑特工/密码学保险箱 UI + 选图/生成测试画布 + 加密藏入导出相册 + 选图解密还原 + JNI 桥接）

## 包名与 JNI 桥接类
- Android 包名：`local.stegovault`
- Native 桥接单例：`local.stegovault.nativebridge.StegoVaultNative`
- 加载库名：`System.loadLibrary("stegovault_core")`

## 隐写容器二进制格式（纯 Rust 内部统一规范）
1. 明文载荷：UTF-8 文本字节（支持中英文/Emoji）。
2. 密码学封装（带随机 16 字节 salt + 随机 12 字节 nonce）：
   - `Argon2id` 密钥派生（移动端友好安全参数：`m_cost = 16384 KiB (16MB), t_cost = 2, p_cost = 1`，手机端耗时 ~80–150ms，既抗暴力破解又不卡界面）。
   - `ChaCha20-Poly1305` AEAD 认证加密（错误密码或篡改图片 100% 校验失败，绝不吐乱码）。
3. 嵌入式头部（明文写入前几个像素 LSB，用于快速识别是否为 StegoVault 载体）：
   - Magic 4 字节：`b"STGV"`
   - Version 1 字节：`0x01`
   - Flags 1 字节：`bitsPerChannel`（1 或 2，默认 1 bit/通道，每 RGB 像素藏 3 bit，PSNR > 51 dB 肉眼完全不可分辨）
   - PayloadLen 4 字节大端 u32（后续密文包总字节数 = 16B salt + 12B nonce + ciphertext + 16B tag）
   - 后续全部字节按 RGB 三通道 LSB（MSB-first）依次写入，保留 Alpha 通道不变。

## JNI 方法签名（双方严格对齐）

```kotlin
package local.stegovault.nativebridge

object StegoVaultNative {
    /**
     * 检查载体图片（支持 JPEG/PNG/WebP 字节）的尺寸与最大可隐写字节容量，并探测是否已包含 StegoVault 隐写头。
     * @param imageBytes 图片完整字节
     * @param bitsPerChannel 每 RGB 通道使用位数（1 或 2，默认 1）
     * @return JSON 字符串（永不抛异常）：
     * {
     *   "ok": true,
     *   "width": 1200,
     *   "height": 900,
     *   "maxPayloadBytes": 404940,
     *   "hasStegoHeader": false,
     *   "headerVersion": 0,
     *   "embeddedBytes": 0,
     *   "error": ""
     * }
     */
    external fun inspectCarrier(imageBytes: ByteArray, bitsPerChannel: Int): String

    /**
     * 将 secretText 用 passphrase 加密后隐写进 carrierImageBytes（自动解码 JPEG/PNG/WebP 为 RGBA8），
     * 输出携带隐写数据的无损 PNG 字节流。
     * @param carrierImageBytes 载体图片字节
     * @param secretText 待隐藏的私密文本（UTF-8）
     * @param passphrase 加密口令（非空）
     * @param bitsPerChannel 1 或 2（默认 1）
     * @return 无损 PNG 字节数组；失败（如容量不足/图损坏/口令为空）返回空 ByteArray(0)
     */
    external fun embedSecret(
        carrierImageBytes: ByteArray,
        secretText: String,
        passphrase: String,
        bitsPerChannel: Int
    ): ByteArray

    /**
     * 从含隐写的 PNG 字节流中提取并解密秘密文本。
     * @return JSON 字符串：
     * {
     *   "ok": true,
     *   "secretText": "秘密内容...",
     *   "payloadBytes": 24,
     *   "bitsPerChannel": 1,
     *   "elapsedMs": 112.5,
     *   "error": ""
     * }
     * 常见 error: "NO_STEGO_HEADER" | "WRONG_PASSPHRASE_OR_CORRUPTED" | "INVALID_IMAGE"
     */
    external fun extractSecret(stegoPngBytes: ByteArray, passphrase: String): String

    /**
     * 计算原图与隐写 PNG 之间的视觉保真度指标（PSNR dB、最大单像素差值、修改字节占比）。
     * @return JSON 字符串：
     * {
     *   "ok": true,
     *   "psnrDb": 54.82,
     *   "maxChannelDiff": 1,
     *   "modifiedChannelsPct": 4.2
     * }
     */
    external fun compareFidelity(originalBytes: ByteArray, stegoPngBytes: ByteArray): String
}
```

## 约束与验收标准
1. 纯离线运行，零网络请求；所有错误口令、非 PNG、截断文件、容量超限均安全返回错误 JSON 或空数组，绝不 panic。
2. `rust-core` 通过 `cargo test`（生成测试图 → 加密隐写中英文秘密 → 验证 `inspectCarrier` 检出隐写头 → 正确口令 100% 还原 → 错误口令返回 `WRONG_PASSPHRASE_OR_CORRUPTED` → `compareFidelity` PSNR > 50 dB），并使用本机 NDK `$ANDROID_NDK_HOME` 编出 `rust-core/dist/arm64-v8a/libstegovault_core.so`。
3. `android-app` 从 `../rust-core/dist/arm64-v8a/` 直接加载 `.so`，缺库时降级显示 `Demo Mode`，有库显示 `Native Crypto`；开屏自带一张高颜值内建暗色渐变几何载体图，用户不选相册也能立刻一键体验「加密隐写 → PSNR 54dB 校验 → 口令解密还原」全流程，同时也支持从相册选任意照片并无损保存到 `Pictures/StegoVault/`（必须保存为 `.png`，绝不二次 JPEG 压缩破坏 LSB！）。
4. 宿主机编译目标：`minSdk = 29`，`targetSdk = 35`，`arm64-v8a`，安装至Android arm64 真机实测。
