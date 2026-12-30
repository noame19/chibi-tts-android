# 安卓系统 TTS 引擎机制调研

## 系统如何连接引擎

- 客户端（任意 App）创建 `android.speech.tts.TextToSpeech` 后，系统通过 `Intent(android.intent.action.TTS_SERVICE)` + `setPackage(引擎包名)` 执行 `bindService(..., BIND_AUTO_CREATE)`。
- 引擎是一个 `Service`，继承 `android.speech.tts.TextToSpeechService`，在 `onBind` 返回 `ITextToSpeechService.Stub`。
- 系统 `TextToSpeech` 的 `shutdown()` 会 `unbindService`；当所有客户端都解绑后，系统调用引擎的 `onUnbind(Intent)`；无人再绑定时进程变空，系统可回收进程并调用 `onDestroy()`。
- 系统设置里的“首选引擎”保存在 Settings.Secure.TTS_DEFAULT_SYNTH；客户端不指定引擎时连它。安卓 11+ 客户端需要在 manifest `<queries>` 里声明 `INTENT_ACTION_TTS_SERVICE` 才能看到引擎。
- 引擎还需要两个约定 Activity：`CHECK_TTS_DATA`（`android.speech.tts.engine.CHECK_TTS_DATA`）与 `GET_SAMPLE_TEXT`（`android.speech.tts.engine.GET_SAMPLE_TEXT`），以及 service 下的 `meta-data android.speech.tts` 指向 `res/xml/tts_engine.xml`。

## TextToSpeechService 基类生命周期

- `onCreate()`：基类会启动合成线程 `SynthThread` 和播放线程 `AudioPlaybackHandler`，并调用 `onLoadLanguage(系统默认 locale)`。
- `onLoadLanguage(lang, country, variant)`：系统告知“马上要用这个语言”，并期望引擎准备好。**这是唯一可以预加载的时机，但也可只记录语言、延迟到合成时再加载。**
- `onSynthesizeText(request, callback)`：在合成线程上同步执行；必须通过 `callback.start / audioAvailable / done / error` 输出 PCM。`callback.error()` 或 `done()` 必须被调用以释放资源。
- `onStop()`：可在任意线程调用，要求尽快停止当前合成；用于 `stop()`、客户端解绑、切换发音等。
- `onDestroy()`：基类退出合成/播放线程；引擎应在这里释放全部原生资源。
- `onGetVoices()`：返回 `List<Voice>`，系统设置和客户端会频繁查询；**绝不能在这里加载模型**。
- `onIsLanguageAvailable()`：查询语言支持，同样必须廉价。

## 空闲零占用的实现策略

1. **元数据静态化**：语言支持、音色列表用编译期常量或小配置文件生成，不依赖模型加载。
2. **懒加载**：只在 `onSynthesizeText` 首次请求某后端时才 `dlopen` / 读入 GGUF。`onCreate`、`onBind`、`onLoadLanguage`、`onGetVoices` 都不加载。
3. **空闲超时释放**：合成完成（`callback.done()`）后启动一个延时任务（默认 30 秒）；期间没有新请求则调用原生 `release()` 释放模型与线程，并 `malloc_trim(0)` 归还内存。新请求到来时取消该任务并重新加载。
4. **解绑即释放**：重写 `onUnbind(Intent)`，调用 `stopAll` 类逻辑（`onStop`）并立即释放全部原生资源；返回 `false`（不需要 `onRebind`）。`onTrimMemory` / `onLowMemory` 时也释放。
5. **独立进程**：manifest 中 `android:process=":engine"`，让系统在空闲时能直接杀掉引擎进程回收全部内存；主 App 的设置界面在默认进程。
6. **不常驻通知、不前台服务、不持有 WakeLock**，避免被系统判定为常驻占用。
7. **线程池按需创建**：原生推理线程在加载模型时创建，释放时 join 退出，不保留后台线程。
8. **验证手段**：`adb shell dumpsys meminfo <包名>:engine`、`ps -o RSS` 对比“空闲 / 合成中 / 超时释放后”的 RSS 与 CPU 占用。

## 语种路由

- `SynthesisRequest.getLanguage()` / `getCountry()` / `getVariant()` 给出本次请求的 locale。
- `ja` → chibi-tts；`zh`、`en` → NeuTTS Mini 1；其他语言可回退到 NeuTTS（多语种）或返回 `LANG_NOT_SUPPORTED`。
- `onGetVoices()` 同时列出两个引擎的音色：chibi 的 `ja-jp-chibi-mio` / `ja-jp-chibi-yamato`，NeuTTS 的 `en-*` / `zh-*` 内置音色；系统设置里会按语言分组显示。
- `onLoadLanguage` 只记录当前语言，不切换/加载模型；真正加载在 `onSynthesizeText`。

## 参考

- AOSP `TextToSpeechService.java`、`TextToSpeech.java`（frameworks/base）
- Android 官方 API 文档：`android.speech.tts.TextToSpeechService`
- AOSP 示例：`development/samples/TtsEngine`（RobotSpeakTtsService）
- niratama/chibi-tts-android 现有实现
