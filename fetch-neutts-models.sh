#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")" && pwd)"
DST="$ROOT_DIR/models/neutts"
REV="63e0677cc343cc022d7ed74c61530c768868de39"
TOKEN="${HF_TOKEN:-}"
if [ -z "$TOKEN" ] && [ -f "$HOME/.cache/huggingface/token" ]; then
  TOKEN="$(cat "$HOME/.cache/huggingface/token")"
fi
mkdir -p "$DST"

dl() {
  local name="$1" sha="$2"
  local path="$DST/$name"
  if [ -s "$path" ] && [ "$(sha256sum "$path" | awk '{print $1}')" = "$sha" ]; then
    echo "have $name (sha256 ok)"
    return
  fi
  echo "fetch $name"
  if [ -n "$TOKEN" ]; then
    curl -fsSL -H @<(printf 'Authorization: Bearer %s\n' "$TOKEN") -o "$path.tmp" \
      "https://huggingface.co/neuphonic/neutts-mini-1/resolve/$REV/$name"
  else
    curl -fsSL -o "$path.tmp" \
      "https://huggingface.co/neuphonic/neutts-mini-1/resolve/$REV/$name"
  fi
  local got
  got="$(sha256sum "$path.tmp" | awk '{print $1}')"
  if [ "$got" != "$sha" ]; then
    rm -f "$path.tmp"
    echo "sha256 mismatch for $name: got $got want $sha" >&2
    exit 1
  fi
  mv "$path.tmp" "$path"
}

dl neutts-backbone-q8_0.gguf 03385d49ed39ff33cb560cb996b4d687c2bd504d9f9cc4bc1e829ee6deb7c119
dl neutts-decoder-q8_0.gguf 3d08dd4dc9ba827b15aa14dc6e3f84bf5fee78d72f4e70ceb204090025bdc72d
echo "neutts models ready: $(du -sh "$DST" | cut -f1) in $DST"
