# DualPlay

Console-first libretro frontend for dual-screen Android handhelds (AYN Thor first). The game runs on the
top display through our LibretroDroid fork; DualDex runs on the bottom display and reads core memory
in-process.

It plays GB, GBC, GBA and DS games. There are no releases yet. See the [specification](docs/spec.md), how to
[build and test](docs/DEVELOPMENT.md), and the [open work](https://github.com/Darkaxt/DualPlay/issues).

```
git clone --recurse-submodules https://github.com/Darkaxt/DualPlay.git
```

Licence: GPL-3.0 (see LICENSE). Bundled cores keep their own licences (see `cores/README.md`).
