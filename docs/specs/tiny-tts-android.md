# tiny-tts-android 规格说明

> 状态：待确认（测试接缝见“测试决策”一节）
> 来源：基于当前仓库与调研文档整理（`docs/research/android-tts-engine.md`、`docs/research/neutts-android.md`）

## Problem Statement

用户手上是一台 Android 12 手机，希望在系统层拥有完全离线、免费、可控的语音合成能力：

- 系统自带的 TTS 引擎无法选择我们本机已验证好用的两个模型：日语用 chibi-tts（4.5M 参数、24kHz、音色 mio / yamato 及社区追加音色），中英文用 NeuTTS Mini 1（37M 参数、9 语种、内置 20 音色、支持声音克隆）。
- 普通独立 App 只能自己发声，其他应用（地图、阅读器、无障碍、导航等）无法共用。
- 现有社区实现 `niratama/chibi-tts-android` 只支持日语 chibi-tts，且引擎模型在服务创建时就常驻加载，空闲时也占 CPU 与内存；也没有中文/英文能力，没有云端构建流程。
- 用户本机不想安装 Android SDK / NDK / Rust / JDK 等开发环境，也不希望本机环境被污染。
- 需要一个按文本语种自动选择引擎的系统 TTS 引擎 App：日语走 chibi-tts，中文/英文走 NeuTTS Mini 1；不用的时候不占用任何推理资源。

## Solution

把 `niratama/chibi-tts-android` fork 为 `tiny-tts-android`，改造成一个多引擎系统 TTS 引擎 App：

- 一个 App 注册为系统 `TextToSpeechService`，在系统“文本转语音”设置里可选为首选引擎，所有应用无需改代码即可使用。
- 服务层按请求 locale 路由：`ja` → chibi-tts，`zh` / `en` → NeuTTS Mini 1；`onGetVoices` 同时列出两套引擎的音色。
- 两套原生推理库均延迟加载，合成完成 30 秒空闲后自动释放模型内存，所有客户端解绑（`onUnbind`）时立即释放；引擎运行在独立进程，空闲释放后系统可回收整个进程。
- Android 层迁移到 Kotlin + 原生 View（不使用 Jetpack Compose），构建使用 Gradle；编译全部在 GitHub Actions 云端完成，产出可安装 APK。
- 设置页提供：默认音色、两引擎开关、模型管理、试听、自定义词典导入；保留上游的社区音色目录与 GGUF 导入能力。
- 所有推理完全离线；除模型下载/音色目录外不联网。

## User Stories

