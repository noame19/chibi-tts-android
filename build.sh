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
    TARGET_FLAGS="-C target-cpu=cortex-a53"
    ;;
  x86_64)
    RUST_TARGET="x86_64-linux-android"
    LINKER="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/x86_64-linux-android28-clang"
    ABI_DIR="x86_64"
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

rm -rf "$BUILD"
mkdir -p "$BUILD/classes" "$BUILD/dex" "$BUILD/gen" "$BUILD/assets/models/lexibit" "$BUILD/lib/$ABI_DIR"

echo "[1/5] Building libchibitts.so ($RUST_TARGET)..."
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

echo "[2/5] Compiling resources (aapt2)..."
"$BT/aapt2" compile --dir "$ROOT_DIR/android/res" -o "$BUILD/res.zip"
"$BT/aapt2" link \
  -I "$AJAR" \
  --manifest "$ROOT_DIR/android/AndroidManifest.xml" \
  -A "$BUILD/assets" \
  -0 .gguf -0 .tsv -0 .lyx -0 .lbq \
  --java "$BUILD/gen" \
  -o "$BUILD/base.apk" \
  "$BUILD/res.zip"

echo "[3/5] Compiling Java & DEX (javac + d8)..."
find "$ROOT_DIR/android/src" "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
javac -source 11 -target 11 -classpath "$AJAR" -d "$BUILD/classes" @"$BUILD/sources.txt"
find "$BUILD/classes" -name '*.class' > "$BUILD/classes.txt"
"$BT/d8" --min-api 28 --lib "$AJAR" --output "$BUILD/dex" @"$BUILD/classes.txt"

echo "[4/5] Packaging & aligning APK..."
python3 - "$BUILD/base.apk" "$BUILD/dex/classes.dex" "$BUILD/lib/$ABI_DIR/libchibitts.so" "$ABI_DIR" <<'PY'
import sys, zipfile
apk_path, dex_path, so_path, abi_dir = sys.argv[1:5]
with zipfile.ZipFile(apk_path, "a") as zf:
    zf.write(dex_path, "classes.dex", compress_type=zipfile.ZIP_DEFLATED)
    zf.write(so_path, f"lib/{abi_dir}/libchibitts.so", compress_type=zipfile.ZIP_STORED)
PY

"$BT/zipalign" -f -p 4 "$BUILD/base.apk" "$BUILD/aligned.apk"

echo "[5/5] Signing APK..."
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
