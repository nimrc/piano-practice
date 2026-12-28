# piano-practice

**English** | [简体中文](README.zh-CN.md) | [Roadmap (简体中文)](ROADMAP.md)

A beginner piano practice app for Android. Plug in a USB (or Bluetooth) MIDI keyboard, or use the on-screen keyboard, and practise reading notes, playing along with scores, working through the Beyer and Thompson courses, training intervals and keeping time. Every input comes from MIDI or touch; there is no microphone pitch detection.

> The app's interface supports English (default) and Chinese (`values-zh`), following the device language (or Android 13+ per-app language settings).

## Features

| Tab | What it does |
| --- | --- |
| Live (实时) | Shows the keys being played (chords too, sustain pedal honoured) on the grand staff and the keyboard, with note names (C D E or do re mi), the chord name and the staff position in words. |
| Sight reading (识谱) | Random single notes, dyads (双音) or triads (三和弦) on the treble, bass or grand staff within a chosen range, with common major key signatures (C, G, D, A, F, B♭, E♭) and optional accidentals. Wrong keys are marked ✗ (colour plus shape); accuracy, streak and reaction time are tracked, and options persist across sessions. |
| Play along (跟弹) | MusicXML scores (.musicxml / .xml / .mxl, bundled pieces, or a persistent imported-score library that restores the last opened piece on launch) rendered with OpenSheetMusicDisplay with configurable score zoom (80%–180%, automatically fitting the tallest system including any shown teacher part to the viewport height down to 40%, and hiding the score's title block on compact-height screens). Supports wait mode (with per-key hold gates for long notes, next-step wrong-key attribution, and a printed-measure progress counter where pickup bars read 弱起), elastic follow mode (弹性, adapting tempo to the player), and strict tempo mode with a metronome count-in, configurable timing tolerance and 按足拍数. Practise left, right or both hands while the app plays the other hand and any teacher part (own 显示 / 声音 / volume). Two-tap measure selection on the score or heat map sets a loop range (a third tap clears it, keeping painted marks); the two-column piece picker lists imported/built-in pieces alongside the current course book. Demo mode plays the piece with the cursor and optional 3D robot hands (with fingering-planning status and wait-mode hand-shape preview). Speed is a percentage of the target tempo; a piece opens at ♩ = 60 whatever its marked tempo, and an optional ladder adds 5% after each pass scoring ≥ 90. Every pass is scored for pitch and rhythm, with a per-measure heat map and a "practise hard spot" button that loops the worst measure. Passes are recorded for replay and .mid export. |
| Course (教程) | Built-in course books — the complete Beyer Op. 101 (拜厄), John Thompson's Easiest Piano Course Part One (小汤1) and Part Two (小汤2) — plus externally imported `.zip` course packs. Every piece shows key, time signature, focus and progress (not started / practising / passed, best score, tempo reached), kept per book alongside global practice stats (today's passes and minutes, active streak, total hits). "Continue" jumps to the next unpassed piece or recommends a piece to review once all are passed; the contents button (目录) in the top bar names the heading in view and jumps to any heading, "learned up to here" marks earlier ones passed, and pass criteria are configurable. |
| Intervals (音程) | Play the second note of a named interval, name the interval shown on the staff (by button or by playing both keys), or identify an interval by ear. Configurable interval set (default m2–P8), ascending / descending, melodic / harmonic, persisted across sessions. |
| Metronome (节拍器) | 30–240 BPM with preset tempos, time signatures, accented downbeat, tap tempo, beat lights, and a rhythm check that reports how early or late each key press is (ms, against half or quarter beats), with settings persisted across sessions. |

When the keyboard has a MIDI input port, the app plays reference tones and accompaniment on the keyboard itself (on MIDI channel 2 with Soft-Thru loopback filtering so echoed notes are never misread as player input); otherwise it uses a built-in sampled upright piano whose streaming `AudioTrack` suspends automatically when idle to save power.

While the app is in the foreground the screen stays on, so it never times out mid-practice; leaving the app or pressing the power button turns it off as usual.

