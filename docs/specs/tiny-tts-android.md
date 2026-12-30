# tiny-tts-android 规格说明

> 状态：待确认（测试接缝与待定选项见文末）
> 性质：本规格只写“要什么”和“怎么证明做到了”；凡能靠实验定论的技术选择，一律先做原型实测再定，不在这里拍脑袋。

## Problem Statement

用户手上是一台 Android 12 手机，希望在系统层拥有完全离线、免费、可控的语音合成能力：

- 系统自带的 TTS 引擎无法选择本机已验证好用的两个模型：日语用 chibi-tts（4.5M 参数、24kHz、音色 mio / yamato 及社区追加音色），中英文用 NeuTTS Mini 1（37M 参数、内置 20 音色、支持声音克隆）。
- 普通独立 App 只能自己发声，其他应用（地图、阅读器、无障碍、导航等）无法共用。
- 现有社区实现 `niratama/chibi-tts-android` 只支持日语 chibi-tts，模型在服务创建时就常驻加载，空闲也占 CPU 与内存；没有中英文能力，也没有云端构建流程。
- 用户本机不想安装 Android SDK / NDK / Rust / JDK，不希望本机环境被污染。
- 需要一个按文本语种自动选择引擎的系统 TTS 引擎 App：日语走 chibi-tts，中文/英文走 NeuTTS Mini 1；不用时不占用任何推理资源。

## Solution

把 `niratama/chibi-tts-android` fork 为 `tiny-tts-android`，改造成多引擎系统 TTS 引擎 App：

- 注册为系统 `TextToSpeechService`，在系统“文本转语音 → 首选引擎”里可选，所有应用无需改代码即可使用。
- 按请求 locale 路由：`ja` → chibi-tts，`zh` / `en` → NeuTTS Mini 1；`onGetVoices` 同时列出两套引擎的音色。
- 引擎模型按需加载，空闲后释放；所有客户端解绑时立即释放；具体实现方式由实验决定（见“待验证假设”）。
- Android 层与构建方式由实验决定（见“待验证假设”），编译全部在 GitHub Actions 完成，产出可安装 APK。
- 设置页提供：默认音色、两引擎开关、模型管理、试听、自定义词典导入；保留上游的社区音色目录与 GGUF 导入能力。
- 所有推理完全离线；除模型下载/音色目录外不联网。

## 原始材料与证据来源

本规格不采信二手总结，所有关键结论必须回到以下原始材料核对，并在仓库留下可复现的记录：

- **AOSP 源码**：`TextToSpeechService.java`、`TextToSpeech.java`、`TtsEngines`、system_server 侧 TTS 绑定逻辑（何时 bind / unbind / 杀进程、`onGetVoices` 调用频率）。
- **设备现场数据**：logcat 事件序列、`dumpsys activity services`、`dumpsys meminfo`、`/proc/<pid>/status`、Perfetto trace、`simpleperf`、`strace`、`lsof`，以及系统设置 TTS 页面行为。
- **模型与代码原件**：chibi-tts / chibi-yomi GGUF 文件与体积；NeuTTS 官方 `runtime/` C 源码、`neutts` 包内 `libneutts.so`；上游 `build.sh` 与 JNI 代码；GitHub Actions runner 实际环境。
- **许可原文**：NeuTTS Open License 1.1 原文、HF 门控条款。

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
11. 作为用户，我希望长时间不用后引擎自动卸载模型，下次使用时再自动加载。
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
24. 作为用户，我希望引擎被系统杀死进程后，下次请求能自动重新初始化并继续工作。
25. 作为用户，我希望 App 提供系统要求的“检查语音数据”和“获取示例文本”能力，使系统设置页显示正常。
26. 作为用户，我希望不使用中英文时可以不加载 NeuTTS 模型，节省内存与存储空间。
27. 作为用户，我希望设置页保持轻量、启动快。
28. 作为开发者，我希望核心路由与生命周期逻辑可单测，不依赖真机与真实模型。
29. 作为开发者，我希望原生库的 JNI 接口有明确的生命周期与释放语义，避免内存泄漏。
30. 作为开发者，我希望构建与发布流程可重复：CI 一条命令出 APK，模型下载有校验。

