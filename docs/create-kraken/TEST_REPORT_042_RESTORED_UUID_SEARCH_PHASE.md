# Test Report 042 — initialize search phase after entity UUID restoration

## Finding

Build #165 made each root search sweep use a UUID-derived phase. The phase was stored in a final field initialized in the entity constructor. Minecraft can construct an entity and then restore its saved UUID from NBT, so a constructor-cached phase is not guaranteed to correspond to the restored entity UUID after loading.

## Correction

- The cached phase is no longer initialized in the constructor.
- `updateSearchYaw()` lazily computes it on the first server search tick, after the entity has been loaded and its UUID restored.
- The phase remains cached for the lifetime of that entity instance, so no repeated hash/UUID calculation occurs each tick.
- Search arc (±48 degrees), 180-tick period, target-focus override and capture-phase yaw lock are unchanged.
- This does not change physics, target selection, memory, collision or capture.

## Verification boundary

Build #167 must pass GitHub Actions. Runtime check: save/reload two tentacles, then confirm that their idle scan phase remains tied to their restored entity UUIDs and that the first sweep begins smoothly from the current root heading. No in-game result is claimed here.


## Build #167 Actions and artifact verification

Build #167: **GitHub Actions SUCCESS**; code commit `08e39d403f61f2d281b34e5bfd8c78ba892ccf9a`; run [46751198838](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46751198838); artifact ID `15542932091`; ZIP SHA-256 `ca54495395a4803fc1b5dffb40ccfe7de0c48d4dd82f687c826747f76fe214b5`; mod JAR SHA-256 `27ca1c57f979e87ecb52317fca7d0bb26e13a392a1ce1b9f772805b554d379b1`; sources JAR SHA-256 `68ec08aa45e45804547619e490f0f679dfb8511d4630b79782556c528137c5e5`. CI proves compile/package, not Minecraft runtime acceptance.

The ZIP and mod JAR were downloaded and hashed. Bytecode inspection confirms the phase computation occurs in `updateSearchYaw()` behind a one-time initialization flag and calls `getUUID()` there, after entity construction/load.
