# piano-practice

[English](README.md) | **简体中文** | [项目路线图](ROADMAP.md)

面向钢琴初学者的 Android 练习应用。接上 USB（或蓝牙）MIDI 键盘，或直接用屏幕键盘，练习识谱、跟谱弹奏、拜厄和小汤教程、音程和节奏。所有输入都来自 MIDI 或触摸，不使用麦克风音高识别。

## 功能

| 页面 | 功能 |
| --- | --- |
| 实时 | 在大谱表和键盘上显示正在按下的键（支持和弦，识别延音踏板），并给出音名（C D E 或 do re mi）、和弦名称和谱表位置的文字描述。 |
| 识谱 | 在高音、低音或大谱表上按所选音域随机出题，支持单音、双音与三和弦、常见调号（C / G / D / A / F / B♭ / E♭）以及可选升降号。按错的键标 ✗（颜色加形状），统计正确率、连对次数和反应时间，选项自动持久化。 |
| 跟弹 | 用 OpenSheetMusicDisplay 渲染 MusicXML 曲谱（.musicxml / .xml / .mxl、内置曲目或持久化保存的导入乐谱库，启动自动恢复上次打开的曲目），支持谱面缩放（80%–180%，自动按屏幕高度缩放使整行谱含显示的老师声部完整可见，最低至 40%，并在矮屏隐藏谱面标题栏）。支持等待模式（含长音保持门控、按住期间错音归属下一步、显示印刷小节号进度，弱起小节显示为「弱起」）、弹性跟弹模式（跟随演奏速度自适应）和按速度模式（节拍器预备拍），可配置判定松紧度及按足拍数；可选左手、右手或双手，另一只手由应用演奏（可单独调音量或静音），有老师声部的曲子可单独开关显示和声音。在谱面或热力图上两次点按小节即可设置循环范围（第三次点按取消并保留已绘标记），双栏选曲面板同时列出导入/内置曲目与当前教程曲目；「示范」带光标与可选 3D 机器手（显示指法规划状态，并支持等待模式手型预览）演奏全曲。速度按目标速度的百分比设置，每首曲子默认从 ♩ = 60 开始（与标注速度无关），「渐进提速」每次得分 ≥ 90 后 +5%。每遍都按音准和节奏评分，给出逐小节热力图，「练难点」循环最差的小节。每遍都会录下来，可回放或导出 .mid。 |
| 教程 | 顶部切换内置教程（完整的拜厄 Op. 101、约翰·汤普森简易钢琴教程第一册 / 小汤1 与第二册 / 小汤2），并支持导入和管理外部 `.zip` 自定义课程包。每首显示调性、拍号、练习重点和进度（未开始 / 练习中 / 已过关、最高分、达到的速度），每本书分开记录，顶部卡片展示全局练琴统计（今日遍数与时长、连续打卡天数、累计命中音数）。「继续练习」跳到当前一首，全部过关后可一键「复习」推荐曲目；顶栏的「目录」显示当前所在的标题、点开可跳到任意标题，「已学到」把之前的标为已过关，过关标准可在设置中调整。 |
| 音程 | 按给定音程弹出第二个音、说出谱上显示的音程（点按钮或弹两个键），或听辨音程。可配置音程范围（默认小二度到纯八度）、上行 / 下行、旋律 / 和声，选项跨会话持久化。 |
| 节拍器 | 30–240 BPM，预设速度，拍号，强拍重音，点击测速，拍点指示灯，以及节奏检测：每次按键比拍点早或晚多少毫秒（以半拍或四分之一拍为准），设置跨会话持久化。 |

键盘带 MIDI 输入口时，应用会在键盘本身上播放参考音和伴奏（通过 MIDI 第 2 通道发送并带 Soft-Thru 回环过滤，避免键盘回传被误判为用户按键）；否则使用内置的立式钢琴采样音色，空闲时自动挂起音频流以省电。

应用在前台时屏幕保持常亮，练习中途不会熄屏；切到其他应用或按电源键仍会正常熄屏。

## 运行要求

- Android 13（API 33）或更新版本的手机或平板。
- 可选：USB（USB-C OTG）或蓝牙 LE MIDI 键盘。

## 安装