## 已定决策（产品要求，不需要实验）

- **系统引擎形态**：继承 `TextToSpeechService`，声明 `TTS_SERVICE` intent-filter 与 `meta-data android.speech.tts`，并提供 `CHECK_TTS_DATA`、`GET_SAMPLE_TEXT` 两个约定 Activity。
- **语种路由**：`ja` → chibi-tts；`zh` / `en` → NeuTTS Mini 1；其他语言按 NeuTTS 实际支持情况处理。
- **轻量查询**：`onCreate`、`onBind`、`onIsLanguageAvailable`、`onLoadLanguage`、`onGetVoices` 禁止加载模型，只返回静态元数据。
- **懒加载与释放**：首次 `onSynthesizeText` 才加载对应后端；合成结束后进入空闲；`onUnbind` 时立即释放；低内存时释放；进程可被系统回收后自动重建。
- **离线**：推理不联网；不收集数据、不上报遥测、不常驻通知栏、不持 WakeLock。
- **平台**：仅 `arm64-v8a`，`minSdk 28`，`targetSdk 34`。
- **云端构建**：本机不装 Android SDK / NDK / Rust / JDK；模型不入库；CI 下载模型需校验（SHA-256）；HF 门控模型用仓库 Secret 提供 token。
- **原生接口语义**：每个原生后端的加载、合成、停止、释放都有明确对应关系，释放必须真正归还内存与线程。
- **后端契约（测试接缝）**：每个后端提供静态 `supportedLocales()` / `voices()`、只记录语言的 `prepare(locale)`、同步的 `synthesize(request, callback)`（输出 16-bit PCM 与采样率）、`stop()`、`release()`、`isLoaded()` / `idleSince()`。

## 待验证假设（必须先用最小原型实测，再定方案）

每条都要求：做法、实测数字、结论、推荐选项与依据，记录在 `docs/research/` 下。

1. **系统绑定行为**
   - 做法：在 Android 12 真机或 API 31 模拟器上装一个最小 `TextToSpeechService`，用 logcat 记录 `onBind` / `onUnbind` / `onCreate` / `onDestroy` / `onGetVoices`，用 `dumpsys activity services` 核对；分别测试无客户端、客户端 `shutdown()`、TalkBack/系统设置打开等场景。
   - 要回答：无客户端时系统是否解绑、`onUnbind` 是否被调用、进程能否被回收、`onGetVoices` 调用多频繁。
2. **空闲释放是否真的归还内存**
   - 做法：在最小服务里加载任一真实模型，合成一次，对比三种做法的 RSS 曲线（`dumpsys meminfo` / `/proc/<pid>/status`）：直接释放、`dlclose` + `malloc_trim`、独立进程 `:engine` 被系统回收。
   - 要回答：哪种做法能让 RSS 回到基线、各需多长时间、是否有残留线程。
3. **两个引擎的实测性能**
   - 做法：原型或现有 Python/CLI 在目标 arm64 设备上测 chibi-tts 与 NeuTTS Mini 1 的模型加载时间、首字延迟、RTF、RSS 峰值。
   - 要回答：int8 还是 int4、模型常驻还是按需加载、是否可接受。
4. **NeuTTS 官方 C 运行时能否在 NDK 下编译**
   - 做法：在 CI 里用 NDK/CMake 交叉编译官方 `runtime/` 为 `arm64-v8a` 的 `libneutts.so`，记录是否成功、产物大小、依赖项、是否需要额外第三方库。
   - 要回答：直接编官方 C 代码是否可行，还是要退回自写 JNI/封装。
5. **构建方式**
   - 做法：对比上游 `build.sh`（无 Gradle、javac + aapt2 + d8）与 Kotlin + Gradle 方案：迁移成本、CI 稳定性、产物大小、是否便于加单元测试。
   - 要回答：用哪套构建；Android 层是否迁 Kotlin。
6. **模型分发方式**
   - 做法：对比模型内置 APK assets 与首次下载到私有目录：APK 体积、首次启动耗时、离线可用性、升级/重装行为。
   - 要回答：哪些模型内置、哪些按需下载。
