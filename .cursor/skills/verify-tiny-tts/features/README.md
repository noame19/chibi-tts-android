# tiny-tts-android verification map

This directory is the maintained source for verifying the user-facing behavior of tiny-tts-android (package `jp.poi.chibitts`). Read the index before driving the app, then use the matching feature file as the recipe.

## Baseline preconditions

- The local Waydroid emulator (x86_64, Android 13 / API 33) is online over adb (`adb connect 192.168.240.112:5555`), or `ANDROID_SERIAL` names it.
- The emulator package `tiny-tts-android-x86_64.apk` from the `build-apk` workflow is installed (`scripts/verify/control-tiny-tts.sh install <apk>`). Only this package is downloaded for verification; `tiny-tts-android-arm64.apk` is for the user's Android 12 phone and is not downloaded unless the user asks.
- `scripts/verify/control-tiny-tts.sh doctor` prints `drivable=yes`.
- Artifacts go under `artifacts/verify/<feature-id>/` and survive cleanup.
- Never drive a device that another run is using; one device per run.

## Driving conventions

- Start every recipe from the baseline state unless its preconditions say otherwise.
- Prefer visible Japanese labels over coordinates; tap through `control-tiny-tts.sh tap "<label>"`.
- Treat every command as literal. Keep quoted labels unchanged.
- Capture the action and the resulting state: UI dump before/after, screenshot, engine logcat, meminfo.
- Report an unreachable path with the attempted command and the unmet precondition; never call it verified through a different path.

## Proof and skip reporting

- UI proof includes a UI dump or screenshot showing the app and the resulting state.
- Synthesis proof includes the visible status line or dialog state plus the `ChibiTtsService` logcat lines.
- Setting-change proof includes a second view of the stored value (reopen the dialog or `adb shell settings get secure tts_default_synth`).
- Record feature ID, entry point, device serial and API level with every artifact.
- Do not report a skipped entry point as verified through another path.

## Feature entry contract

Each feature file starts with an H1 title and one paragraph describing the user-visible behavior. It then uses exactly four H2 sections in this order.

1. `Sub-features` lists short IDs with one line for each behavior.
2. `How to get to it (user POV)` lists every user entry point.
3. `Driving it with control-tiny-tts` starts with `Preconditions:` and uses labeled bullets that pair each user action with an exact command and observable result.
4. `Gotchas` lists traps that can waste or invalidate a verification run.

## Features

- [System TTS engine](./system-tts-engine.md) covers engine registration, default engine selection, system TTS synthesis, speed/pitch and stop.
- [Settings playback](./settings-playback.md) covers default voice preview, sample playback and arbitrary text playback.
- [Custom dictionary](./custom-dictionary.md) covers TSV import from file or clipboard and clearing.
- [Voice models](./voice-models.md) covers GGUF import, added-model management and the GitHub voice catalog.
- [Tuning controls](./tuning-controls.md) covers pitch range, pauses, gain and reset.

## Known gaps

- The multi-engine routing (chibi-tts for Japanese, NeuTTS Mini 1 for Chinese/English) and idle model release described in `docs/specs/tiny-tts-android.md` are not implemented in this commit.
- The upstream app loads its model when the service is created; do not claim idle release as verified.
- The emulator run is Android 13 (API 33); the user's phone is Android 12 (API 31). Emulator evidence does not prove API 31 behavior; record the API level in every artifact.
- The emulator needs the x86_64 package; the phone needs the arm64 package. Do not install the arm64 package on the emulator.
