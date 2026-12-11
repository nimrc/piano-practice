# piano-practice

Beginner piano practice app for Android with USB MIDI input. It replaces the microphone-based staff trainer page (minis `k8s/home/manifests/staff/`): every input is MIDI or the on-screen keyboard; there is no pitch detection.

| Tab | What it does |
| --- | --- |
| 实时 | Sounding keys (chords too, sustain pedal honoured) on the grand staff, the keyboard, note names (C D E or do re mi), chord name, staff position in words |
| 识谱 | Random target notes on treble / bass / grand staff within a chosen range, optional accidentals; wrong keys marked ✗ (colour plus shape), accuracy, streak and reaction time |
| 跟弹 | MusicXML (.musicxml / .xml / .mxl, or the bundled pieces) rendered with OpenSheetMusicDisplay; wait mode or tempo mode with metronome count-in; left / right / both hands, the app playing the other hand and any teacher part (own volume / mute); loop a measure range; 示范 plays the piece with the cursor and, in a corner, robot hands seen from above with the finger over each key (printed fingering where the score has it); speed in percent of the target with 渐进提速 (start 60%, +5% after a pass ≥ 90); every pass scored (音准 / 节奏), per-measure heat map, 练难点 loops the worst measure; passes recorded for replay and .mid export |
| 拜厄 | Beyer Op.101 course from `assets/scores/beyer/index.json`: every exercise with key, time, focus and progress (未开始 / 练习中 / 已过关, best score, tempo reached), 继续 jumps to the current one, 已学到 marks earlier ones passed; pass criteria in settings |
| 音程 | Play the second note of a named interval, name the interval shown on the staff (buttons or play both keys), or identify an interval by ear; configurable interval set (default m2–P8), up / down, melodic / harmonic |
| 节拍器 | 30–240 BPM, preset tempos (60–120), time signature, accented downbeat, tap tempo, beat lights, rhythm check (early / late in ms against the beat, half or quarter beat) |

## Build

