# Stage 5: G-Shop launch contract

Spec R6.1: an explicit, versioned, validated intent (ROM URI + system + core + optional game id) that rejects unknown
cores with a clear error. Acceptance (spec section 4): G-Shop launches a ROM into DualPlay with the named core.

## Split

- **DualPlay (this repo, done):** contract v1, documented in `docs/launch-contract.md`. `launch/LaunchContract.kt`
  validates the intent; `launch/LaunchActivity.kt` copies a `content://` ROM into the cache, extracts archives
  (the extraction is cached by the SHA-256 of the copied bytes), shows rejections with their code and returns them as
  result extras, then hands off to `GameActivity` as a library launch does.
- **G-Shop (Darkaxt/G-Shop, G-Shop thread):** a DualPlay handoff beside its RetroArch one: its owned-ROM
  `content://` URI with a read grant, system + core from the table in the contract, no bottom-display companion.
  Tracked as D-GSHOP-1.

## Results (2026-12-05)

- JVM: `LaunchContractTest` 9/9 (version, scheme, system, core, mismatch, title, ROM-name checks).
- Thor b30–b36 (shell launches; evidence `docs/evidence/stage5-thor-launch.txt`):
  - `file://` 7z: accepted, extracted, `Loading … with core mgba`, DualDex host started.
  - `content://media/external/file/<id>` (MediaStore, provider display name): copied, extracted (16.7 s first time),
    loaded; the second launch reused the extraction (655 ms, then 211–620 ms), the copied archive is removed.
  - `--es CORE gambatte` for gba: rejected `core_mismatch` with the expected message.
  - The first shell attempt passed an empty media id and was rejected `unsupported_format` ("no file name"); the
    fallback no longer cuts provider names at `:` and the chosen name is logged.
- Not verified: the panels stayed asleep through every run (D-WAKE-1), so no frame rendered and DualDex attach through
  the contract was not observed.
