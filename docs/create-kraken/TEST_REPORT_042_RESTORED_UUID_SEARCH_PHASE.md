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
