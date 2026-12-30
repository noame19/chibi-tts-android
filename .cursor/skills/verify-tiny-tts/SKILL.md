---
name: verify-tiny-tts
description: Drive and verify tiny-tts-android (Android system TextToSpeechService engine, package jp.poi.chibitts) on the local Waydroid x86_64 emulator (Android 13) or an authorized arm64 Android 12 phone over adb — launch the settings screen, select the system TTS engine, trigger synthesis, and capture evidence.
---

# Verify tiny-tts-android

Surface: Android app. Primary surface is the system TTS engine (`jp.poi.chibitts` registered for `android.intent.action.TTS_SERVICE`); secondary surface is its settings screen (`jp.poi.chibitts/.SettingsActivity`). No web UI, no CLI.

## Launch

The project builds two separate APKs (one ABI each, never combined):

- `tiny-tts-android-x86_64.apk` — for the local Waydroid emulator (x86_64, Android 13 / API 33). This is the only package verification downloads.
- `tiny-tts-android-arm64.apk` — for the user's real Android 12 (API 31) arm64 phone. Do not download or install it unless the user asks.

1. Get the emulator APK from the cloud build (`build-apk` workflow artifacts, name `tiny-tts-android-x86_64`). Do not build locally.
2. Connect the emulator over adb (Waydroid runs on 192.168.240.112:5555; accept the adb authorization dialog inside Waydroid, or place the host key at `~/.local/share/waydroid/data/misc/adb/adb_keys`):
   - `adb connect 192.168.240.112:5555`
   - `adb devices` shows the device as `device`.
3. Install on the emulator:
   - `scripts/verify/control-tiny-tts.sh install <path-to-x86_64.apk>`
4. Make the engine the system default:
   - `scripts/verify/control-tiny-tts.sh set-engine`
   - This saves the original default engine to `artifacts/verify/_state/tts_default_synth.orig` for cleanup.
5. Open the settings screen:
   - `scripts/verify/control-tiny-tts.sh launch`
6. Ready means: `doctor` prints `drivable=yes` and the settings screen shows the engine status line `準備完了 (24 kHz / int8)` (wait for it; the first launch initializes the native library).

Teardown: `scripts/verify/control-tiny-tts.sh cleanup`.

Device requirement: verification runs on the Waydroid emulator (x86_64, API 33). The real phone is arm64 API 31 and uses the separate arm64 package; only use it when the user authorizes adb on it. Only one device may be online, or set `ANDROID_SERIAL`. API 33 vs 31 is a known difference: record the API level in every artifact and do not claim phone-specific behavior from an emulator run.

## Doctor

Read-only check; run this first whenever anything looks off:

- `scripts/verify/control-tiny-tts.sh doctor`

It reports the serial, API level, installed package version, whether the TTS service is registered, and the current default engine. It exits non-zero when the device is missing, the app is not installed, or the service is not registered. A warning is expected when the emulator reports API 33 instead of the phone's API 31.

## Drive

All actions go through `scripts/verify/control-tiny-tts.sh` (wraps `adb`):

- Launch settings: `scripts/verify/control-tiny-tts.sh launch`
- Read screen structure: `scripts/verify/control-tiny-tts.sh dump-ui artifacts/verify/<feature>/ui.xml`
- Tap a labeled control: `scripts/verify/control-tiny-tts.sh tap "サンプルを再生"` (matches node text or content-desc containing the string)
- Set default engine: `scripts/verify/control-tiny-tts.sh set-engine`
- Capture screen: `scripts/verify/control-tiny-tts.sh screenshot artifacts/verify/<feature>/screen.png`
- Capture engine logs: `scripts/verify/control-tiny-tts.sh logcat artifacts/verify/<feature>/logcat.txt`
- Capture memory: `scripts/verify/control-tiny-tts.sh meminfo artifacts/verify/<feature>/meminfo.txt`
- Cleanup: `scripts/verify/control-tiny-tts.sh cleanup`

Prefer the visible labels in `features/*.md`; they are stable handles. Avoid raw `input tap` coordinates outside the helper.

## Evidence

- Put proof artifacts under `artifacts/verify/<feature-id>/` in the repo (gitignored, never deleted by cleanup).
- Proof standards:
  - Exercise the real user path: launch the settings screen or a system TTS client, tap the visible control, let synthesis run. Do not call native methods or test-only hooks.
  - Capture the action and the resulting state: UI dump/screenshot before and after, plus the engine logcat line showing the utterance started/finished.
  - Verify side effects: settings persisted (`adb shell settings get secure tts_default_synth`, SharedPreferences via the visible setting), audio actually played (audio focus / logcat), memory observed via `dumpsys meminfo`.
  - Report the feature ID, entry point, device serial and API level with every artifact.
  - If a path is unreachable (no device, model missing), report the attempted command and the unmet precondition; do not report it as verified.

## Cleanup

- Run `scripts/verify/control-tiny-tts.sh cleanup`: force-stops the app, restores the original default TTS engine, removes `_state/`.
- Never kill processes by name; the helper only touches the package `jp.poi.chibitts` and the engine setting it saved.
- Cleanup never deletes `artifacts/verify/`; proof survives teardown.

## Helpers

- `scripts/verify/control-tiny-tts.sh` — adb wrapper with `doctor`, `install`, `launch`, `set-engine`, `dump-ui`, `tap`, `screenshot`, `logcat`, `meminfo`, `cleanup`.
- `features/README.md` — index of mapped features and baseline preconditions.

## Current limitations

- The repo at this commit is the upstream chibi-tts-only app (Japanese); the multi-engine chibi + NeuTTS routing from `docs/specs/tiny-tts-android.md` is not implemented yet. Map and verify what exists now.
- The upstream app loads its model in the service's `onCreate`; do not claim idle release as verified until that behavior is implemented and observed.
- The CI build workflow and the two-ABI build script are prepared, but a build has not yet been proven end to end; the first real build must be proven by downloading the emulator artifact and running `doctor`.
- Verification evidence from the Waydroid emulator (Android 13 / API 33) does not prove behavior on the user's Android 12 phone (API 31); the phone package stays untested until the user authorizes adb on it.
