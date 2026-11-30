# Test Report 017 — Stronger target-driven tentacle pull

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Code commit: `eaf959cd77723176f0b1fd4f76093f207730b0e1`  
Minecraft: 1.21.1 / NeoForge

## Owner feedback

The first Mob approach prototype was visibly steering toward its target, but the pull was too weak and the tentacle advanced very slowly.

## Cause

The first pass used:
- target muscle strength `0.018`;
- a fixed maximum steering error of 12 world blocks;
- a squared normalized chain-position weight (`weight * weight`), which concentrated nearly all target influence at the tip and left proximal segments with very little target drive.

The idle muscle, XPBD distance/bend constraints and collision behavior are separate and were not the source of this tuning change.

## Change

Only target-driven steering was strengthened:

- `TARGET_MUSCLE_STRENGTH` increased from `0.018` to `0.075` (about 4.17 times the previous gain).
- Target influence now uses `weight * (0.35 + 0.65 * weight)`. This still keeps the tip strongest but gives the middle and proximal chain a meaningful share of the pull instead of almost zero.
- Maximum steering error is now `maximumReach() * 0.55`, derived from the chain's actual rest lengths, instead of a fixed 12-block value. This follows future model resizing.

Unchanged:
- original approved idle wave and `IDLE_MUSCLE_STRENGTH`;
- XPBD distance and bend compliance;
- gravity, air/water damping, solver substeps and iteration count;
- segment hitbox geometry and contact response;
- task ownership/assignment rules.

## Build verification

**BUILD SUCCESSFUL.**

GitHub Actions run [#96](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46455086954) passed `:kraken:neoforge:build` for code commit `eaf959cd77723176f0b1fd4f76093f207730b0e1`.

- Artifact ID: `15396596298`
- ZIP SHA-256: `45f813ab8f3f22954bd589a9c329384fe646f9978f2c727b113f55af578e41e4`
- Mod JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`
- JAR SHA-256: `199bde187208cf4ba450f0904ad2c4ed008d5689c89826abb98e3bade0d0a316`

The downloaded JAR was inspected and contains the updated `TentacleSimulation.class` and `TentacleBrain.class`. CI confirms compilation and packaging only.

## Runtime verification

Minecraft runtime validation is still required. Check that the tip and middle chain pull toward a moving Mob with visibly stronger intent, that it does not snap or oscillate violently at close range, and that the idle baseline remains unchanged when no target is assigned.

Minecraft runtime validation is also required. Check that the tip and middle chain pull toward a moving Mob with visibly stronger intent, that it does not snap or oscillate violently at close range, and that the idle baseline remains unchanged when no target is assigned.

The new strength is a first tuning pass, not yet owner-approved runtime balance.
