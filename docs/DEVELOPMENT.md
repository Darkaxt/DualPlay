# Building and testing DualPlay

Open work is in the [GitHub issues](https://github.com/Darkaxt/DualPlay/issues). Requirements are in
[spec.md](spec.md), and the `stage*-results.md` files hold the measurements and root causes.

## Build

1. Clone with submodules: `runtime/LibretroDroid` (our runtime fork, branch `dualplay`) and `external/DualScreenDex`.
2. Run `npm ci` in `external/DualScreenDex/companion-web`. The DualDex module builds its web UI from there, and
   `node_modules` is not in git. Repeat it when a submodule update changes `package-lock.json`.
3. Build with `:app:assembleDebug`. The unit tests are `:app:testDebugUnitTest`.

`tools/write_readiness.py` writes the build receipt that the maintainer's build queue asks for. Each `--check` is a
separate attempt and has to be run with exactly that task.

Things to know:

- The DualDex modules are included as projects of this build, not through `includeBuild`: the two repositories use
  different Android Gradle Plugin versions, which cannot share a composite build. When a submodule update adds a
  `libs.` alias, add it to `gradle/libs.versions.toml` here.
- The Compose BOM needs `compileSdk` 37.1 (`release(37) { minorApiLevel = 1 }`).
- NDK 27 needs explicit `<functional>` includes in LibretroDroid's C++ sources.
- When the Gradle wrapper changes, change it here and in the fork, together with `distributionSha256Sum`. The oboe
  sample wrappers in the fork are vendored and nothing builds them.
- The native cores and librashader come from the `native-libs` workflow. Their hashes are in `cores/README.md`.

## Test on a device

Debug builds take their instructions from intent extras, so no input has to be injected.

`MainActivity`:

| Extra | Effect |
| --- | --- |
| `screen` | Opens a system (`gb`, `gbc`, `gba`, `nds`), `settings:<core>` or `account` |
| `autoLaunch` | Starts the first game whose file name contains this text |
| `selfTest` | Comma-separated steps passed on to the game |

`selfTest` steps: `states`, `menu`, `settings`, `scope`, `resolve`, `saveGame`, `saveCore`, `shader:<preset>`,
`shader:none`, `netcmd`, `dualdex`, `recreate`, `wait`, `quit`. Results are in logcat under the tag `DualPlay`.

```
adb shell am start -W -n dev.darkaxt.dualplay/.MainActivity --es screen gba --es autoLaunch 'Unbound' --es selfTest dualdex,dualdex
```

External launches go through `launch/LaunchActivity`; see [launch-contract.md](launch-contract.md).

Rules:

- Never read or write RetroArch's folders. DualPlay's battery saves are in `DualPlay/saves/<core>` on shared storage.
- Send no gameplay input over adb. Checks that need playing are done by hand.
- Force-stop the app and put the displays to sleep when a batch ends.
- Do not clear the device's shared logcat; filter by process id instead.

Traps:

- **The displays must be awake.** Asleep, the GL surface is never created: the game loads but draws no frame,
  `selfTest` never starts and screenshots are black. Check `dumpsys power` for `mWakefulness=Awake` before trusting a
  run. On 2026-12-05 `KEYCODE_WAKEUP` did not wake the Thor.
- The app needs all-files access to read ROMs from the SD card.
- Files pushed with adb into `Android/data` are not visible to the app. Copy them into its private `files/` with
  `run-as`.
- Android's `getLoopbackAddress()` can return `::1`. The network command server binds `127.0.0.1` explicitly.
- Do not start the standalone DualDex app during a game: it takes the focused display, and the controller with it.
- The first DualDex catalog build for a ROM takes about 2.5 minutes. Later launches reach ACTIVE in about 6 seconds.
