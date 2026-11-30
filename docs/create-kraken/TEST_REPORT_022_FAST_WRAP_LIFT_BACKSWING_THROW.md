# Test Report 022 — Fast four-link wrap, lift, back-swing and throw

Date: 2026-11-30  
Branch: feature/kraken-tentacle-prototype  
Minecraft: 1.21.1 / NeoForge  
Code commit: f9d8f1f7c94a3a948d7750e4844e1c476265077a

## Owner runtime feedback on Build #101

The owner reported:
- approach was so slow that a player could evade repeatedly;
- the tentacle could catch, but did not lift the player;
- the short horizontal distal coil did not visibly wrap around the player as intended;
- after wrapping, the target should be raised, drawn backward, then thrown forward about 20 blocks.

## Implementation changes

### Pursuit

- KrakenMind thinking interval: 10 → 2 ticks.
- TentacleBrain observation interval: 5 → 2 ticks.
- Maximum estimated target speed: 0.35 → 0.55 blocks/tick.
- Target steering gain: 0.035 → 0.16.
- Filtered navigation goal step: 0.055 → 0.36 average link lengths per tick.
- Simulation target acceleration cap: 0.18 → 0.75.
- Node displacement cap: 0.018 → 0.075 rest-link lengths per substep.
- Air damping: 0.93 → 0.86; water damping: 0.90 → 0.84.

### Wrap

- Nodes 6–10 are now the active wrap chain, i.e. four links/four visible segments.
- The wrap spans a full 360 degrees around the target AABB.
- The radius follows the remaining four-link rest length and target width/depth.
- A small vertical pitch spreads the coil around the body volume.
- Target capture now begins at near-surface tip contact. The entity is restrained while the visible coil closes over 18 ticks, preventing it from simply sprinting out during the wrap.
- The simulation still moves the chain via XPBD goals; it does not rigidly animate the model.

### Lift / back-swing / throw

| Phase | Duration | Behavior |
|---|---:|---|
| WRAPPING | 18 ticks | target locked at contact while 4-link coil closes |
| LIFTING | 12 ticks | lift by max(1.8 blocks, 1.1 × target height) |
| HOLDING | 4–8 ticks | brief held pause |
| WINDUP | 8 ticks | draw target backward by max(1.2 blocks, 0.75 × average link length) |
| THROWING | 10 ticks | move forward and release |
| RECOVERING | 16 ticks | uncoil and return to search |

At release, the target receives 2.25 blocks/tick outward velocity, 0.78 blocks/tick upward velocity and a small capped component of measured tentacle-tip velocity. The horizontal value is tuned for about 20 blocks in ordinary open air, but exact distance is not guaranteed because of vanilla drag, player input and collision geometry.

### Capture movement and collision

TentacleCaptureManager now holds per-target capture data and a desired position. EntityPlayerCollisionMixin modifies the server-side argument to Entity.move for captured LivingEntities. This uses normal vanilla block clipping for lift and draw-back movement. Captured entities skip the tentacle's virtual movement colliders and SAT ejection, avoiding self-ejection from the wrapping chain. This is not a passenger mount or a teleport.

The manager is still in-memory and server-thread only. Death/disconnect cleanup, client prediction and synchronization, multiple nearby tentacles and moving Sable SubLevels need runtime testing.

## Build verification

**BUILD SUCCESSFUL.** GitHub Actions Build #104 passed :kraken:neoforge:build on code commit f9d8f1f7c94a3a948d7750e4844e1c476265077a.

- Workflow: [Build #104](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46475363245)
- Artifact ID: 15404209938
- Artifact ZIP SHA-256: a3a653203b36d284de513230b1ddfa590240208efe66e69d3608e70197eddadf
- Mod JAR SHA-256: 317c930946b4bc11a6d54e2d079be7b496389e149c6512adac1db1abf3a5e978
- Sources JAR SHA-256: 2fcbcddc5b9776ad132505f0f842725b4cd2e3c77a2f2d8ed25bbf806624249f

The JAR and Sources JAR were downloaded and inspected. Compiled classes include the new capture manager, brain and state enum, XPBD simulation and player movement Mixin. Sources confirm the four-link wrap, immediate target claim, lift/back-swing phases and throw velocity.

## Owner runtime status

**Pending.** CI compile/package success is not Minecraft runtime approval. Verify:
1. The tip catches a sprinting player more reliably than Build #101.
2. At first contact the player is held while the chain visibly coils around the body with four segments.
3. The loop visually encloses the body and does not look like a distant ring or a tip-mounted player.
4. The lift is visible, smooth and collision-safe under ceilings and around walls.
5. The back-swing is clearly visible before release.
6. In open terrain the player travels around 20 blocks from the release point.
7. Ordinary player input does not cancel the capture; no server/client jitter or teleport-like correction appears.
8. The tentacle uncoils and settles without prolonged uncontrolled oscillation.
9. Mob capture still works.
10. Death, disconnect and tentacle removal during each phase do not leave the entity captured.
11. Repeat while standing on a moving/rotating Aeronautics/Sable ship deck.

No slam, damage, block-breaking escape, severing or detached ragdoll is implemented in this pass.


## Superseded by Build #106

The Build #104 wrap radius and single-impulse throw in this report were replaced after owner screenshots showed that the chain did not close cleanly around the player and the observed throw reached only about four blocks. The active geometry and sustained 20-tick throw are documented in TEST_REPORT_023_TIGHT_WRAP_AND_SUSTAINED_THROW.md, built in Actions run [#106](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46484454125).