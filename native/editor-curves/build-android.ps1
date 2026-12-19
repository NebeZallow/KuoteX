param([string]$Ndk = $env:ANDROID_NDK_HOME)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
if (!$Ndk) { $Ndk = Join-Path $root '.gradle/android-ndk-r27d' }
$tools = (Resolve-Path (Join-Path $Ndk 'toolchains/llvm/prebuilt/windows-x86_64/bin')).Path
$targets = @{
    'arm64-v8a' = 'aarch64-linux-android'
    'x86_64' = 'x86_64-linux-android'
    'armeabi-v7a' = 'armv7-linux-androideabi'
    'x86' = 'i686-linux-android'
}
Push-Location $PSScriptRoot
try {
    foreach ($abi in $targets.Keys) {
        $target = $targets[$abi]
        $clang = $target.Replace('armv7-', 'armv7a-')
        $linker = Join-Path $tools "$($clang)24-clang.cmd"
        if (!(Test-Path -LiteralPath $linker)) { throw "Missing $linker" }
        $key = "CARGO_TARGET_$($target.Replace('-', '_').ToUpperInvariant())_LINKER"
        $old = [Environment]::GetEnvironmentVariable($key)
        try {
            [Environment]::SetEnvironmentVariable($key, $linker)
            cargo rustc --locked --release --lib --target $target -- -C link-arg=-Wl,-z,max-page-size=16384
            if ($LASTEXITCODE) { throw "Build failed for $abi" }
        } finally {
            [Environment]::SetEnvironmentVariable($key, $old)
        }
        $dest = Join-Path $root ".gradle/editor-jni/$abi"
        New-Item -ItemType Directory -Force -Path $dest | Out-Null
        Copy-Item -LiteralPath "target/$target/release/libkuotex_curves.so" -Destination $dest
    }
} finally {
    Pop-Location
}
