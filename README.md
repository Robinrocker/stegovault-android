# StegoVault

[![CI](https://github.com/Robinrocker/stegovault-android/actions/workflows/ci.yml/badge.svg)](https://github.com/Robinrocker/stegovault-android/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/Robinrocker/stegovault-android)](https://github.com/Robinrocker/stegovault-android/releases/latest)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)

> Offline PNG steganography encrypted vault using Argon2id, ChaCha20-Poly1305 (SHA-256 image AAD) & RGB LSB embedding
>
> 离线 PNG 图片加密隐写保险箱（Argon2id + ChaCha20-Poly1305 + SHA-256 图像 AAD + 无损 RGB LSB 隐写）

## Screenshot / 真机实拍

<p align="center">
  <img src="docs/screenshot.png" alt="StegoVault Screenshot" width="320" />
</p>

## Highlights / 核心特性

- **Authenticated Encryption**: Argon2id KDF + ChaCha20-Poly1305 AEAD with SHA-256 image digest as AAD (detects wrong password or any pixel tampering).
- **Lossless RGB LSB Container**: 1-bit (PSNR > 51 dB, invisible to human eye) or 2-bit depth; exports lossless PNG directly to gallery.
- **Zero Permissions Needed**: Works out-of-the-box with built-in test canvas or system photo picker.
- **Ultra-light R8 Release**: Only **3.33 MB** (`arm64-v8a`).

## Download / 下载安装

Download the signed, R8-minified `arm64-v8a` APK directly from **[Releases](https://github.com/Robinrocker/stegovault-android/releases/latest)** (Android 10+ / API 29+).

## Architecture / 架构说明

- `rust-core/` — Pure Rust computation/DSP/crypto engine compiled to `arm64-v8a` JNI library (`libstegovault_core.so`) with host unit tests (`cargo test`).
- `android-app/` — Native Android Jetpack Compose + Material 3 UI with automatic Demo Mode fallback when the native `.so` is absent.
- `CONTRACT.md` — Shared JNI method signatures and binary/JSON data layout.
- `scripts/` — Cross-compilation helper script for `aarch64-linux-android`.

## Build from Source / 从源码构建

```bash
# 1. Test Rust core
cd rust-core && cargo test

# 2. Cross-compile arm64-v8a .so (requires Android NDK & aarch64-linux-android target)
rustup target add aarch64-linux-android
cargo ndk -t arm64-v8a -o ../android-app/app/src/main/jniLibs build --release

# 3. Build Android APK
cd ../android-app
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

## License

MIT License — see [LICENSE](LICENSE).