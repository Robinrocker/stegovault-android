# StegoVault

Offline PNG steganography encrypted vault using Argon2id, ChaCha20-Poly1305 (with SHA-256 image AAD), and lossless RGB LSB embedding powered by Rust and Jetpack Compose.

## Architecture

- **ust-core/** — Pure Rust computation/DSP/crypto engine compiled to rm64-v8a (cdylib via JNI) with host unit tests (cargo test).
- **ndroid-app/** — Native Android Jetpack Compose + Material 3 UI with graceful Demo Mode fallback when the native .so is absent.
- **CONTRACT.md** — Exact JNI bridge signatures and binary/JSON data layout shared between Rust and Kotlin.
- **scripts/** — Cross-compilation helper script for arch64-linux-android.

## Quick Start

### 1. Build & Test Rust Core

`ash
cd rust-core
cargo test
`

### 2. Cross-Compile for Android (rm64-v8a)

Make sure arch64-linux-android target and Android NDK (ANDROID_NDK_HOME) are installed:

`ash
rustup target add aarch64-linux-android
`

Then run the build script in scripts/ (Windows PowerShell) or build with cargo-ndk:

`ash
cargo ndk -t arm64-v8a -o ../android-app/app/src/main/jniLibs build --release
`

### 3. Build Android APK

Create ndroid-app/local.properties pointing to your Android SDK (sdk.dir=...), then run:

`ash
cd android-app
./gradlew :app:testDebugUnitTest :app:assembleDebug
`

## License

MIT License — see [LICENSE](LICENSE).