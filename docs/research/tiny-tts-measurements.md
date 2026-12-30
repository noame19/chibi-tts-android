# tiny-tts-android 实测记录

测试环境：Waydroid x86_64 模拟器，Android 13 / API 33（非真机 Android 12 / API 31）。
包名 `jp.poi.chibitts`，版本 0.4.2。证据目录：`artifacts/verify/`（不入库）。

## 01 云端构建产物

- 工作流：`build-apk`，两个独立矩阵任务，不合并 ABI。
- `tiny-tts-android-arm64` artifact：26,525,408 字节；APK 约 32 MB；ABI `arm64-v8a`。
- `tiny-tts-android-x86_64` artifact：26,670,399 字节；APK 约 32.2 MB；ABI `x86_64`。
- 两个 APK 都包含：`libchibitts.so`、`libneutts.so`、`libneutts_jni.so`、chibi 模型 assets、NeuTTS 前端数据 assets、内置 `.mtv` 音色与许可证文件。
- 模型下载全部走 SHA-256 校验；`fetch-models.sh` 修正了 lexibit 运行时文件路径与 NOTICE 哈希。

## 02 Waydroid 基线（上游 chibi 功能）

- `doctor`：`drivable=yes`，API 33，TTS 服务已注册。
- 系统默认引擎可设为 `jp.poi.chibitts`，系统“文字转语音输出”页面显示首选引擎 `chibi-tts`。
- 设置页调试状态显示 `準備完了 (24 kHz / int8)`。
- 试听日志：`synth voice=ja-jp-chibi-mio reader=lexibit mode=4t_comma len=31 ttfa=99ms total=4067ms rc=0`。
- 清理后恢复原默认引擎，证据保留。

## 03 chibi 引擎空闲释放

实测进程：`jp.poi.chibitts:engine`（独立进程）。

| 状态 | VmRSS | 总 PSS | Native Heap Alloc | 线程数 | CPU |
| --- | --- | --- | --- | --- | --- |
| 空闲（未加载模型） | 77,632 kB | 19,977 kB | 4,681 kB | 15 | 0.00% |
| 合成中 | 129,744 kB | 76,560 kB | 40,161 kB | 25 | 8.67%（3 秒均值） |
| 空闲超时释放后 | 96,480 kB | 34,418 kB | 4,431 kB | 18 | 0.00% |

- 合成后 30 秒触发 `Released engines: reason=idle-timeout`；模型权重释放（Native Heap Alloc 40 MB → 4.4 MB），线程池回收，CPU 回到 0%。
- 释放后再次合成会自动重新加载：日志出现 `Initialized chibi-tts` 与 `synth ... rc=0`。
- 与刚启动进程相比仍有约 19 MB RSS 残留（已加载的 `.so` 映射、JIT/代码页与分配器页），模型本体已释放；独立进程在无客户端后可由系统直接回收。
- `onCreate` / `onBind` / `onIsLanguageAvailable` / `onLoadLanguage` / `onGetVoices` 不再加载模型；`onUnbind`、`onTrimMemory`、`onLowMemory` 均调用释放路径。
- 证据：`artifacts/verify/idle-release/`。

## 04 NeuTTS Mini 1 原生库

- CI 用 NDK r28 / CMake 编译官方 `neuphonic/neutts` 运行时（commit `dfd1c3c88297c190f69ca6b7f7b3431373a211fa`），关闭日语前端与遥测。
- `libneutts.so` 大小：arm64 7.6 MB，x86_64 8.1 MB；动态依赖仅 `libm.so`、`libdl.so`、`libc.so`。
- `libneutts_jni.so` 约 11 KB，最小 JNI 接口：加载、打开音色、合成、取消、释放。
- 模型下载：`fetch-neutts-models.sh` 固定 HF revision 并做 SHA-256 校验；模型不入库。

Waydroid x86_64 实测（内置音色，24 kHz 单声道 PCM16）：

