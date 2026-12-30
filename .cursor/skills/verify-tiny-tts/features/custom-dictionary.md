# Custom dictionary

The settings screen lets a user override readings for proper nouns and abbreviations by importing a TSV dictionary from a file or the clipboard, and clear it again.

## Sub-features

- `dict-import-file` imports a UTF-8 TSV (`word<TAB>reading` or comma) through the system file picker.
- `dict-import-clipboard` imports the same format from the clipboard.
- `dict-clear` removes the custom dictionary.

## How to get to it (user POV)

- Open the app settings screen, section `カスタム辞書`.
- Use `ファイルから取り込み (TSV)`, `クリップボードから取り込み`, or `カスタム辞書をクリア`.

## Driving it with control-tiny-tts

Preconditions:

- `control-tiny-tts.sh doctor` prints `drivable=yes`.
- The settings screen is reachable.

- **Open dictionary section.** Run `control-tiny-tts.sh launch`, then `control-tiny-tts.sh dump-ui artifacts/verify/custom-dictionary/ui-main.xml`. The dump contains `カスタム辞書`, `ファイルから取り込み (TSV)`, `クリップボードから取り込み`, `カスタム辞書をクリア`.
- **Import from clipboard.** Put `深津\tフカ'ツ` on the device clipboard (`adb shell input` cannot set the clipboard directly; use `adb shell am broadcast` only if a helper is installed, otherwise skip and use the file path). Tap `クリップボードから取り込み`. A toast reports the imported word count and the preference summary updates.
- **Import from file.** Push a UTF-8 TSV to the device, tap `ファイルから取り込み (TSV)`, pick the file in the system picker. A toast reports the imported count.
- **Clear.** Tap `カスタム辞書をクリア`. A toast reads `カスタム辞書をクリアしました` and the summary returns to empty.
- **Proof.** Capture `control-tiny-tts.sh screenshot artifacts/verify/custom-dictionary/after-import.png` and `control-tiny-tts.sh dump-ui artifacts/verify/custom-dictionary/ui-after.xml`.

## Gotchas

- The file picker is a separate system activity; `uiautomator dump` shows the picker, not the app, until the file is chosen.
- Clipboard import requires text in the device clipboard; adb has no direct clipboard command on Android 12 without a helper app.
- TSV lines starting with `#` are comments; readings for the chibi-yomi engine use katakana with an accent mark.