JDK 17 and the Android SDK (compileSdk 37, minSdk 36: Android 16 or newer). The Gradle wrapper fetches everything else.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # unit tests for the practice logic
```

## How it fits together

- `midi/` — `MidiController` uses `android.media.midi.MidiManager`: lists devices, opens the first USB (then Bluetooth) device that has an output port, reconnects on hot-plug, and opens the device's input port when it has one so reference tones play on the keyboard itself. `MidiParser` handles running status, real-time bytes and SysEx; note-on with velocity 0 is note-off; CC64 drives `HeldNotes`. `BleMidiScanner` scans for the BLE MIDI service and hands the device to `MidiManager.openBluetoothDevice`.
- `audio/AudioEngine` — one streaming `AudioTrack`; its writer thread renders every sample, so metronome clicks and piano notes land on exact frames. `AudioTrack.getTimestamp` maps frames to `System.nanoTime`, the clock MIDI events are stamped with, which is how key presses are compared with beats and how tempo-mode following works. The piano voice (sampled, see below) is used when the keyboard has no MIDI in; a small additive synth stands in while the samples load or if they cannot.
- `practice/` — pure Kotlin, unit-tested: `SightReadingSession`, `IntervalQuiz`, `WaitFollower` / `TempoFollower` (score following over repeats and time-signature changes), `Accompaniment` (what the app plays and when), `Scoring` (pass scores, heat map, hardest measure, speed ladder), `Recording` (pass recording, replay, SMF writer), `PracticeStore` (per-piece JSON under `filesDir/practice`), `Rhythm`, `TapTempo`.
- `course/Beyer` — reads `scores/beyer/index.json` and works out course progress.
- `audio/Player` — the app's own notes at absolute times: on the keyboard over MIDI when it has MIDI in, else on the sampled piano.
- `music/` — spelled notes, staff geometry ported from `staff.js`, intervals spelled by number (C + m3 = E♭), chord names.
- `ui/` — the look is specified in [`DESIGN.md`](DESIGN.md) (Slate, dark by default). Components come from [COUI](https://github.com/suqi8/coui) (`io.github.suqi8.coui.kmp`), themed from `ui/theme/Tokens.kt`; liquid glass (coui-blur `textureBlur`) is used only on the floating top bar, side rail and sheets (`ui/Glass.kt`), never over the score or keys. `PianoApp` is the shell; each page puts its few playing-time controls in the top bar with `TopBarActions` and the rest in a glass sheet.
- `ui/GrandStaff` draws single notes, chords and intervals with Compose `Canvas` using the web page's geometry; scores use OpenSheetMusicDisplay 2.3.1 bundled in `app/src/main/assets/osmd/` and loaded offline in a `WebView` (`score.html`, `score.js`). The page only renders, moves the cursor and colours notes; following logic lives in Kotlin.

## Robot hands

The demo's corner animation is a small web page (`web/hands`, built into `app/src/main/assets/hands`) around the fingering, motion planning and hand model of Chris Simpkins's mechanical-pianist, vendored in `web/hands/vendor` for personal use only (that repository has no licence; see `web/hands/vendor/README.md`). `score/HandsWeb.kt` hosts it in a `WebView` served by `WebViewAssetLoader`, sends the piece when it opens (planned once at the target tempo, cached in IndexedDB) and starts it with the demo. 练习选项 → 示范时显示机器手 turns it off.

## Piano sound

`app/src/main/assets/piano/` holds FreePats' [Upright Piano KW](http://freepats.zenvoid.org/Piano/acoustic-grand-piano.html#UprightKW), a Kawai upright recorded in a living room (CC0): two velocity layers, a recording every two or three semitones, as mono Ogg Vorbis with a `manifest.json` (1.5 MB). `audio/PianoSamples` decodes them once at startup with `MediaCodec` into 16-bit PCM (about 33 MB) and picks the recording for each note; the notes in between are pitch-shifted by resampling. `AudioEngine` crossfades the two layers by velocity, darkens soft notes with a lowpass, lets the dampers fall more slowly in the bass and leaves F6 and above undamped. The converter and the playback follow the mechanical-pianist project's.

To rebuild the files, or use another SoundFont 2 piano: `uv run tools/piano/sf2_to_samples.py <file.sf2> app/src/main/assets/piano`. It mixes each note to mono, evens out levels along the keyboard, unrolls the bass sustain loops into decaying tails and cuts each tail where it has died away (at most 10 s, which bounds memory).

## Bundled scores

`tools/gen_scores.py` writes `app/src/main/assets/scores/` (Twinkle Twinkle, Mary Had a Little Lamb, Ode to Joy, Petzold's Minuet in G with a simplified left hand, a C major warm-up). Edit the token lists there and rerun `python3 tools/gen_scores.py`.

The Entertainer (simplified) is converted from `tools/entertainer/the_entertainer.mid` with music21: `uv run tools/entertainer/convert.py`. The script's docstring lists the notation choices.

## Beyer Op. 101

`app/src/main/assets/scores/beyer/` holds Beyer's *Vorschule im Klavierspiel* Op. 101 as MusicXML with an `index.json` (preparatory drills, Nos. 1–109 and the scale studies of the appendix, teacher secondo as a separate `Teacher` part). They were transcribed from the public-domain Edition Peters scan (IMSLP #81208) with Audiveris OMR as a cross-check. Sources live in `tools/beyer/src/`; `tools/beyer/README.md` covers the format, the validation (`tools/beyer/validate.py`, `BeyerScoresTest`) and the list of doubtful spots. `app/src/test/resources/beyer/` has small samples in the same format for the course-page tests.

## Testing without a keyboard

The on-screen keyboard is multi-touch. Debug builds also accept raw MIDI bytes over adb, through the same parser as a real keyboard:

```sh
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'90 3C 64'"   # C4 on
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'B0 40 7F'"   # sustain down
# A timed sequence (+ms pauses), started when the running metronome reaches beat 4 (after a 4/4 count-in):
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es beat 3.98 --es seq "'90 48 64,+600,80 48 00,+400,90 4A 64,+600,80 4A 00'"
```
