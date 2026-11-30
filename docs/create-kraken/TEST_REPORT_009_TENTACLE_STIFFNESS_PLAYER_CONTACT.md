# Test Report 009 — Tentacle Stiffness and One-Way Player Contact

**Date:** 2026-11-30  
**Code commit:** `2d20847d68734a6c2c69c4dccd1b9e127b05bc9d`  
**Branch:** `feature/kraken-tentacle-prototype`  
**Minecraft:** 1.21.1  
**NeoForge:** 21.1.247

## Goal

The previous soft-chain version was too yielding. The target is a living tentacle with noticeable structural resistance: not a rigid rod, but not cotton either. A player walking into it must not be able to shove the entire chain away.

This pass changes only solver stiffness and player contact directionality. It does not add or expand physical-object interactions.

## Solver tuning

| Parameter | Previous | Current |
|---|---:|---:|
| Distance compliance | 0.0008 | 0.0005 |
| Second-neighbour bend compliance | 0.07 | 0.035 |
| Solver iterations per substep | 6 | 8 |
| Physics substeps per game tick | 4 | 4 |

Lower XPBD compliance makes the chain resist link stretch and sharp folding more strongly. The two compliance values were reduced by roughly half rather than removed, so the constraints remain compliant and the chain can still bend.

The following were deliberately left unchanged:
- Gravity and water buoyancy.
- Air and water damping.
- Inverse-mass gradient from base to tip.
- Idle wave frequencies and amplitudes.
- Muscle-drive strength.
- Segment count, rest lengths, Blockbench pivots, geometry, texture and hierarchy.
- Existing block contact and Sable integration code.

The extra two constraint iterations improve convergence of the existing constraints. No rigid segment bodies were introduced.

## Player contact: one-way

The 42-part OBB query still detects a player intersecting the tentacle. However, Player contacts are no longer added to the chain-node correction map.

Instead:
- the tentacle's chain state is not moved or deformed by the player;
- the player receives a stronger bounded push away from the contacted OBB;
- no damage is applied;
- other non-player pushable entities retain the existing two-way response.

The debug stick remains an intentional exception: it is a developer tool that explicitly injects an impulse into a selected segment.

## Physical-object interaction boundary

No new physical-object interaction behavior was added in this pass. The existing Sable/SubLevel contact code remains as previously implemented. Any broader interaction with physical objects will be designed as a separate stage after the owner reviews the new chain feel.

## Build and runtime status

**BUILD SUCCESSFUL** on code commit `2d20847d68734a6c2c69c4dccd1b9e127b05bc9d`.

- GitHub Actions run: [46328837118](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46328837118)
- Task: `:kraken:neoforge:build`
- Artifact ID: `15337425454`
- [Download JAR artifact](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46328837118/artifacts/15337425454)
- SHA-256: `860a71bd211242738d0d9c907594ed0c78802981c80901f912afcf2a28cf2344`

This confirms compilation and packaging only. CI does not launch Minecraft and does not confirm the new physical feel. The owner must test:
1. Walk into the base, middle and tip repeatedly; verify the player is pushed away and the tentacle does not yield to the player.
2. Observe natural sag under gravity and compare the amount of bending to the previous build.
3. Check that the tip still has delayed, organic movement rather than following as a rigid rod.
4. Check block contacts at a floor, wall and corner for snapping or jitter.
5. Check water buoyancy and damping.
6. Use the debug stick to confirm the explicit developer impulse still moves the selected segment.

The desired acceptance is a firm, weighty tentacle with controlled flex and an independent response to the environment. The numeric tuning may need one more small adjustment after runtime observation.