| 项目 | 英文 arthur | 中文 wei |
| --- | --- | --- |
| 模型加载 | 257 ms | 复用已加载模型 |
| 音色打开 | 116 ms | 120 ms |
| 首字延迟 TTFA | 47 ms | 125 ms |
| 合成总耗时 | 1368 ms | 1199 ms |
| 输出时长 | 2160 ms | 1940 ms |
| RTF | 0.63 | 0.62 |
| 采样点数 | 51840 | 46560 |
| 峰值 / RMS | 22112 / 3796.2 | 21506 / 3541.5 |

- 输出为非静音有效音频（峰值与 RMS 均大于 0，24 kHz，时长与文本长度匹配）。
- 内存：合成峰值 RSS 320,248 kB / PSS 257,047 kB；空闲释放后 RSS 118,088 kB / PSS 53,893 kB；`neutts_model_close` 释放模型内存。
- 速度/音高：`speed=1.5 pitch=1.2` 时英文输出时长 2160 ms → 1200 ms，总耗时 1368 ms → 545 ms，参数生效。
- 证据：`artifacts/verify/neutts-synth/`。

## 05 按语种路由

- `onGetVoices` 同时返回两套引擎音色：
  `ja-jp-chibi-yamato@ja-JP`, `ja-jp-chibi-mio@ja-JP`,
  `en-us-neutts-arthur@en-US`, `en-us-neutts-nora@en-US`,
  `zh-cn-neutts-wei@zh-CN`, `zh-cn-neutts-lin@zh-CN`, `zh-cn-neutts-jun@zh-CN`。
- 路由：`ja` → chibi；`zh` / `en` → NeuTTS；其他语言 `LANG_NOT_SUPPORTED` / `callback.error()`。
- 日、中、英均合成成功：日语日志 `synth voice=ja-jp-chibi-mio ... rc=0`；英文/中文见上表。
- 语速/音高：两个引擎日志均记录 `speed=1.5 pitch=1.2` 并改变输出时长。
- `onStop`：长文合成中点击停止，日志出现 `onStop`，合成返回 `rc=1`，立即中断。
- 两个引擎均遵守懒加载与 30 秒空闲释放；`onUnbind` / 低内存释放同一路径。
- 证据：`artifacts/verify/locale-routing/`。

## 06 设置页双引擎

- 设置页新增“エンジン”分组：
  - 日语引擎开关、中英文引擎开关；
  - 英文默认音色（arthur / nora / 自定义）、中文默认音色（wei / lin / jun / 自定义），点选即试听；
  - 模型状态：显示日语/中英文加载或释放状态、NeuTTS 模型是否就绪、最近释放原因与时间；
  - NeuTTS 模型下载与 `.mtv` 音色导入入口。
- 原有 chibi 设置项（读音引擎、音质参数、自定义词典、GGUF 导入、社区音色目录）保留并可见。
- 实测状态行：加载后显示 `日本語: 解放済み / 中英文: 読み込み済み / NeuTTS モデルあり`；释放后显示 `解放済み`。
- 证据：`artifacts/verify/dual-engine-settings/`。

## 07 模型分发与音色导入

- 分发方式：**首次按需下载**，不内置进 APK。
  - 不内置：APK 约 32 MB；内置会额外增加约 75 MB，APK 约 107 MB。
  - 下载来源：GitHub Release `models-v1` 的 `neutts-backbone-q8_0.gguf`（51.6 MB）与 `neutts-decoder-q8_0.gguf`（23.3 MB），带大小与 SHA-256 校验、断点续传。
  - 实测 Waydroid 下载耗时 18.4 秒（75 MB），下载后完全离线推理；模型缺失/损坏时设置页显示明确原因。
  - 模型不进入 git，也不进入 APK。
- 保留 chibi GGUF 导入、社区音色目录下载与自定义词典。
- `.mtv` 音色导入：通过系统文件选择器选择 `.mtv`，填写文字转录与语言后保存到私有目录并写入元数据；系统音色列表与设置页默认音色对话框均可选择自定义音色。
- 证据：`artifacts/verify/model-distribution/`。

## 08 真机（待授权）

- 真机 Android 12 / API 31 arm64 操作需用户明确授权 adb 后才能执行；当前仅完成模拟器 API 33 验证。