1. 作为 Android 12 用户，我希望安装 App 后它出现在系统“文本转语音 → 首选引擎”列表里，这样我不用改任何第三方应用就能全局使用。
2. 作为 Android 12 用户，我希望把 tiny-tts-android 设为默认引擎后，地图、阅读器、无障碍等所有应用自动用我的引擎朗读。
3. 作为日语使用者，我希望日语文本由 chibi-tts 合成，这样发音和音高更自然。
4. 作为中文使用者，我希望中文文本由 NeuTTS Mini 1 合成，这样无需额外日语词典也能读中文。
5. 作为英文使用者，我希望英文文本由 NeuTTS Mini 1 合成，这样英文朗读可用。
6. 作为用户，我希望同一台手机上同时存在日语、中文、英文音色，系统设置里按语言分组显示。
7. 作为用户，我希望在系统 TTS 设置里能调节语速与音高，并实时作用到两个引擎上。
8. 作为用户，我希望在任意应用里点“停止朗读”时当前合成能立即停止并释放音频回调。
9. 作为用户，我希望不使用语音合成时引擎不加载任何模型、不占 CPU、内存回落到基线。
10. 作为用户，我希望所有客户端断开后引擎立即释放原生内存，系统可随时回收引擎进程。
11. 作为用户，我希望长时间不用后（默认 30 秒）引擎自动卸载模型，下次使用时再自动加载。
12. 作为用户，我希望合成响应快：首个音频块在可接受时间内返回，长句按句流式输出。
13. 作为用户，我希望在设置页试听两个引擎的音色，并选择默认音色。
14. 作为用户，我希望在设置页单独开关日语引擎或中英文引擎，以减少占用或排障。
15. 作为用户，我希望在设置页查看模型加载状态与空闲释放状态，确认空闲时确实已释放。
16. 作为用户，我希望可以导入社区 chibi-tts GGUF 音色并在系统音色列表中显示。
17. 作为用户，我希望可以导入自定义读音词典，修正人名与生僻词读音。
18. 作为用户，我希望从 GitHub 音色目录下载音色（需联网）后离线使用。
19. 作为用户，我希望 App 不收集任何数据、不上报遥测、不常驻通知栏。
20. 作为用户，我希望 APK 由 GitHub Actions 云端构建产出，我不需要在本机安装 Android SDK/NDK/Rust。
21. 作为用户，我希望安装包支持 Android 9 及以上（含我的 Android 12），arm64 设备可直接安装。
22. 作为用户，我希望在 Android 12 上设置首选引擎、切换音色、重启后设置保持生效。
23. 作为用户，我希望合成失败（模型缺失、语言不支持、内存不足）时得到明确错误，而不是静默无声。
24. 作为用户，我希望引擎在被系统杀死进程后，下次请求能自动重新初始化并继续工作。
25. 作为用户，我希望 App 提供系统要求的“检查语音数据”和“获取示例文本”能力，使系统设置页显示正常。
26. 作为用户，我希望不使用中英文时可以不加载 NeuTTS 模型，节省内存与存储空间。
27. 作为用户，我希望设置页保持轻量、启动快、不引入 Compose 等额外依赖。
28. 作为开发者，我希望核心路由与生命周期逻辑可单测，不依赖真机与真实模型。
29. 作为开发者，我希望原生库的 JNI 接口有明确的生命周期与释放语义，避免内存泄漏。
30. 作为开发者，我希望构建与发布流程可重复：CI 一条命令出 APK，模型下载有校验。

## Implementation Decisions

### 模块划分

- **Android 层（Kotlin，Gradle 构建）**
  - 系统 TTS 服务：继承 `TextToSpeechService`，实现语言查询、音色列表、合成、停止。
  - 引擎路由：按 locale 选择后端（`ja` → chibi，`zh`/`en` → NeuTTS，其他语言按 NeuTTS 支持情况回退或报不支持）。
  - 引擎生命周期管理：懒加载、空闲超时释放、解绑释放、低内存释放、独立进程。
  - 设置与模型管理：SharedPreferences 保存配置；模型文件目录管理；音色目录与 GGUF 导入（沿用上游实现并扩展）。
  - 设置界面：原生 View/XML，不做 Compose。
- **原生层**
  - `chibi-tts`：沿用上游 Rust + JNI（`libchibitts.so`），保留 LexiBit-Yomi 与 chibi-yomi 两种读音引擎。
  - `neutts`：引入官方 C 运行时（`libneutts`）经 NDK/CMake 编译，提供 JNI 桥接；支持 en/zh、内置音色与 `.mtv` 音色。
- **构建与发布**
  - Gradle 构建 APK；GitHub Actions 负责下载模型（带 SHA-256 校验）、编译 Rust/C、打包 APK 并上传产物。
  - 需要 HF token 的模型下载通过仓库 Secret 提供；CI 中不写入任何密钥。

### 关键接口

- **后端契约（TtsBackend）**：每个后端提供
  - `supportedLocales()` / `voices()`：静态元数据，不触发加载
  - `prepare(locale)`：只记录语言，可空实现
  - `synthesize(request, callback)`：同步执行，通过回调输出 16-bit PCM 与采样率
  - `stop()`：中断当前合成
  - `release()`：释放全部原生内存与线程
  - `isLoaded()` / `idleSince()`：状态查询