[Releases](https://github.com/nimrc/piano-practice/releases) 页面提供 debug APK，也可以按下文从源码构建。

## 构建

需要 JDK 17 和 Android SDK（compileSdk 37，minSdk 33），release 构建启用 R8 代码压缩与资源裁剪，其余依赖由 Gradle wrapper 自动下载。

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # 启用 R8 压缩与资源裁剪的正式包
./gradlew testDebugUnitTest    # 练习逻辑的单元测试
```

### UI 测试

Jetpack Compose 仪器化 UI 测试位于 `app/src/androidTest/java/com/nimrc/piano/ui/`。可直接对已连接的设备或模拟器运行 Gradle 任务，或使用辅助脚本（无设备连接时会自动启动无头模拟器）：

```sh
./gradlew connectedDebugAndroidTest
./scripts/ui-test.sh
```

### 没有键盘时测试

屏幕键盘支持多点触控。debug 构建还可以通过 adb 发送原始 MIDI 字节，走的是与真实键盘相同的解析器：

```sh
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'90 3C 64'"   # C4 按下
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'B0 40 7F'"   # 踩下延音踏板
# 定时序列（+ms 表示停顿），在运行中的节拍器到达第 4 拍时开始（4/4 预备拍之后）：
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es beat 3.98 --es seq "'90 48 64,+600,80 48 00,+400,90 4A 64,+600,80 4A 00'"
```

## 发布

在 `main` 的提交上推一个 tag，CI 会自动构建并发布。tag 的版本号必须与 `app/build.gradle.kts` 里的 `versionName` 一致。

```sh
git tag v0.4.1-debug.1 && git push origin v0.4.1-debug.1   # 预发布 "0.4.1 debug build 1"，assembleDebug
git tag v0.4.1 && git push origin v0.4.1                   # 正式发布 "0.4.1"，assembleRelease，标为 latest
```

APK 以 `piano-practice-<去掉 v 的 tag>.apk` 附在 release 上，说明列出自上一个 tag 以来合并的 PR。两种构建都用 `DEBUG_KEYSTORE_BASE64` secret 里的 debug 密钥签名，新包可以直接覆盖安装旧包。PR 会跑单元测试和两种构建，APK 作为 workflow artifact 上传。

正式版 tag 还会发布到 <https://dl.nimrc.com>（R2 bucket `piano-practice-downloads`，通过 R2 的 S3 API 上传，用 `R2_ACCESS_KEY_ID`、`R2_SECRET_ACCESS_KEY` 和 `CLOUDFLARE_ACCOUNT_ID` 三个 secret）：先传 `piano-practice-<版本>.apk`（缓存一年），再传始终指向最新版的 `piano-practice.apk`，最后传 `latest.json`（这两个缓存 5 分钟）。`latest.json` 由 `scripts/release-manifest.sh` 生成，也会附在 GitHub release 上，字段有 `versionCode`、`versionName`、`url`、`sha256`、`size`、`minSdk` 和 `notes.en` / `notes.zh`。更新说明取自 `release-notes/<版本>.en.txt` 和 `release-notes/<版本>.zh.txt`；没有英文文件时，用 GitHub 自动生成的说明里合并的 PR 标题。debug tag 不会发布到这里。

### 更新检查

应用回到前台时会读取 `https://dl.nimrc.com/latest.json`，每天最多一次（`update/Updates.kt`）。如果其中的 `versionCode` 高于已安装的版本，会弹出一个面板，显示新版本号和按设备语言选择的更新说明（中文，否则英文）。「下载」在浏览器中打开 APK，下载后由系统安装器覆盖安装；「跳过此版本」让这个版本不再提示。关掉面板后，下次启动前不再显示。设置 → 关于 → 检查更新 可以手动检查。自动检查失败时不提示。应用本身从不安装任何东西，所以不需要 `REQUEST_INSTALL_PACKAGES` 权限。每个正式版的 `versionCode` 都必须增大（按 1、2、3… 递增）。

## 架构

Kotlin + Jetpack Compose，单模块（`app/`），源码在 `app/src/main/java/com/nimrc/piano/`。

| 包 | 职责 |
| --- | --- |
| `midi/` | `MidiController` 基于 `android.media.midi.MidiManager`：列出设备，打开第一个带输出口的 USB（其次蓝牙）设备，热插拔时自动重连，设备有输入口时一并打开。`MidiParser` 处理 running status、实时字节和 SysEx；velocity 为 0 的 note-on 视为 note-off；CC64 驱动 `HeldNotes`。`BleMidiScanner` 扫描 BLE MIDI 服务并交给 `MidiManager.openBluetoothDevice`。 |
| `audio/` | `AudioEngine` 持有一个流式 `AudioTrack`，由写入线程渲染每个采样并在空闲时自动挂起，因此节拍器和钢琴音都精确落在对应帧上同时降低待机耗电。`AudioTrack.getTimestamp` 把帧映射到 `System.nanoTime`（MIDI 事件使用的时钟），据此比较按键与拍点，并实现按速度模式的跟谱。`Player` 在绝对时间点播放应用自己的音符：键盘有 MIDI 输入时通过 MIDI 第 2 通道发送并做 Soft-Thru 回环过滤，否则用钢琴采样（`PianoSamples`）；采样加载期间由一个小型加法合成器顶替。 |
| `practice/` | 纯 Kotlin，有单元测试：`SightReadingSession`（单音 / 双音 / 三和弦与调号）、`IntervalQuiz`、`WaitFollower` / `ElasticFollower` / `TempoFollower`（支持反复记号、拍号变化、判定松紧度、按足拍数，以及按速度模式里可选的 `HoldChecker`）、`Accompaniment`、`Scoring`（评分、热力图、最难小节、渐进提速）、`Recording`（录制、回放、SMF 写出）、`PracticeStore`（位于 `filesDir/practice` 的异步原子持久化、已导入曲谱库与全局练琴统计）、`Rhythm`、`TapTempo`。 |
| `score/` | `MusicXml` 读取 .musicxml / .xml / .mxl；`ScoreWeb` 负责与曲谱 `WebView` 通信（支持小节点按选区、印刷小节号 `MeasureNumbers`、矮屏隐藏标题栏与自适应高度缩放）；`HandsWeb` 托管 3D 机器手并暴露指法规划状态。 |
| `course/` | `Course` 列出内置教程（`Book`）与外部导入的 `.zip` 课程包（`CoursePacks`），读取 `index.json`，把条目分组成标题并计算教程进度与复习推荐（`reviewEntry`）。 |
| `music/` | 带拼写的音符、谱表几何、按度数拼写的音程（C + 小三度 = E♭）、和弦名称。 |
| `update/` | `UpdateManifest` 解析并校验 `latest.json`；`UpdateChecker` 每天最多读取一次，并记住跳过的版本（见[更新检查](#更新检查)）。 |
| `ui/` | 视觉规范见 [`DESIGN.md`](DESIGN.md)（Slate，默认深色）。组件来自 [COUI](https://github.com/suqi8/coui)，主题取自 `ui/theme/Tokens.kt`；液态玻璃只用于悬浮顶栏、侧边栏和弹出面板（`ui/Glass.kt`），从不覆盖曲谱或琴键。`PianoApp` 是外壳，`GrandStaff` 在 Compose `Canvas` 上绘制单音、和弦和音程。 |

曲谱由 [OpenSheetMusicDisplay](https://opensheetmusicdisplay.org/) 2.3.1 渲染，打包在 `app/src/main/assets/osmd/`，在 `WebView` 中离线加载（`score.html`、`score.js`）。网页只负责渲染、移动光标和给音符上色，跟谱逻辑全部在 Kotlin 中。

## 内容

### 3D 机器手

示范时的角落动画是一个小型网页（`web/hands`，构建到 `app/src/main/assets/hands`），基于 Chris Simpkins 的 mechanical-pianist 指法、动作规划与手部模型。`score/HandsWeb.kt` 通过 `WebViewAssetLoader` 托管该页面，在规划指法时显示「指法规划中…」状态提示，并支持在等待模式下预览当前手型（「看当前手型」）。可在设置 → 示范时显示机器手（默认开启）中关闭。

### 钢琴音色

`app/src/main/assets/piano/` 是 FreePats 的 [Upright Piano KW](http://freepats.zenvoid.org/Piano/acoustic-grand-piano.html#UprightKW)，一台在客厅录制的 Kawai 立式钢琴（CC0）：两个力度层，每隔两三个半音一个采样，单声道 Ogg Vorbis，附 `manifest.json`（1.5 MB）。`PianoSamples` 在启动时用 `MediaCodec` 一次性解码为 16 位 PCM（约 33 MB），为每个音选最近的采样并通过重采样移调。`AudioEngine` 按力度交叉混合两个力度层，弱音用低通滤波变暗，低音区制音更慢，F6 及以上不制音。

重新生成采样，或换用其他 SoundFont 2 钢琴：

```sh
uv run tools/piano/sf2_to_samples.py <file.sf2> app/src/main/assets/piano
```

脚本把每个音混成单声道，平衡整个键盘的音量，把低音区的延音循环展开成衰减尾音，并在尾音消失处截断（最长 10 秒，以限制内存）。

### 内置曲目

`tools/gen_scores.py` 生成 `app/src/main/assets/scores/`：小星星、玛丽有只小羊羔、欢乐颂、佩措尔德《G 大调小步舞曲》（左手简化）、一首 C 大调热身练习、铃儿响叮当（副歌）、祝你圣诞快乐、《圣诞老人进城》（前 16 小节，自编初学版）和《红鼻子驯鹿鲁道夫》（自编初学版）。修改脚本中的音符列表后重新运行 `python3 tools/gen_scores.py`。

《The Entertainer》（简化版）由 `tools/entertainer/the_entertainer.mid` 经 music21 转换：`uv run tools/entertainer/convert.py`，记谱上的取舍写在脚本的 docstring 里。

### 拜厄 Op. 101

`app/src/main/assets/scores/beyer/` 收录拜厄《钢琴基本教程》（*Vorschule im Klavierspiel*）Op. 101 的 MusicXML 及 `index.json`：预备练习、第 1–109 首和附录中的音阶练习，老师的第二钢琴声部单独作为 `Teacher` 声部。它们依据公有领域的 Edition Peters 扫描本（IMSLP #81208）转录，并用 Audiveris OMR 交叉核对。源文件在 `tools/beyer/src/`；[`tools/beyer/README.md`](tools/beyer/README.md) 说明了格式、校验方式（`tools/course/validate.py`、`CourseScoresTest`）和存疑之处。`tools/course/` 里的构建、校验、渲染脚本各本教程共用。

### 小汤1（Thompson, Easiest Piano Course Part One）

`app/src/main/assets/scores/thompson1/` 收录 1955 年 Willis 版第一册里可弹奏的曲子（29 条：所有带标题的曲子，加上最后一页练习纸上的两条弹奏练习），书中印的伴奏作为 `Teacher` 声部。它们依据书主人扫描的二手书转录，**不是公有领域**（美国版权到 2050 年）。源文件在 `tools/thompson1/src/`；[`tools/thompson1/README.md`](tools/thompson1/README.md) 说明了约定和存疑之处。

### 小汤2（Thompson, Easiest Piano Course Part Two）

`app/src/main/assets/scores/thompson2/` 收录中文版第二册的 91 条（36 首曲子和 55 条练习）。其中 13 条把书中印的伴奏作为 `Teacher` 声部，45 条是单手曲。它们依据书主人自己的中文版转录，在美国**不是公有领域**（版权到 2050 年）。

## 开源协议

源代码采用 [MIT 协议](LICENSE)发布。

随附的第三方内容沿用各自的协议：

| 内容 | 位置 | 协议 |
| --- | --- | --- |
| OpenSheetMusicDisplay | `app/src/main/assets/osmd/` | BSD 3-Clause（[LICENSE.txt](app/src/main/assets/osmd/LICENSE.txt)） |
| FreePats Upright Piano KW 采样 | `app/src/main/assets/piano/` | CC0 |
| 拜厄 Op. 101 转录谱 | `app/src/main/assets/scores/beyer/` | 公有领域 |
| 小汤1 转录谱 | `app/src/main/assets/scores/thompson1/` | © 1955 The Willis Music Co.，仅限个人使用 |
| 小汤2 转录谱 | `app/src/main/assets/scores/thompson2/` | © 1955 The Willis Music Co.；中文版 上海音乐出版社，仅限个人使用 |
| COUI（依赖库，不在源码中） | — | Apache 2.0 |
