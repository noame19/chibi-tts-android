# tiny-tts-android verification map

This directory is the maintained source for verifying the user-facing behavior of tiny-tts-android (package `jp.poi.chibitts`). Read the index before driving the app, then use the matching feature file as the recipe.

## Baseline preconditions

- An arm64 Android 12 (API 31) device with adb authorized by the user is online, or `ANDROID_SERIAL` names it.
- `chibi-tts-android.apk` from the `build-apk` workflow is installed (`scripts/verify/control-tiny-tts.sh install <apk>`).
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
- x86_64 emulators cannot run the APK; only arm64 devices/emulators.
