# 弹奏显谱 (staff view)

A web page that shows on a grand staff what is played on a MIDI keyboard, for a computer with a
USB piano. Each key appears as a note, keys struck within 50 ms of each other as one chord (the
app's `midi/Onsets.kt` window), left to right in the order played, wrapping onto a new line when
one fills. Only pitch and order are shown: there is no tempo, so no rhythm or note lengths. Middle
C and up go on the treble staff, the rest on the bass staff. Black keys are spelled with sharps
or, with 降号 ♭, flats (remembered in `localStorage`). 清空 clears the staff; the last 240 notes or
chords are kept.

Keys come from every Web MIDI input (Note On; velocity 0 counts as a release; Active Sensing and
other system bytes are ignored). The page never opens an output, so nothing is sent to the
keyboard. Without a keyboard, click the on-screen keys or type A W S E D F T G Y H U J K O L P ; '
(Z / X shift the octave). Notes are engraved with [VexFlow](https://www.vexflow.com/) 5 and its
bundled Bravura font, so the page works offline.

```sh
npm ci
npm start        # http://localhost:5179/, opened in Chrome on a Mac
npm test         # chord grouping, spelling, MIDI parsing
npm run build    # typecheck, then a static build in dist/
```

Web MIDI needs Chrome or Edge (Chrome asks once for MIDI access). Safari has no Web MIDI;
Firefox only offers it through a site-permission add-on. The page says so when the browser has
none, and the on-screen keyboard still works.
