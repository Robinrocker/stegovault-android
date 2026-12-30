#requires -Version 7.0
[CmdletBinding()]
param([string]$Ndk = '$env:ANDROID_NDK_HOME')
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path -LiteralPath "$PSScriptRoot/../rust-core").Path
$bin = "$Ndk/toolchains/llvm/prebuilt/windows-x86_64/bin"
$target = 'aarch64-linux-android'
$linker = "$bin/aarch64-linux-android29-clang.cmd"
if (!(Test-Path -LiteralPath $linker)) { throw "Missing $linker" }
$oldHome = $env:CARGO_HOME
$oldLinker = $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER
try {
    $env:CARGO_HOME = "$root/target/cargo-home"
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $linker
    cargo build --manifest-path "$root/Cargo.toml" --target-dir "$root/target" --locked --release --target $target
    if ($LASTEXITCODE) { throw 'Android build failed' }
    $so = "$root/target/$target/release/libstegovault_core.so"
    $exports = & "$bin/llvm-nm.exe" -D --defined-only $so
    if ($LASTEXITCODE) { throw 'Cannot inspect exports' }
    foreach ($method in 'inspectCarrier','embedSecret','extractSecret','compareFidelity') {
        $symbol = $exports -cmatch " T Java_local_stegovault_nativebridge_StegoVaultNative_$method$"
        if (!$symbol) { throw "Missing JNI export $method" }
        $symbol
    }
    $dist = New-Item -ItemType Directory -Force -Path "$root/dist/arm64-v8a"
    $file = Copy-Item -LiteralPath $so -Destination $dist.FullName -PassThru
    if ((Get-FileHash $file.FullName).Hash -ne (Get-FileHash $so).Hash) { throw 'Copy mismatch' }
    $file | Select-Object FullName,Length | Format-List
} finally {
    $env:CARGO_HOME = $oldHome
    $env:CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER = $oldLinker
}

