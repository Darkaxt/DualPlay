# DualPlay launch contract, version 1

The way another app (G-Shop first) starts a game in DualPlay. It covers spec R6.1. The code is in
`app/src/main/java/dev/darkaxt/dualplay/launch/`.

## Intent

| Field | Value |
| --- | --- |
| Component | `dev.darkaxt.dualplay/.launch.LaunchActivity` (explicit is recommended) |
| Action | `dev.darkaxt.dualplay.action.LAUNCH_GAME` |
| Data | The ROM: `content://…` with `FLAG_GRANT_READ_URI_PERMISSION`. `file://` is accepted only when DualPlay has all-files access; Android blocks `file://` between apps, so it is for shell tests |
| `dev.darkaxt.dualplay.extra.CONTRACT_VERSION` | int, required, `1`. A decimal string is accepted too |
| `dev.darkaxt.dualplay.extra.SYSTEM` | string, required: `gb`, `gbc`, `gba` or `nds` (ES-DE folder names) |
| `dev.darkaxt.dualplay.extra.CORE` | string, required. Must be the core DualPlay pins for that system: `gambatte` (gb, gbc), `mgba` (gba), `melondsds` (nds) |
| `dev.darkaxt.dualplay.extra.TITLE` | string, optional, up to 120 characters. Names the save file and per-game settings. If absent, the ROM's file name without its extension is used, which is what DualPlay's own library uses, so the same file shares one save either way |
| `dev.darkaxt.dualplay.extra.GAME_ID` | string, optional, opaque. Logged only |

The ROM may be a plain ROM with one of the core's extensions, or a `.zip`/`.7z` that holds one. Its name comes from
the provider's `OpenableColumns.DISPLAY_NAME`, or else from the URI's last segment.

## What DualPlay does

1. It validates every field before reading anything.
2. A `content://` ROM is copied into DualPlay's cache, replacing the previous launch's copy. Archives are extracted
   into the extraction cache that the library also uses. DualPlay never writes to the caller's storage, and it does
   not keep the URI or the grant after the copy.
3. The game starts on the top display, with DualDex on the bottom for GB/GBC/GBA, as a library launch does. Saves go to
   `/storage/emulated/0/DualPlay/saves/<core>/<title>.srm`.

The caller should not pass a companion app for the bottom display. DualPlay owns that display while a game runs.

## Results and errors

A rejected launch shows its error code and message on screen, and the player closes it with B or Close. With
`startActivityForResult`, the caller gets `RESULT_CANCELED` and these extras:

- `dev.darkaxt.dualplay.extra.ERROR`: the error code;
- `dev.darkaxt.dualplay.extra.ERROR_MESSAGE`: the message.

An accepted launch returns `RESULT_OK` as the game starts. That is acceptance, not proof that the ROM booted.

| Code | Meaning |
| --- | --- |
| `missing_version`, `unsupported_version` | Version absent, or not 1 |
| `missing_rom`, `unsupported_scheme` | No intent data, or not `content`/`file` |
| `missing_system`, `unknown_system` | System absent or unknown (ids are lower case) |
| `missing_core`, `unknown_core`, `core_mismatch` | Core absent, unknown, or not the one DualPlay pins for the system |
| `invalid_title` | Title over 120 characters |
| `unsupported_format` | The ROM name has no extension for that core or archive |
| `permission_denied` | No read grant on the URI |
| `unreadable_rom` | The provider or file could not be read |
| `no_rom_in_archive` | The archive holds no ROM for that core |
| `no_storage_access` | `file://` without all-files access |

Later versions will add fields without changing these. A caller can check which version is installed by trying v1
and reading `unsupported_version`.

## Example (shell, for testing)

```
adb shell am start -n dev.darkaxt.dualplay/.launch.LaunchActivity -a dev.darkaxt.dualplay.action.LAUNCH_GAME \
  -d 'file:///storage/emulated/0/ROMs/gba/Game.gba' --ei dev.darkaxt.dualplay.extra.CONTRACT_VERSION 1 \
  --es dev.darkaxt.dualplay.extra.SYSTEM gba --es dev.darkaxt.dualplay.extra.CORE mgba
```

## Kotlin (G-Shop side)

```kotlin
val intent = Intent("dev.darkaxt.dualplay.action.LAUNCH_GAME")
    .setClassName("dev.darkaxt.dualplay", "dev.darkaxt.dualplay.launch.LaunchActivity")
    .setDataAndType(romUri, "application/octet-stream")
    .putExtra("dev.darkaxt.dualplay.extra.CONTRACT_VERSION", 1)
    .putExtra("dev.darkaxt.dualplay.extra.SYSTEM", "gba")
    .putExtra("dev.darkaxt.dualplay.extra.CORE", "mgba")
    .putExtra("dev.darkaxt.dualplay.extra.TITLE", "Pokemon Unbound")
    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
intent.clipData = ClipData.newRawUri("ROM", romUri)
context.startActivity(intent)
```