- **路由器**：输入 `(language, country, variant)` 与请求文本，输出后端选择；不持有原生资源。
- **生命周期状态机**：`Unloaded → Loading → Ready → Idle → Releasing → Unloaded`；事件：首次合成请求、合成结束、空闲超时、`onUnbind`、`onTrimMemory`、进程回收。所有原生资源只在 `Loading` 创建、在 `Releasing` 释放。
- **服务生命周期约束**：`onCreate`、`onBind`、`onIsLanguageAvailable`、`onLoadLanguage`、`onGetVoices` 禁止加载模型；首次 `onSynthesizeText` 才加载；`onUnbind` 立即释放。
- **音色命名**：chibi 音色沿用 `ja-jp-chibi-<voice>`；NeuTTS 音色按 `en-*` / `zh-*` 命名并映射到内置/克隆音色；系统音色列表同时包含两者。
- **模型管理**：模型文件不入库；内置模型放 APK assets 或首次下载到私有目录；支持 SAF 导入 GGUF 与 `.mtv`。
- **独立进程**：服务声明 `android:process=":engine"`，设置页在默认进程；服务不常驻通知、不前台、不持 WakeLock。

## Testing Decisions

- **测试原则**：只测外部行为与契约，不测内部实现细节；不依赖真实模型、真机与网络。
- **最高测试接缝（建议）**：在 `TtsBackend` 契约 + 服务生命周期状态机这一层测试；路由与生命周期是纯 Kotlin 逻辑，可用假后端（FakeBackend）与假时钟驱动。
- **测试模块**：
  - 路由器：locale → 后端映射（ja/zh/en/其他/缺省）。
  - 生命周期状态机：懒加载、30 秒空闲释放、`onUnbind` 立即释放、`onTrimMemory` 释放、新请求取消释放、进程重启后重新初始化。
  - 服务行为：`onGetVoices` 不触发加载、`onSynthesizeText` 输出 PCM 回调、`onStop` 中断、错误回调。
  - 原生桥接：可做 JVM 侧接口测试；真机冒烟测试作为手动/可选 CI 步骤。
- **先例**：仓库当前没有现成自动化测试；本规格将引入 Gradle 单元测试（JUnit）作为首个测试基础设施。
- **需要确认的接缝**：以上“后端契约 + 生命周期状态机”为唯一主接缝；如你希望把测试提升到服务 API 层（通过 Robolectric/仪器测试驱动 `TextToSpeechService`），请告知。

## Out of Scope

- 第一版不做 App 内声音克隆 UI（NeuTTS 的 `.mtv` 克隆文件可通过文件导入使用；设备端克隆留待后续）。
- 不做 Jetpack Compose 界面。
- 不支持 32 位 ARM 与 x86 模拟器（仅 `arm64-v8a`）。
- 不做 iOS、桌面端。
- 不做 Play Store 上架与签名发布流程（先用 debug/测试签名 APK）。
- 不做在线云 TTS、不做流式网络播放、不做多引擎并行合成。
- 不处理 NeuTTS 日语支持（用户明确不要日语词典）。
- 不做语音识别（chibi-asr）与 LLM（chibi-llm）。

## Further Notes

- NeuTTS Mini 1 模型为门控许可（NeuTTS Open License 1.1），CI 下载需要仓库 Secret 中的 HF token，且需先在模型页同意条款；分发 APK 前需确认许可义务。
- 上游 `niratama/chibi-tts-android` 使用 `build.sh` + javac + aapt2 + d8，无 Gradle；迁移 Kotlin + Gradle 时需保留其音色目录、自定义词典与 GGUF 导入能力。
- 模型体积：chibi 约 17MB（int8）或 11MB（int4）；NeuTTS Mini 1 约 127MB（含克隆编码器 49MB，可做成可选下载）。
- 空闲资源验证方法：`adb shell dumpsys meminfo <包名>:engine` 与 `ps -o RSS`，对比空闲/合成中/释放后的内存与 CPU。
- 本规格先以文档形式保存在仓库 `docs/specs/`；尚未配置 issue tracker 与 triage 标签，如需发布到 issue tracker 请先运行 `/setup-matt-pocock-skills`。