7. **界面框架**
   - 做法：用原生 View 做一个设置页原型，记录构建依赖数量、APK 体积增量、编译时间；如对比 Compose，同样记录。
   - 要回答：是否值得引入 Compose（默认怀疑态度，需数据支持）。

## 待你决定的产品选项（实验无法定论）

1. 默认音色：chibi 用 mio 还是 yamato；NeuTTS 中文/英文各用哪个内置音色。
2. 空闲释放超时时长：10 秒 / 30 秒 / 60 秒 / 不自动释放。
3. 首版是否支持设备端声音克隆（NeuTTS 的 `.mtv` 克隆文件是否只做导入）。
4. 是否把 NeuTTS 模型（约 127MB）内置进 APK，还是首次启动下载（含是否把 49MB 克隆编码器做成可选下载）。
5. 默认是否启用两个引擎，还是默认只启用日语。
6. 设置页是否需要显示实时内存/加载状态（调试信息）。

## Testing Decisions

- **原则**：只测外部行为与契约，不测内部实现细节；单元测试不依赖真机、真实模型与网络。
- **主测试接缝**：`TtsBackend` 契约 + 生命周期状态机。用假后端（FakeBackend）与假时钟驱动，覆盖：
  - 路由器：locale → 后端映射（ja / zh / en / 其他 / 缺省）。
  - 生命周期：懒加载、空闲超时释放、`onUnbind` 立即释放、`onTrimMemory` 释放、新请求取消释放、进程重启后重新初始化。
  - 服务行为：`onGetVoices` 不触发加载、`onSynthesizeText` 输出 PCM 回调、`onStop` 中断、错误回调。
- **证据型验证（比单元测试更重要）**：
  - 真机/模拟器实测数据：空闲、合成中、释放后三态 RSS 与 CPU；首字延迟、RTF；APK 体积。
  - logcat 事件序列：绑定、解绑、加载、释放顺序正确，空闲时无推理线程与 CPU 占用。
  - 系统“首选引擎”里可见可选，第三方应用（TalkBack、阅读器、地图）实际出声。
  - CI 从零编出可安装 APK；真机冒烟测试按需手动执行（需用户授权 adb）。
- **先例**：仓库当前没有自动化测试；本规格引入 Gradle 单元测试（JUnit）作为首个测试基础设施。
- **需要确认**：是否接受以“后端契约 + 生命周期状态机”为唯一主接缝；若要提升到服务 API 层（Robolectric/仪器测试直接驱动 `TextToSpeechService`），请告知。

## Out of Scope

- 第一版不做 App 内声音克隆 UI（`.mtv` 克隆文件可通过文件导入）。
- 不支持 32 位 ARM 与 x86 模拟器（仅 `arm64-v8a`）。
- 不做 iOS、桌面端。
- 不做 Play Store 上架与正式签名发布流程（先用 debug/测试签名 APK）。
- 不做在线云 TTS、不做流式网络播放、不做多引擎并行合成。
- 不处理 NeuTTS 日语支持（用户明确不要日语词典）。
- 不做语音识别（chibi-asr）与 LLM（chibi-llm）。

## Further Notes

- NeuTTS Mini 1 为门控许可（NeuTTS Open License 1.1），CI 下载需要 HF token 且需先同意条款；分发 APK 前需确认许可义务。
- 上游 `niratama/chibi-tts-android` 使用 `build.sh` + javac + aapt2 + d8，无 Gradle；迁移时需保留其音色目录、自定义词典与 GGUF 导入能力。
- 模型体积参考（待实测确认）：chibi int8 约 17MB / int4 约 11MB；NeuTTS Mini 1 约 127MB（含克隆编码器 49MB）。
- 空闲资源验证方法：`adb shell dumpsys meminfo <包名>:engine` 与 `ps -o RSS`，对比空闲/合成中/释放后的内存与 CPU。
- 本规格先保存在仓库 `docs/specs/`；尚未配置 issue tracker 与 triage 标签，如需发布为 issue 请先运行 `/setup-matt-pocock-skills`。
