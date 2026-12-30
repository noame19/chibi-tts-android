# Settings playback

The settings screen lets a user choose the default speaker, preview voices, play a fixed sample, and play arbitrary typed text through the engine.

## Sub-features

- `playback-voice-preview` previews a voice from the default-speaker dialog.
- `playback-sample` plays the fixed Japanese sample with the current default voice.
- `playback-custom-text` opens a text dialog and plays typed text.
- `playback-status` shows initialization and playback status in the debug status line.

## How to get to it (user POV)

- Launch the app icon `chibi-tts` or open the engine settings from system TTS settings.
- On the main screen: `既定の話者`, `サンプルを再生`, `任意テキストを再生`.

## Driving it with control-tiny-tts

Preconditions:

- `control-tiny-tts.sh doctor` prints `drivable=yes`.
- The settings screen is reachable.

- **Launch.** Run `control-tiny-tts.sh launch`, then `control-tiny-tts.sh dump-ui artifacts/verify/settings-playback/ui-main.xml`. The dump contains `既定の話者`, `サンプルを再生`, `任意テキストを再生`.
- **Preview a voice.** Tap `既定の話者`, then in the dialog tap a voice entry (for example `mio`). The dialog title reads `既定の話者（タップで試聴）` and playback starts; capture `control-tiny-tts.sh screenshot artifacts/verify/settings-playback/voice-dialog.png`.
- **Play sample.** Tap `サンプルを再生`. Logcat shows synthesis; capture screenshot and `control-tiny-tts.sh logcat artifacts/verify/settings-playback/logcat.txt`.
- **Play custom text.** Tap `任意テキストを再生`, enter text into the dialog field, tap `再生`. The dialog closes and playback starts; logcat shows the utterance.
- **Proof.** Capture `control-tiny-tts.sh screenshot artifacts/verify/settings-playback/after-play.png` and `control-tiny-tts.sh meminfo artifacts/verify/settings-playback/meminfo.txt`.

## Gotchas

- The settings screen uses a local `TextToSpeech` client bound to the engine; the status line must read `準備完了 (24 kHz / int8)` before playback works.
- The arbitrary-text dialog is a system AlertDialog; the field is the focused EditText and the confirm button is labeled `再生`.
- Playback is audible output; for CI/headless proof rely on logcat and the visible status rather than audio capture.
