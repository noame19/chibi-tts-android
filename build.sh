#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
ABI="${1:-arm64}"
SDK="${ANDROID_HOME:-$HOME/tools/android-sdk}"
NDK="${ANDROID_NDK_HOME:-$HOME/tools/android-ndk-r27}"
BT="$SDK/build-tools/34.0.0"
AJAR="$SDK/platforms/android-34/android.jar"
CARGO="${CARGO:-$HOME/.cargo/bin/cargo}"
BUILD="$ROOT_DIR/.build"
OUT="$ROOT_DIR/tiny-tts-android-$ABI.apk"
KEYSTORE="$ROOT_DIR/debug.keystore"
case "$ABI" in
  arm64)
    RUST_TARGET="aarch64-linux-android"
    LINKER="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android28-clang"
    ABI_DIR="arm64-v8a"
    NEUTTS_ABI="arm64-v8a"
    NEUTTS_TRIPLE="aarch64-linux-android"
    ICU_TARGET="android-arm64"
    TARGET_FLAGS="-C target-cpu=cortex-a53"
    ;;
  x86_64)
    RUST_TARGET="x86_64-linux-android"
    LINKER="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android28-clang"
    ABI_DIR="x86_64"
    NEUTTS_ABI="x86_64"
    NEUTTS_TRIPLE="x86_64-linux-android"
    ICU_TARGET="android-x86_64"
    TARGET_FLAGS="-C target-cpu=x86-64"
    ;;
  *)
    echo "usage: $0 [arm64|x86_64]" >&2
    exit 2
    ;;
esac

for f in \
  chibi-tts-int8.gguf \
  chibi-yomi-int8.gguf \
  words.tsv \
  lexibit/dictionary.lyx \
  lexibit/lexibit-yomi-fast.lbq \
  lexibit/NOTICE.txt; do
  if [ ! -s "$ROOT_DIR/models/$f" ]; then
    echo "missing models/$f — run ./fetch-models.sh" >&2
    exit 1
  fi
done

NEUTTS_SRC="$ROOT_DIR/third_party/neutts-src/runtime"
if [ ! -f "$NEUTTS_SRC/CMakeLists.txt" ]; then
  echo "missing third_party/neutts-src — run ./fetch-neutts-src.sh" >&2
  exit 1
fi

rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen" "$BUILD/assets/models/lexibit" "$BUILD/assets/neutts/voices" "$BUILD/lib/$ABI_DIR"

echo "[1/6] Building libchibitts.so ($RUST_TARGET)..."
(cd "$ROOT_DIR" && \
  CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$LINKER" \
  CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$LINKER" \
  RUSTFLAGS="$TARGET_FLAGS" \
  "$CARGO" build --release -p chibi-tts-jni --features lexibit --target "$RUST_TARGET")

cp "$ROOT_DIR/models/chibi-tts-int8.gguf" "$BUILD/assets/models/"
cp "$ROOT_DIR/models/chibi-yomi-int8.gguf" "$BUILD/assets/models/"
cp "$ROOT_DIR/models/words.tsv" "$BUILD/assets/models/"
cp "$ROOT_DIR/models/lexibit/dictionary.lyx" "$BUILD/assets/models/lexibit/"
cp "$ROOT_DIR/models/lexibit/lexibit-yomi-fast.lbq" "$BUILD/assets/models/lexibit/"
cp "$ROOT_DIR/models/lexibit/NOTICE.txt" "$BUILD/assets/models/lexibit/"
cp "$ROOT_DIR/target/$RUST_TARGET/release/libchibitts.so" "$BUILD/lib/$ABI_DIR/"

echo "[2/6] Building libneutts.so ($NEUTTS_ABI)..."
NEUTTS_WORK="$ROOT_DIR/.build-neutts/$ABI"
ICU_WORK_DIR="$ROOT_DIR/.build-neutts/icu"
mkdir -p "$NEUTTS_WORK"
export ANDROID_NDK="$NDK"
export ANDROID_API=28
export ICU_WORK_DIR
if [ ! -f "$ICU_WORK_DIR/${ICU_TARGET}-trimmed/lib/libicuuc.a" ]; then
  "$NEUTTS_SRC/src/runtime/text/icu/build_icu.sh" --target "$ICU_TARGET"
