#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
DST="$ROOT_DIR/third_party/neutts-src"
COMMIT="dfd1c3c88297c190f69ca6b7f7b3431373a211fa"

if [ -f "$DST/.commit" ] && [ "$(cat "$DST/.commit")" = "$COMMIT" ] && [ -f "$DST/runtime/CMakeLists.txt" ]; then
  echo "neutts source ready ($COMMIT)"
  exit 0
fi

rm -rf "$DST"
mkdir -p "$DST"
git -C "$DST" init -q
git -C "$DST" remote add origin https://github.com/neuphonic/neutts.git
git -C "$DST" fetch -q --depth 1 origin "$COMMIT"
git -C "$DST" checkout -q FETCH_HEAD
echo "$COMMIT" > "$DST/.commit"
echo "neutts source fetched ($COMMIT)"
