# Voice models

The app can add community chibi-tts GGUF voice models from a file, manage the added models, and browse/download voices from a GitHub-hosted catalog.

## Sub-features

- `models-add-gguf` imports a community GGUF model through the system file picker.
- `models-manage` lists added models, selects their speaker, and deletes them.
- `models-catalog` browses the GitHub voice catalog with search, gender filter, preview, and download.

## How to get to it (user POV)

- Open the app settings screen, section `音声モデル (.gguf)`.
- Use `音声モデルを追加 (.gguf)`, `追加済みモデルの管理`, or `音声カタログからダウンロード`.

## Driving it with control-tiny-tts

Preconditions:

- `control-tiny-tts.sh doctor` prints `drivable=yes`.
- The settings screen is reachable.
- For the catalog path, the device has network access.

- **Open model section.** Run `control-tiny-tts.sh launch`, then `control-tiny-tts.sh dump-ui artifacts/verify/voice-models/ui-main.xml`. The dump contains `音声モデル (.gguf)`, `音声モデルを追加 (.gguf)`, `追加済みモデルの管理`, `音声カタログからダウンロード`.
- **Add GGUF.** Push a community `.gguf` to the device, tap `音声モデルを追加 (.gguf)`, pick the file. A toast or list entry reports the added model.
- **Manage models.** Tap `追加済みモデルの管理`. The screen title reads `追加済みモデル`; added models appear under `取り込み済みモデル`. Selecting a model opens `… の使用話者`.
- **Catalog.** Tap `音声カタログからダウンロード`. The screen title reads `音声カタログ (GitHub)`; entries load with search and gender filter controls. Downloading an entry adds it to the added models.
- **Proof.** Capture `control-tiny-tts.sh screenshot artifacts/verify/voice-models/models.png` and `control-tiny-tts.sh dump-ui artifacts/verify/voice-models/ui-models.xml`.

## Gotchas

- GGUF import requires a real community model file; do not fabricate one for proof.
- The catalog needs network access and is the only online path in the app; offline verification should skip it and report the precondition.
- Models are stored in app-private storage; deleting the model removes it from the voice list.
