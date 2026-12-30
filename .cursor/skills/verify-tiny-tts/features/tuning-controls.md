# Tuning controls

The settings screen exposes voice tuning options: pitch range, sentence pause, comma pause, gain, and a reset to defaults.

## Sub-features

- `tuning-pitch-range` selects the pitch range value.
- `tuning-sentence-pause` selects the pause between sentences in milliseconds.
- `tuning-comma-pause` selects the pause at commas in milliseconds.
- `tuning-gain` selects the output gain.
- `tuning-reset` restores all tuning parameters to defaults.

## How to get to it (user POV)

- Open the app settings screen, section `音質・間`.
- Use `抑揚 (pitch_range)`, `文間ポーズ`, `読点ポーズ`, `音量ゲイン`, or `音質パラメータを既定に戻す`.

## Driving it with control-tiny-tts

Preconditions:

- `control-tiny-tts.sh doctor` prints `drivable=yes`.
- The settings screen is reachable.

- **Open tuning section.** Run `control-tiny-tts.sh launch`, then `control-tiny-tts.sh dump-ui artifacts/verify/tuning-controls/ui-main.xml`. The dump contains `音質・間` and the four tuning labels.
- **Change a value.** Tap `音量ゲイン`, pick a value in the dialog. The preference summary updates to the chosen value.
- **Verify persistence.** Reopen the same dialog. The previously chosen value is selected.
- **Reset.** Tap `音質パラメータを既定に戻す`. The summaries return to the default values (`pitch_range` 1.00, sentence pause 167 ms, comma pause 50 ms, gain 1.00x).
- **Proof.** Capture `control-tiny-tts.sh screenshot artifacts/verify/tuning-controls/tuning.png` and `control-tiny-tts.sh dump-ui artifacts/verify/tuning-controls/ui-after.xml`.

## Gotchas

- Values are applied immediately to the service; a running utterance may use the old value until the next utterance.
- The reset also resets parameters the user did not touch; verify against the default summaries.
