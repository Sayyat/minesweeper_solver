#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
JAVA_HOME="${JAVA_HOME:-$HOME/.local/opt/jdk17}"
NDK_BIN="$SDK/ndk/26.3.11579264/toolchains/llvm/prebuilt/linux-x86_64/bin"

export ANDROID_HOME="$SDK"
export ANDROID_SDK_ROOT="$SDK"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDK_BIN/aarch64-linux-android30-clang"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384"
export CC_aarch64_linux_android="$NDK_BIN/aarch64-linux-android30-clang"
export AR_aarch64_linux_android="$NDK_BIN/llvm-ar"

cd "$ROOT"
echo "==> Building Rust JNI library (aarch64-linux-android)..."
cargo build -p minesweeper-android --release --target aarch64-linux-android

JNI_DIR="$ROOT/android/app/src/main/jniLibs/arm64-v8a"
mkdir -p "$JNI_DIR"
cp "$ROOT/target/aarch64-linux-android/release/libminesweeper_android.so" "$JNI_DIR/"

echo "==> Building Android Debug APK..."
"$ROOT/android/gradlew" -p "$ROOT/android" --no-daemon assembleDebug

mkdir -p "$ROOT/dist/android"
cp "$ROOT/android/app/build/outputs/apk/debug/app-debug.apk" "$ROOT/dist/android/MinesweeperBotAssistant.apk"
echo "==> Built: $ROOT/dist/android/MinesweeperBotAssistant.apk"