fi
cmake -S "$NEUTTS_SRC" -B "$NEUTTS_WORK" \
  -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI="$NEUTTS_ABI" -DANDROID_PLATFORM=28 \
  -DCMAKE_BUILD_TYPE=Release \
  -DNORMALISER_ICU_PREFIX="$ICU_WORK_DIR/${ICU_TARGET}-trimmed" \
  -DNEUTTS_SHARED=ON -DNEUTTS_CLI=OFF -DNEUTTS_JAPANESE=OFF \
  -DNEUTTS_CHINESE=ON -DNEUTTS_TESTS=OFF \
  -DNEUTTS_TELEMETRY_DEFAULT=-1 \
  -DGGML_CPU_KLEIDIAI=OFF
cmake --build "$NEUTTS_WORK" --target neutts -j "$(nproc)"
cp "$NEUTTS_WORK/libneutts.so" "$BUILD/lib/$ABI_DIR/libneutts.so"
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$BUILD/lib/$ABI_DIR/libneutts.so"
ls -lh "$BUILD/lib/$ABI_DIR/libneutts.so"
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" -d "$BUILD/lib/$ABI_DIR/libneutts.so" | grep NEEDED || true
cp -R "$NEUTTS_WORK/neutts-data" "$BUILD/assets/neutts-data"
for v in arthur nora amelia oscar wei lin jun mei hao; do
  cp "$ROOT_DIR/third_party/neutts-src/neutts/voices/$v.mtv" "$BUILD/assets/neutts/voices/$v.mtv"
done
"$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/${NEUTTS_TRIPLE}28-clang" \
  -shared -fPIC -O2 -std=c11 \
  -I"$NEUTTS_SRC/include" -L"$NEUTTS_WORK" -Wl,-rpath,'$ORIGIN' \
  -lneutts -llog \
  -o "$BUILD/lib/$ABI_DIR/libneutts_jni.so" \
  "$ROOT_DIR/neutts/jni/neutts_jni.c"
mkdir -p "$BUILD/assets/neutts-licenses"
cp "$ROOT_DIR/third_party/neutts-src/runtime/LICENSE" "$BUILD/assets/neutts-licenses/"
cp "$ROOT_DIR/third_party/neutts-src/runtime/THIRD_PARTY_NOTICES.md" "$BUILD/assets/neutts-licenses/"
cp -R "$ROOT_DIR/third_party/neutts-src/runtime/licenses" "$BUILD/assets/neutts-licenses/"

echo "[3/6] Compiling resources (aapt2)..."
"$BT/aapt2" compile --dir "$ROOT_DIR/android/res" -o "$BUILD/res.zip"
"$BT/aapt2" link \
  -I "$AJAR" \
  --manifest "$ROOT_DIR/android/AndroidManifest.xml" \
  -A "$BUILD/assets" \
  -0 .gguf -0 .tsv -0 .lyx -0 .lbq -0 .mtv \
  --java "$BUILD/gen" \
  -o "$BUILD/base.apk" \
  "$BUILD/res.zip"

echo "[4/6] Compiling Java & DEX (javac + d8)..."
find "$ROOT_DIR/android/src" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -source 11 -target 11 -classpath "$AJAR" -d "$BUILD/classes" @"$BUILD/sources.txt"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$BT/d8" --min-api 28 --lib "$AJAR" --output "$BUILD/dex" @"$BUILD/classes.txt"

echo "[5/6] Packaging & aligning APK..."
python3 - "$BUILD/base.apk" "$BUILD/dex/classes.dex" "$BUILD/lib/$ABI_DIR" "$ABI_DIR" <<'PY'
import os, sys, zipfile
apk_path, dex_path, lib_dir, abi_dir = sys.argv[1:5]
with zipfile.ZipFile(apk_path, "a") as zf:
    zf.write(dex_path, "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
    for name in sorted(os.listdir(lib_dir)):
        if name.endswith(".so"):
            zf.write(os.path.join(lib_dir, name), f"lib/{abi_dir}/{name}", compress_type=zipfile.ZIP_STORED)
PY

"$BT/zipalign" -f -p 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

echo "[6/6] Signing APK..."
if [ ! -f "$KEYSTORE" ]; then
  keytool -genkeypair -v -keystore "$KEYSTORE" -storepass android -keypass android \
    -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
rm -f "$OUT.idsig"
"$BT/apksigner" sign --v4-signing-enabled false --ks "$KEYSTORE" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" "$BUILD/aligned.apk"

ls -lh "$OUT"
echo "Done: $OUT"
