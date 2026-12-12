# 识谱 for the browser

The app's 识谱 (sight reading) tab as a web page, for practising at a computer with a USB MIDI
keyboard. It follows `practice/SightReading.kt`: single notes, dyads or triads on the treble, bass
or grand staff, seven major key signatures, optional accidentals, a chosen range, 显示音名 hints,
跳过, and accuracy, streak and reaction time. Options are kept in the browser's `localStorage`.

Keys come from every Web MIDI input (Note On, velocity 0 counts as a release; Active Sensing and
other system bytes are ignored). The page never opens an output, so nothing is sent to the
keyboard. Without a keyboard, click the on-screen keys or type A W S E D F T G Y H U J K O L P ; '
(Z / X shift the octave). Notes are engraved with [VexFlow](https://www.vexflow.com/) 5 and its
bundled Bravura font, so the page works offline.

```sh
npm ci
npm start        # http://localhost:5179/, opened in Chrome on a Mac
npm test         # drill logic and MIDI parsing
npm run build    # typecheck, then a static build in dist/
```

Web MIDI needs Chrome or Edge (Chrome asks once for MIDI access). Safari has no Web MIDI;
Firefox only offers it through a site-permission add-on. The page says so when the browser has
none, and the on-screen keyboard still works.
