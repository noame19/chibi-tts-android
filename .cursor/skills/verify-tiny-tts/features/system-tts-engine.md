# System TTS engine

The app registers as an Android system `TextToSpeechService`, appears in the system text-to-speech settings as a preferred engine, and speaks Japanese text on behalf of any app using the standard `TextToSpeech` API.

## Sub-features

- `tts-register` registers `jp.poi.chibitts` for `android.intent.action.TTS_SERVICE` and exposes the settings activity.
- `tts-select` lets the user pick the engine as the system default.
- `tts-voices` lists the `ja-jp-chibi-*` voices to the system.
- `tts-synthesize` synthesizes Japanese text and reports audio through the standard callback.
- `tts-speed-pitch` honors the system `SpeechRate` and `Pitch` settings.
- `tts-stop` stops an in-progress utterance.
- `tts-check-data` answers `CHECK_TTS_DATA` and `GET_SAMPLE_TEXT`.

## How to get to it (user POV)

- Open Android Settings → System → Languages & input → Text-to-speech output and choose `chibi-tts` as preferred engine.
- Open any app that uses system TTS (or the app's own settings screen "Android の TTS 設定") and play text.
- Trigger the engine check through the system TTS settings page.

## Driving it with control-tiny-tts

Preconditions:

- `control-tiny-tts.sh doctor` prints `drivable=yes`.
- The engine is installed and the settings screen shows `準備完了 (24 kHz / int8)`.

- **Engine registered.** Run `control-tiny-tts.sh doctor`. Output shows `tts_service_registered=1` and the package version.
- **Select engine.** Run `control-tiny-tts.sh set-engine`, then `adb shell settings get secure tts_default_synth`. The value is `jp.poi.chibitts`.
- **Open system TTS settings from the app.** Launch settings (`control-tiny-tts.sh launch`), tap `Android の TTS 設定`. The system text-to-speech settings screen opens.
- **Speak from the settings screen.** Launch settings, tap `サンプルを再生`. Logcat (`control-tiny-tts.sh logcat artifacts/verify/system-tts-engine/logcat.txt`) shows synthesis; capture a screenshot during playback.
- **Check voice data.** Run `adb shell am start -W -a android.speech.tts.engine.CHECK_TTS_DATA -n jp.poi.chibitts/.CheckVoiceData`. The activity finishes with result code `CHECK_VOICE_DATA_PASS` and lists `jpn-JPN`.
- **Get sample text.** Run `adb shell am start -W -a android.speech.tts.engine.GET_SAMPLE_TEXT -n jp.poi.chibitts/.GetSampleText`. The activity finishes with `RESULT_OK`.
- **Proof.** Save `control-tiny-tts.sh screenshot artifacts/verify/system-tts-engine/engine-settings.png` and `control-tiny-tts.sh meminfo artifacts/verify/system-tts-engine/meminfo.txt`.

## Gotchas

- `set-engine` writes a secure setting; cleanup restores the saved original engine.
- The first synthesis after install initializes the native library and takes longer; wait for `準備完了` before judging latency.
- `am start` for `CHECK_TTS_DATA` does not print the result extras; verify registration through `doctor` and the settings screen instead.
- Install the x86_64 package on the Waydroid emulator and the arm64 package on the phone; the wrong ABI fails at native library load.
