
# Test Report 023 — Tight four-link enclosure and sustained throw trajectory

Date: 2026-11-30  
Branch: feature/kraken-tentacle-prototype  
Minecraft: 1.21.1 / NeoForge  
Code commit: 8ffe6423c7652326d6039a7a086c5b4c6c114a3c

## Owner feedback on Build #104

The owner provided two screenshots:
- Actual state: the tentacle hitboxes were not forming a convincing enclosure around the player's green AABB.
- Desired state: four red tentacle sections should create a closed loop around the player's body, with the player visibly inside the loop.

The owner also reported that the Build #104 release only moved the player about four blocks. The intended sequence was made explicit: lift the player, draw them behind the tentacle, then make a sharp forward throw of about 20 blocks.

## Wrap geometry

The wrap uses the last four links, node indices 6–10. Their rest lengths are different, so equal 90-degree angular steps were a poor fit: the XPBD distance constraints pulled the polygon away from its intended shape.

Build #106 instead:
- solves a natural loop radius where the four chord lengths match the four individual model rest lengths;
- assigns each segment its own angular step, calculated as 2 × asin(linkLength / (2 × radius));
- places the final node back at the starting angle, closing the loop;
- adds a small sinusoidal vertical pitch that returns to the same height at the end of the loop;
- caches the model-derived radius and angular steps once per simulation instance;
- raises wrap spring strength from 0.16 to 2.0 and keeps proximal wrap links actively involved.

Target dimensions can increase the loop radius when needed. Very large targets may require more chain length than the current four-link wrap provides; this remains a size-dependent limitation.

## Lift, back-swing and launch

| Phase | Duration | Behavior |
|---|---:|---|
| WRAPPING | 18 ticks | target restrained while four links form a closed loop |
| LIFTING | 12 ticks | lift by max(2.4 blocks, 1.35 × target height) |
| HOLDING | 4–8 ticks | brief pause at raised position |
| WINDUP | 10 ticks | move behind the tentacle by max(2.4 blocks, 1.35 × average link length) |
| THROWING | 6 ticks | sharp forward motion from behind the tentacle to a point ahead of the lifted position |
| LAUNCH | 20 ticks | server-driven trajectory with horizontal speed 1.25 blocks/tick, horizontal drag 0.98 and gravity 0.08 |
| RECOVERING | 16 ticks | tentacle uncoils |

The sustained launch replaces the previous single impulse. Under unblocked conditions, the horizontal displacement sums to about 20.8 blocks over 20 ticks before any inherited tip-velocity contribution. The upward launch velocity is 0.65 blocks/tick, beginning from the lifted position. Actual travel can be shorter due to walls, ceilings, terrain or collision clipping.

## Server movement and collisions

TentacleCaptureManager now distinguishes captured movement from an active throw trajectory. The server supplies one trajectory movement per entity tick through Entity.move; repeated movement calls within that same tick are suppressed. The ordinary Minecraft entity movement solver still clips against world collision shapes. If an axis is blocked, the trajectory component on that axis is cancelled.

The thrown entity temporarily skips the tentacle's own virtual collision boxes so it is not immediately pushed back into the loop. Player input does not steer the target during the 20-tick throw window. This is not a teleport: every movement step is passed through the entity collision method.

## Build verification

BUILD SUCCESSFUL. GitHub Actions Build #106 passed :kraken:neoforge:build on code commit 8ffe6423c7652326d6039a7a086c5b4c6c114a3c.

- Workflow: [Build #106](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46484454125)
- Artifact ID: 15408169295
- Artifact ZIP SHA-256: e78c953af60622606e53672a6535b954f5b13644aa2a1a8b34341f5786614d75
- Mod JAR SHA-256: 211ff5b9989149108a4faf10d14d6353cb4a0eb1882676d1d610bbd5863c07de
- Sources JAR SHA-256: c2e9753580227c3c1e82912bfcecc9492531733db2086a01965e3f9ce810c307

The JAR was inspected and contains TentacleCaptureManager$ThrowData, TentacleSimulation$WrapGeometry, the updated Brain, KrakenMind and EntityPlayerCollisionMixin. The Sources JAR confirms the cached per-link wrap geometry, active wrap muscle, lift/back-swing phases and 20-tick movement trajectory.

## Owner runtime status

Pending. CI confirms compilation and packaging, not in-game correctness. Verify:
1. The four visible sections now form a closed loop around the player AABB rather than staying on one side.
2. The loop remains around the torso during the lift and does not drift away from the player.
3. The player visibly rises by about 2.4 blocks.
4. The tentacle draws the player back behind its base before the forward snap.
5. In open terrain, the player travels about 20 blocks after release.
6. Walls, ceilings and floors stop the throw without tunneling through blocks.
7. The player cannot cancel the throw with movement input, but regains normal control when the 20-tick throw ends.
8. Mobs still wrap, lift and throw correctly.
9. The chain uncoils and settles without long residual oscillation.
10. Repeat on a moving/rotating Aeronautics/Sable ship deck.

No slam, damage, block-breaking escape, severing or detached ragdoll is included in this pass.


## Superseded by Build #107

The four-link enclosure in this report is no longer active. Build #107 uses the final three model links from the tip (owner numbering 3, 2, 1) to form a near-triangular grip, while the remaining seven segments actively support and move the player through lift, back-swing and forward snap. See `TEST_REPORT_024_THREE_LINK_TRIANGULAR_GRIP_AND_WHOLE_ARM_SWING.md` and [Actions #107](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46487041375).