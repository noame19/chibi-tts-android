---
name: verify-tiny-tts
description: Drive and verify tiny-tts-android (Android system TextToSpeechService engine, package jp.poi.chibitts) on a connected Android 12 arm64 device over adb — launch the settings screen, select the system TTS engine, trigger synthesis, and capture evidence.
---

# Verify tiny-tts-android

Surface: Android app. Primary surface is the system TTS engine (`jp.poi.chibitts` registered for `android.intent.action.TTS_SERVICE`); secondary surface is its settings screen (`jp.poi.chibitts/.SettingsActivity`). No web UI, no CLI.

## Launch

1. Build the APK in the cloud (this repo is built only on GitHub Actions):
   - Trigger workflow `build-apk` (`workflow_dispatch` on the fork) and download artifact `chibi-tts-android-apk`.
   - Or use any already-built `chibi-tts-android.apk` from that workflow.
2. Install on the connected device:
   - `scripts/verify/control-tiny-tts.sh install <path-to-apk>`
3. Make the engine the system default:
   - `scripts/verify/control-tiny-tts.sh set-engine`
   - This saves the original default engine to `artifacts/verify/_state/tts_default_synth.orig` for cleanup.
4. Open the settings screen:
   - `scripts/verify/control-tiny-tts.sh launch`
5. Ready means: `doctor` prints `drivable=yes` and the settings screen shows the engine status line `準備完了 (24 kHz / int8)` (wait for it; the first launch initializes the native library).

Teardown: `scripts/verify/control-tiny-tts.sh cleanup`.

Device requirement: `arm64-v8a` only. An x86_64 emulator cannot run this APK. Use a real Android 12 (API 31) arm64 device with adb authorized by the user, or an arm64 emulator. Only one device may be online, or set `ANDROID_SERIAL`.

## Doctor

Read-only check; run this first whenever anything looks off:

- `scripts/verify/control-tiny-tts.sh doctor`

It reports the serial, API level, installed package version, whether the TTS service is registered, and the current default engine. It exits non-zero when the device is missing, the app is not installed, or the service is not registered.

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
- A CI build workflow exists but has not been run yet; the first real build must be proven by downloading the artifact and running `doctor`.
