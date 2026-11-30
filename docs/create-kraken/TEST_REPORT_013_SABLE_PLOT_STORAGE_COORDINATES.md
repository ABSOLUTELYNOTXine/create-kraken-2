# Test Report 013 — Sable plot storage coordinates and player separation diagnostics

Date: 2026-11-30

## Runtime log reviewed

Source: repository `latest.log`, uploaded after the Build #75 test.

Runtime environment recorded in the log:
- Minecraft 1.21.1
- NeoForge 21.1.252
- Create 6.0.10
- Create Aeronautics 1.3.3
- Sable 2.0.6

The current project build configuration targets NeoForge 21.1.247 and Sable 2.0.4-37. The runtime dependency versions therefore differ from the versions used by CI. This does not by itself prove an incompatibility, but it must remain visible when interpreting runtime results.

## Player collision findings

The diagnostic callback runs on the logical server. It discovers the tentacle through the nearby-loaded fallback before the tentacle has entered the tracked set, then reports it as tracked after activation.

The log contains real OBB/AABB SAT contacts:
- line 2138: one SAT contact, penetration about 0.043 blocks;
- line 2143: four SAT contacts, penetration about 0.377 blocks;
- later contacts reach about 0.854 blocks.

This proves the player-side geometry query is not the missing stage. However, Build #75 logged only the penetration detected before the separation attempt. It did not log whether `Player.move` moved the player, how much movement was accepted, or whether overlap remained afterwards. No conclusion about the actual movement response can be drawn from those old counters alone.

Build #77 adds:
- `separationPasses`;
- `blockedPasses`;
- `movedDistance`;
- `actualSeparation`;
- `remainingPenetration`.

These are diagnostic fields only. The player movement algorithm, crush threshold, model geometry and solver parameters were not changed in this pass.

## Sable ship collision: confirmed coordinate bug

The log first reports no SubLevel candidates, then begins finding a SubLevel:
- around line 2611: `uniqueSubLevels=1`, `queryResults=8`, `blocksTested=375`;
- subsequent samples continue to find a SubLevel and test block positions;
- `nonEmptyBlockShapes=0` remains unchanged.

The source inspection identified a double conversion in `SegmentCollisionRig.resolveSubLevelContacts`:

1. `toLocalBounds` applies `subLevel.logicalPose().transformPositionInverse(...)`. This produces coordinates in the SubLevel's plot-storage coordinate space.
2. Sable's assembly path moves source blocks into the plot around `plotAnchor`, then sets the logical pose to map those stored coordinates back into world space.
3. Sable's `LevelPlot.toGlobal(ChunkPos)` is specifically for converting a chunk-local-to-the-plot coordinate into the global storage chunk coordinate.
4. The old Kraken code incorrectly passed the already-storage-space coordinate through `toGlobal` a second time. The resulting block lookup was shifted by the plot offset and read empty storage positions.

The fix removes the extra `toStoragePosition` conversion and asks the parent ServerLevel for the block state at the already-transformed `blockPos`. Sable's server chunk-cache integration routes plot-storage chunk coordinates to the corresponding plot chunk.

This explains why the broadphase could find the physical SubLevel and enumerate hundreds of block positions while every queried collision shape remained empty.

## Code changes

Commit `42cedb7cdfcaeca9f3959d8e64f3691abdf143a2`:
- removed the second plot-offset conversion;
- retained the existing logical-pose transformation, OBB geometry and impulse pipeline.

Commit `2efb5cb11679dca0d6d58e356ebc13e8e27fa168`:
- added player separation outcome diagnostics;
- no player collision behavior or solver tuning changed.

No authored Blockbench model, pivots, texture, UVs, hitbox dimensions, chain stiffness, Aeronautics source or main branch files were changed.

## Build verification

Build #76:
- workflow run: [46430242028](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46430242028)
- result: successful.

Build #77:
- source commit: `2efb5cb11679dca0d6d58e356ebc13e8e27fa168`
- workflow run: [46430248788](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46430248788)
- task and artifact upload: successful.
- artifact ID: `15382968551`
- artifact ZIP digest: `sha256:4361acf5ce75c54c0158983e9099b118f0ca908d48ff40b13afc9acc2f96804f`

CI confirms compilation and packaging only. The Sable storage lookup correction and the new player outcome counters still require runtime verification in Minecraft.

## Next runtime check

Install Build #77, spawn one tentacle next to a physical Aeronautics ship, and test both:
- player walking/sprinting into the middle and tip of the tentacle;
- tentacle contact with the ship hull.

For the next `latest.log`, inspect:
- player: `separationPasses`, `blockedPasses`, `movedDistance`, `actualSeparation`, `remainingPenetration`;
- ship: `nonEmptyBlockShapes`, `shapeAABBCandidates`, `SATContacts`, `impulsesApplied`.

Expected ship progression after the coordinate fix is that non-empty block shapes become nonzero when the queried tentacle OBBs overlap actual ship blocks. If shapes become nonzero but SAT remains zero, investigate world-shape transform/SAT next. If impulses become nonzero without ship reaction, inspect the rigid-body force stage.
