# TEST_REPORT_059 — Build #185 motion budget and lift-corridor reliability

Date: 2026-12-03  
Branch: `rebuild/build104-foundation`  
Baseline: Build #184 source/artifact, source commit `bd67d0cf446cd622f95bbd0dd80eaefb3cda97af`

## Evidence from the Build #184 owner test

The supplied `latest(7).log` and `debug(3).log` are from Minecraft 1.21.1 / NeoForge 21.1.252 / Create: Kraken 1.3.3 with three tracked tentacles at peak.

- No `Can't keep up` warning appears in the supplied latest.log.
- For one tentacle, tickCount advanced from 20 to 1880 over approximately 93.001 seconds, averaging approximately 20 entity ticks per second across that sampled interval. Individual 20-tick windows varied substantially, including intervals consistent with about 11 TPS followed by unusually short catch-up intervals. These logs do not establish sustained 15 TPS.
- Two captured-player attempts ended immediately with `LIFT_CORRIDOR_BLOCKED` and `RELEASE_WITHOUT_THROW`. A later attempt reached WINDUP. Thus capture reliability is demonstrably inconsistent in this test.
- The Sable ship-collision probe reports `OBBQueries=42` with zero SubLevel candidates in these samples. This probe measures SubLevel lookups, not ordinary world-block contact resolution.
- Player collider and SAT probes are present; they do not measure articulated-chain/world-block tunneling.

## Source findings

1. Node velocity is a Verlet displacement per physics substep, but the movement fraction was applied independently in all four substeps. A nominal 0.18 link-length cap therefore allowed up to 0.72 link lengths of displacement per game tick before other constraints. The passive 0.075 fraction similarly accumulated across all four substeps.
2. Root quaternion changes were applied to the complete local chain in one update. Since all hitboxes are reconstructed from the new root rotation, this moved the whole articulated chain in world space without sweeping the rotation through the collision solver.
3. Direct-lift preflight checked only a fixed four-block upward probe and explicitly omitted peer-tentacle BODY OBBs. Live lift movement then checked peer arms and the immediate corridor, so a path could be approved and subsequently rejected as `LIFT_CORRIDOR_BLOCKED`.

## Build #185 changes

- Treat node speed fractions as per-game-tick budgets and divide them across the four physics substeps. New high/medium/passive fractions are 0.10 / 0.07 / 0.04.
- Rebase local node positions and their Verlet history when the root quaternion changes. This preserves the articulated chain's world-space pose while the root frame turns, allowing the chain to follow through physical simulation instead of rotating as one rigid sweep.
- Direct-lift preflight checks the full requested lift height, not only four blocks, and includes peer-arm BODY OBB obstacles.
- If a live direct-lift corridor becomes blocked, the capture transitions to the existing bounded extraction/replanning path rather than immediately releasing the target.
- A zero-length captured-target movement is treated as a no-op instead of failing a collision query.

## Build #185 CI and artifact verification

Source commit: `562af42d3aa580f2241b1ab0624945f991e1e408`. GitHub Actions Build #193: **SUCCESS**, run [47095363381](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/47095363381), artifact ID `15710974493`.

Downloaded artifact:
- ZIP SHA-256: `21b81782ae890175711282be3947aa8ad7ea4c983bd3477cf91fab1e9950cc4e` (matches GitHub artifact digest)
- Mod JAR SHA-256: `57d009b7ecbf7083fbf63186993f27fa61917fa172675d672d31e437cca57fa4`
- Sources JAR SHA-256: `95b552ebd221f478bc901371cb4db38c805dec8ca45846d06962e13f09b9d611`

The artifact ZIP contains the Mod JAR and Sources JAR; `ZipFile.testzip()` passed. All four modified Java sources in Sources JAR were independently hashed as Git blobs and exactly matched this source commit:
- `TentacleEntity.java`: `1fe900c4c7b61f14dd6721ed1725cf3995101979`
- `TentacleSimulation.java`: `b0eea9763820a9eded8a9e35385f949a76a5598b`
- `TentacleBrain.java`: `fe8a52d976c6f955ea14b0bc8c2391e53c855683`
- `TentaclePathfinder.java`: `8fe6a4598b174c918c21e9b91322587263755ccd`

Bytecode inspection confirms `rebaseRootRotation`, the six-argument simulation tick, `shouldRestoreIdlePose`, and the four-argument full-height `assessEntityOpenSpace` overload are present in the compiled JAR. This establishes CI compile/package and artifact/source parity; it does not establish in-game collision or performance acceptance.

## Runtime acceptance gate

The owner must test Build #185 in Minecraft. Test 2 and 3 arms first, then the intended arm count: target approach speed, turns near solid walls, narrow passages, peer-arm yielding, full-height lift, extraction fallback, and recovery to upright idle. Watch specifically for chain pose discontinuities during root turns, contact tunneling at corners, and arms becoming trapped after recovery. Do not mark the showcase ready based on CI alone.