## Requirements

- An Android 13 (API 33) or newer phone or tablet.
- Optional: a MIDI keyboard over USB (USB-C OTG) or Bluetooth LE MIDI.

## Install

Debug APKs are published on the [Releases](https://github.com/nimrc/piano-practice/releases) page, or build it from source as below.

## Build

Requires JDK 17 and the Android SDK (compileSdk 37, minSdk 33). Release builds enable R8 code minification and resource shrinking. The Gradle wrapper fetches everything else.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease      # minified release APK (R8 + resource shrinking)
./gradlew testDebugUnitTest    # unit tests for the practice logic
```

### UI Testing

Instrumented Jetpack Compose UI tests live under `app/src/androidTest/java/com/nimrc/piano/ui/`. Run them against a connected device or emulator with Gradle, or use the helper script which boots a headless AVD automatically when no device is attached:

```sh
./gradlew connectedDebugAndroidTest
./scripts/ui-test.sh
```

### Testing without a keyboard

The on-screen keyboard is multi-touch. Debug builds also accept raw MIDI bytes over adb, through the same parser as a real keyboard:

```sh
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'90 3C 64'"   # C4 on
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'B0 40 7F'"   # sustain down
# A timed sequence (+ms pauses), started when the running metronome reaches beat 4 (after a 4/4 count-in):
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es beat 3.98 --es seq "'90 48 64,+600,80 48 00,+400,90 4A 64,+600,80 4A 00'"
```

## Release

Push a tag on a `main` commit and CI builds and publishes it. The tag's version must match `versionName` in `app/build.gradle.kts`.

```sh
git tag v0.4.1-debug.1 && git push origin v0.4.1-debug.1   # pre-release "0.4.1 debug build 1", assembleDebug
git tag v0.4.1 && git push origin v0.4.1                   # release "0.4.1", assembleRelease, marked latest
```

The APK is attached as `piano-practice-<tag without v>.apk`, with notes listing the PRs merged since the previous tag. Both build types are signed with the debug key stored in the `DEBUG_KEYSTORE_BASE64` secret, so new builds install over old ones. Pull requests run the unit tests and both builds and upload the APKs as workflow artifacts.

A stable tag also publishes to <https://dl.nimrc.com> (R2 bucket `piano-practice-downloads`, through R2's S3 API with the `R2_ACCESS_KEY_ID`, `R2_SECRET_ACCESS_KEY` and `CLOUDFLARE_ACCOUNT_ID` secrets): `piano-practice-<version>.apk` (cached for a year), then `piano-practice.apk`, a link that always points at the newest release, then `latest.json` (both cached for 5 minutes). `latest.json` is written by `scripts/release-manifest.sh` and is attached to the GitHub release too: `versionCode`, `versionName`, `url`, `sha256`, `size`, `minSdk` and `notes.en` / `notes.zh`. The notes come from `release-notes/<version>.en.txt` and `release-notes/<version>.zh.txt` when those files exist; without the English file they are the titles of the merged PRs from GitHub's generated notes. Debug tags never touch it.

### Update check

When the app comes to the foreground it fetches `https://dl.nimrc.com/latest.json`, at most once a day (`update/Updates.kt`). If its `versionCode` is higher than the installed one, a sheet shows the new version and its notes in the device language (Chinese, else English), with 下载, which opens the APK in the browser so the system installer updates over the app, and 跳过此版本, which keeps that version from prompting again. Closing the sheet hides it until the next launch. 设置 → 关于 → 检查更新 checks on demand. Failed automatic checks stay silent. The app never installs anything itself, so it needs no `REQUEST_INSTALL_PACKAGES`. `versionCode` must rise with every stable release (it counts 1, 2, 3…).

## Architecture

Kotlin and Jetpack Compose, one module (`app/`), sources under `app/src/main/java/com/nimrc/piano/`.

| Package | Role |
| --- | --- |
| `midi/` | `MidiController` uses `android.media.midi.MidiManager`: lists devices, opens the first USB (then Bluetooth) device with an output port, reconnects on hot-plug, and opens the device's input port when it has one. `MidiParser` handles running status, real-time bytes and SysEx; note-on with velocity 0 is note-off; CC64 drives `HeldNotes`. `BleMidiScanner` scans for the BLE MIDI service and hands the device to `MidiManager.openBluetoothDevice`. |
| `audio/` | `AudioEngine` owns one streaming `AudioTrack` whose writer thread renders every sample (and suspends automatically when idle), so metronome clicks and piano notes land on exact frames. `AudioTrack.getTimestamp` maps frames to `System.nanoTime`, the clock MIDI events are stamped with; that is how key presses are compared with beats and how tempo-mode following works. `Player` plays the app's own notes at absolute times, over MIDI channel 2 (with Soft-Thru loopback filtering) when the keyboard has MIDI in, else on the sampled piano (`PianoSamples`); a small additive synth stands in while the samples load. |
| `practice/` | Pure Kotlin, unit-tested: `SightReadingSession` (single notes, dyads, triads, key signatures), `IntervalQuiz`, `WaitFollower` / `ElasticFollower` / `TempoFollower` (score following over repeats and time-signature changes, timing tolerance, 按足拍数 holds, and optional `HoldChecker` in tempo modes), `Accompaniment`, `Scoring` (pass scores, heat map, hardest measure, speed ladder), `Recording` (recording, replay, SMF writer), `PracticeStore` (async atomic per-piece JSON, imported MusicXML library and global practice stats under `filesDir/practice`), `Rhythm`, `TapTempo`. |
| `score/` | `MusicXml` reads .musicxml / .xml / .mxl; `ScoreWeb` bridges the score `WebView` (including measure tap callbacks, printed `MeasureNumbers`, compact-height title hiding, and height-fitted zoom reporting); `HandsWeb` hosts the 3D robot hands and reports planning state. |
| `course/` | `Course` lists the built-in books (`Book`) and externally imported `.zip` packs (`CoursePacks`), reads `index.json`, groups entries into headings and computes course progress and review picks (`reviewEntry`). |
| `music/` | Spelled notes, staff geometry, intervals spelled by number (C + m3 = E♭), chord names. |
| `update/` | `UpdateManifest` parses and checks `latest.json`; `UpdateChecker` fetches it at most daily and remembers a skipped version (see [Update check](#update-check)). |
| `ui/` | The look is specified in [`DESIGN.md`](DESIGN.md) (Slate, dark by default). Components come from [COUI](https://github.com/suqi8/coui), themed from `ui/theme/Tokens.kt`; liquid glass is used only on the floating top bar, side rail and sheets (`ui/Glass.kt`), never over the score or keys. `PianoApp` is the shell. `GrandStaff` draws notes, chords and intervals on a Compose `Canvas`. |

Scores are rendered by [OpenSheetMusicDisplay](https://opensheetmusicdisplay.org/) 2.3.1, bundled in `app/src/main/assets/osmd/` and loaded offline in a `WebView` (`score.html`, `score.js`). The page only renders, moves the cursor and colours notes; all following logic lives in Kotlin.

## Content

### Robot hands

The demo's corner animation is a small web page (`web/hands`, built into `app/src/main/assets/hands`) around the fingering, motion planning and hand model of Chris Simpkins's mechanical-pianist. `score/HandsWeb.kt` hosts the page through `WebViewAssetLoader`, exposes planning status (`指法规划中…`) while fingering is being solved, and also supports wait-mode hand-shape preview (`看当前手型`). Settings (设置) → 示范时显示机器手 (on by default) turns it off; the demo then plays as usual with nothing over the score.

### Piano sound

`app/src/main/assets/piano/` holds FreePats' [Upright Piano KW](http://freepats.zenvoid.org/Piano/acoustic-grand-piano.html#UprightKW), a Kawai upright recorded in a living room (CC0): two velocity layers, a recording every two or three semitones, as mono Ogg Vorbis with a `manifest.json` (1.5 MB). `PianoSamples` decodes them once at startup with `MediaCodec` into 16-bit PCM (about 33 MB) and picks the nearest recording for each note, pitch-shifting by resampling. `AudioEngine` crossfades the two layers by velocity, darkens soft notes with a lowpass, lets the dampers fall more slowly in the bass and leaves F6 and above undamped.

To rebuild the samples, or use another SoundFont 2 piano:

```sh
uv run tools/piano/sf2_to_samples.py <file.sf2> app/src/main/assets/piano
```

It mixes each note to mono, evens out levels along the keyboard, unrolls the bass sustain loops into decaying tails and cuts each tail where it has died away (at most 10 s, which bounds memory).

### Bundled scores

`tools/gen_scores.py` writes `app/src/main/assets/scores/`: Twinkle Twinkle, Mary Had a Little Lamb, Ode to Joy, Petzold's Minuet in G (simplified left hand), a C major warm-up, Jingle Bells (chorus), We Wish You a Merry Christmas, Santa Claus Is Comin' to Town (first 16 bars, our own beginner arrangement) and Rudolph the Red-Nosed Reindeer (our own beginner arrangement). Edit the token lists there and rerun `python3 tools/gen_scores.py`.

The Entertainer (simplified) is converted from `tools/entertainer/the_entertainer.mid` with music21: `uv run tools/entertainer/convert.py`. The script's docstring lists the notation choices.

### Beyer Op. 101

`app/src/main/assets/scores/beyer/` holds Beyer's *Vorschule im Klavierspiel* Op. 101 as MusicXML with an `index.json`: the preparatory drills, Nos. 1–109 and the scale studies of the appendix, with the teacher's secondo as a separate `Teacher` part. They were transcribed from the public-domain Edition Peters scan (IMSLP #81208), with Audiveris OMR as a cross-check. Sources live in `tools/beyer/src/`; [`tools/beyer/README.md`](tools/beyer/README.md) covers the format, validation (`tools/course/validate.py`, `CourseScoresTest`) and the list of doubtful spots. The build, validate and render scripts in `tools/course/` are shared by every book.

### Thompson, Easiest Piano Course Part One (小汤1)

`app/src/main/assets/scores/thompson1/` holds the playable pieces of the 1955 Willis edition (29 entries: every titled piece plus the two playing exercises of the last work sheet), with the printed accompaniment as the `Teacher` part. They were transcribed from the owner's scan of a used copy and are **not public domain** (US copyright until 2050). Sources are in `tools/thompson1/src/`; [`tools/thompson1/README.md`](tools/thompson1/README.md) covers the conventions and the doubtful spots.

### Thompson, Easiest Piano Course Part Two (小汤2)

`app/src/main/assets/scores/thompson2/` holds 91 entries from the Chinese edition of Part Two (36 pieces and 55 exercises). 13 entries include the printed accompaniment as the `Teacher` part; 45 are for one hand. They were transcribed from the owner's own copy of the Chinese edition and are **not public domain** in the US (copyright until 2050).

## License

The source code is released under the [MIT License](LICENSE).

Bundled third-party material keeps its own license:

| Material | Location | License |
| --- | --- | --- |
| OpenSheetMusicDisplay | `app/src/main/assets/osmd/` | BSD 3-Clause ([LICENSE.txt](app/src/main/assets/osmd/LICENSE.txt)) |
| FreePats Upright Piano KW samples | `app/src/main/assets/piano/` | CC0 |
| Beyer Op. 101 transcriptions | `app/src/main/assets/scores/beyer/` | Public domain |
| Thompson Part One transcriptions | `app/src/main/assets/scores/thompson1/` | © 1955 The Willis Music Co., private use |
| Thompson Part Two transcriptions | `app/src/main/assets/scores/thompson2/` | © 1955 The Willis Music Co.; Chinese edition 上海音乐出版社, private use |
| COUI (dependency, not bundled in source) | — | Apache 2.0 |
