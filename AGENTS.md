# tiny-tts-android

Android 本地多引擎语音合成（系统级 TTS 引擎）。本仓库 fork 自 [niratama/chibi-tts-android](https://github.com/niratama/chibi-tts-android)。

## 目标

- 一个 App 同时提供两套离线 TTS，注册为系统 `TextToSpeechService`，任意应用可用：
  - 日语：chibi-tts（int8 GGUF + chibi-yomi / LexiBit-Yomi 读音），Rust 原生库
  - 中文 / 英文：NeuTTS Mini 1（GGUF backbone + NeuCodec decoder），C/C++ 原生库
- 按文本语种自动路由到对应引擎：`ja` → chibi-tts，`zh` / `en` → NeuTTS Mini 1
- 空闲零占用：没有合成请求时不加载模型、不占 CPU 与内存
- 编译只在 GitHub Actions 云端进行，本机不装 Android SDK / NDK / Rust 工具链

## 目录结构

```
tiny-tts-android/
├── AGENTS.md                 本文件
├── README.md                 项目简介
├── LICENSE / NOTICE          许可证与第三方声明
├── Cargo.toml / Cargo.lock   Rust workspace（根）
├── build.sh                  本地/CI 打包脚本（aapt2 + javac/kotlinc + d8）
├── fetch-models.sh           下载 chibi 模型与读音词典
├── android/                  Android 层（当前为 Java，计划迁移 Kotlin）
│   ├── AndroidManifest.xml
│   ├── res/                  资源（strings、tts_engine.xml 等）
│   └── src/<包名>/           TTS 服务、设置页、音色目录、原生桥接
├── native/                   Rust 原生库（JNI），导出 libchibitts.so
│   └── src/                  lib.rs / frontend.rs / lexibit.rs
├── third_party/              第三方源码（chibi-runtime、lexibit-runtime）
├── neutts/                   （待加）NeuTTS Mini 1 原生引擎与 JNI 桥
├── docs/
│   ├── research/             调研记录（安卓 TTS 机制、NeuTTS 集成等）
│   └── specs/                规格说明
├── scripts/verify/           验证驱动脚本（adb 封装）
├── .cursor/skills/           项目级验证技能（verify-tiny-tts）与功能地图
├── .scratch/                 按任务隔离的中间产物（不入库）
│   └── <task-slug>/          某个任务的工单、实验数据、测试记录、中间文档
└── .github/workflows/        GitHub Actions 云编译
```

## 架构约定

- **系统引擎**：`<service>` 声明 `android.intent.action.TTS_SERVICE` + `meta-data android.speech.tts`，实现 `TextToSpeechService` 的 `onIsLanguageAvailable` / `onLoadLanguage` / `onSynthesizeText` / `onStop` / `onGetVoices`。
- **按语种路由**：`onSynthesizeText` 根据 `SynthesisRequest.getLanguage()/getCountry()` 选择后端；`onGetVoices` 返回两套引擎的全部 `Voice`（带 `Locale`），不触发模型加载。
- **懒加载 + 主动释放**：
  - `onCreate` / `onBind` / `onIsLanguageAvailable` / `onLoadLanguage` / `onGetVoices` 只做轻量元数据操作，禁止加载模型。
  - 首次 `onSynthesizeText` 才加载对应后端；合成完成后保留一小段空闲超时（默认 30 秒），超时释放原生模型内存。
  - `onUnbind`（所有客户端断开）立即停止合成并释放全部原生资源；`onTrimMemory` 低内存时同样释放。
  - 服务运行在独立进程（`:engine`），空闲释放后系统可随时回收该进程。
- **原生层**：Rust 负责 chibi-tts；NeuTTS 用其官方 C 运行时（`libneutts`）经 NDK/CMake 编译，通过 JNI 暴露。JNI 接口保持同步、无全局泄漏，`close`/`release` 必须真正 free。
- **UI**：不做 Jetpack Compose。引擎本身无界面，设置页仅需少量配置项（默认音色、引擎开关、模型管理、试听），用 Kotlin + 原生 View/XML 即可，避免引入 Compose 带来的构建复杂度与包体积。

## 开发约束

- 只用 `arm64-v8a`；`minSdk 28`（Android 9+），`targetSdk 34`；验证机 Android 12。
- 产物分两个独立包，不合并：`arm64` 给真机，`x86_64` 给本机 Waydroid 模拟器；验证时只下载 x86_64 包。
- 推理全部离线；除模型下载与音色目录外不联网。
- 编译走 GitHub Actions；本机不安装 Android SDK/NDK/Rust/JDK，不修改系统文件。
- 涉及真机的操作（adb install、推送文件等）必须先获得用户授权。
- 代码不写注释与备注；提交信息用英文、短句；同一任务的修改合并进同一个 commit。
- 模型文件（`models/`）、APK、keystore、签名文件一律不入库。
- 新增第三方代码必须记录来源与许可证到 `NOTICE`。
- 任何原生内存分配都要有对应的释放路径，并保证空闲时 RSS 回落到接近基线。
- 不允许在 `onCreate`/`onGetVoices` 等系统频繁调用的路径里做重活。
- Python 脚本一律使用项目根目录 `.venv/` 内的解释器。

## 任务目录约定

- 每个任务在 `.scratch/<task-slug>/` 下有自己的目录，该任务的所有中间测试、实测数据、日志、截图、实验记录、中间文档都放在这个目录里，不许散落到 `docs/`、仓库根目录或其他位置。
- 目录名用任务短名，例如当前主任务 `.scratch/tiny-tts-android/`，以后的新任务另起，例如 `.scratch/tiny-tts-speedup/`。
- 工单放在 `.scratch/<task-slug>/issues/`，编号从 `01` 开始，按依赖顺序。
- 正式结论沉淀到 `docs/`（规格、调研）后，原始中间数据仍留在 `.scratch/<task-slug>/`。
- `.scratch/` 不入库（已在 `.gitignore` 中忽略），需要长期保留的数据另存到正式文档。
- 验证技能的证据目录固定为 `artifacts/verify/<feature-id>/`，同样不入库、清理时不删除。

## 当前状态

- [x] fork 上游、建立工作目录与约束
- [x] 调研 Android TTS 引擎生命周期与空闲释放机制（见 `docs/research/`）
- [x] 规格说明（`docs/specs/`）与任务工单（`.scratch/tiny-tts-android/issues/`）
- [x] 验证技能（`.cursor/skills/verify-tiny-tts/`）与驱动脚本
- [x] 云编译工作流与两 ABI 构建脚本（尚未编译成功，模型下载地址待修）
- [ ] Kotlin 化 Android 层与 Gradle 构建
- [ ] NeuTTS Mini 1 原生库集成（en/zh）与语种路由
- [ ] 空闲释放与内存验证
- [ ] GitHub Actions 云编译出两个 APK
