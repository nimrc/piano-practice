# piano-practice

Beginner piano practice app for Android with USB MIDI input. It replaces the microphone-based staff trainer page (minis `k8s/home/manifests/staff/`): every input is MIDI or the on-screen keyboard; there is no pitch detection.

| Tab | What it does |
| --- | --- |
| 实时 | Sounding keys (chords too, sustain pedal honoured) on the grand staff, the keyboard, note names (C D E or do re mi), chord name, staff position in words |
| 识谱 | Random target notes on treble / bass / grand staff within a chosen range, optional accidentals; wrong keys shown in red, accuracy, streak and reaction time |
| 跟弹 | MusicXML (.musicxml / .xml / .mxl, or five bundled public-domain pieces) rendered with OpenSheetMusicDisplay; wait mode or tempo mode with metronome count-in; left / right / both hands; loop a measure range; wrong and missed notes marked on the score |
| 音程 | Play the second note of a named interval, name the interval shown on the staff (buttons or play both keys), or identify an interval by ear; configurable interval set (default m2–P8), up / down, melodic / harmonic |
| 节拍器 | 30–240 BPM, time signature, accented downbeat, tap tempo, beat lights, rhythm check (early / late in ms against the beat, half or quarter beat) |

## Build

JDK 17 and the Android SDK (compileSdk 37). The Gradle wrapper fetches everything else.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # unit tests for the practice logic
```

## How it fits together

- `midi/` — `MidiController` uses `android.media.midi.MidiManager`: lists devices, opens the first USB (then Bluetooth) device that has an output port, reconnects on hot-plug, and opens the device's input port when it has one so reference tones play on the keyboard itself. `MidiParser` handles running status, real-time bytes and SysEx; note-on with velocity 0 is note-off; CC64 drives `HeldNotes`. `BleMidiScanner` scans for the BLE MIDI service and hands the device to `MidiManager.openBluetoothDevice`.
- `audio/AudioEngine` — one streaming `AudioTrack`; its writer thread renders every sample, so metronome clicks and synth notes land on exact frames. `AudioTrack.getTimestamp` maps frames to `System.nanoTime`, the clock MIDI events are stamped with, which is how key presses are compared with beats and how tempo-mode following works. The synth is the fallback voice when the keyboard has no MIDI in.
- `practice/` — pure Kotlin, unit-tested: `SightReadingSession`, `IntervalQuiz`, `WaitFollower` / `TempoFollower` (score following), `Rhythm`, `TapTempo`.
- `music/` — spelled notes, staff geometry ported from `staff.js`, intervals spelled by number (C + m3 = E♭), chord names.
- `ui/GrandStaff` draws single notes, chords and intervals with Compose `Canvas` using the web page's geometry; scores use OpenSheetMusicDisplay 2.3.1 bundled in `app/src/main/assets/osmd/` and loaded offline in a `WebView` (`score.html`, `score.js`). The page only renders, moves the cursor and colours notes; following logic lives in Kotlin.

## Bundled scores

`tools/gen_scores.py` writes `app/src/main/assets/scores/` (Twinkle Twinkle, Mary Had a Little Lamb, Ode to Joy, Petzold's Minuet in G with a simplified left hand, a C major warm-up). Edit the token lists there and rerun `python3 tools/gen_scores.py`.

## Testing without a keyboard

The on-screen keyboard is multi-touch. Debug builds also accept raw MIDI bytes over adb, through the same parser as a real keyboard:

```sh
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'90 3C 64'"   # C4 on
adb shell am broadcast -n com.nimrc.piano/.DebugMidiReceiver --es hex "'B0 40 7F'"   # sustain down
```
