# NeuTTS Mini 1 安卓集成调研

## 官方提供的安卓能力

- 仓库 `neuphonic/neutts` 的 `runtime/` 是 C/C++ 引擎（`libneutts`），提供 C API（`neutts_voice_open` / 合成 / 流式 / 逐词时间戳）。
- 官方文档给出 Android 接入步骤：用 NDK 编译出 `neutts.aar`，复制 GGUF 模型与 `.mtv` 音色到 assets，Kotlin 通过 JNI 调用。
- 官方只提供库与示例，不提供现成的系统 TTS 引擎 App。
- NeuTTS Mini 1 模型文件（arm64 可直接用）：
  - `neutts-backbone-q8_0.gguf`（约 54 MB）
  - `neutts-decoder-q8_0.gguf`（约 24 MB）
  - `neutts-voice-encoder-q8_0.gguf`（约 49 MB，仅克隆新音色时需要）
  - `config.json`
- 支持语言含 `en` / `zh` 等 9 种；内置音色中英文各有若干；音色克隆 5~8 秒录音 + 转录文字，产出 `.mtv` 文件。
- 注意：模型为门控许可（NeuTTS Open License 1.1），下载需 HF 账号同意条款；APK 分发前需确认许可要求。

## 社区已有安卓项目

- `kingster/neutts-android`：系统 `TextToSpeechService` App，但面向 NeuTTS-Air / Nano，非 Mini 1；arm64、minSdk 28，首次启动下载模型。
- `americanumberoneaokgoodtimes/neutts-android-termux-unofficial`：Termux 里跑 Python/Gradio，不是系统引擎。
- 其余多为桌面或 Web 封装，不适用于安卓系统引擎。

## 本项目集成方案（待实施）

- 原生层新增 `neutts/`：直接引入官方 `runtime/` 的 C 源码（或预编译 `.so`），用 CMake + NDK 编译 `libneutts.so`；JNI 封装为 `native/neutts_bridge`（Rust 或 C 均可，倾向 C 直接调官方 API，减少一层）。
- 模型放置：APK assets 或首次启动下载到私有目录；建议 APK 内置（约 127 MB）或提供“一键下载”两种模式，默认内置以保证完全离线可用。
- 语种路由：Kotlin 服务层按 locale 分发；`ja` 走 chibi Rust 库，`zh`/`en` 走 NeuTTS。
- 空闲释放：NeuTTS 模型加载同样遵循懒加载 + 30 秒空闲释放 + `onUnbind` 立即释放。
- 中文/英文文本前端：NeuTTS 自带 phonemizer 与语言处理，直接传原文 + language 参数。

## 参考

- https://github.com/neuphonic/neutts （README 的 Android 章节）
- https://huggingface.co/neuphonic/neutts-mini-1
- https://github.com/kingster/neutts-android

## NeuTTS 音色来源调研（补充）

- 官方当前版本 NeuTTS Mini 1（2.1.0）共 20 个内置音色，覆盖 9 种语言；其中英文 2 个（arthur、nora），中文 3 个（wei、lin、jun）。
- 旧版 2.0 的音色仍可用：英文 amelia、oscar；中文 mei、hao；本项目已把这 4 个也加入内置列表，共 9 个中英文音色。
- 官方没有类似 NovelSpeaker-VoiceCatalog 的 NeuTTS 社区音色目录；第三方“NeuVoice”等模型包只是重新分发同一批官方内置 `.mtv` 音色。
- 真正的新音色来自用户自己克隆并通过 `.mtv` 导入；项目保留该导入入口，并在系统音色列表和设置页默认音色中显示。
