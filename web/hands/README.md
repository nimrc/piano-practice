# Robot hands (demo corner)

The overhead robot-hands animation shown in 跟弹 during 示范. `src/main.ts` turns the app's
score into mechanical-pianist's `Score` (hands from the staves, printed fingering as finger
overrides), plans it in a worker (`src/plan.worker.ts`, cached in IndexedDB), and draws only the
keys and the two hands from one camera above the player, with the finger number over each key
being played. Everything else comes from mechanical-pianist, which the build expects in `vendor/mechanical-pianist/` (not in this repository).

```sh
npm install
npm run build   # typechecks, then writes app/src/main/assets/hands/
```

The built files are committed, so the Android build does not need Node. The app loads the page
through `WebViewAssetLoader` (`score/HandsWeb.kt`) and drives it with `hands.load`, `hands.play`,
`hands.stop` and `hands.seek`.
