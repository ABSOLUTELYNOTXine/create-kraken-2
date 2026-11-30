# Test Report 021 — Controlled motor, size variants and procedural capture/throw

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Minecraft: 1.21.1 / NeoForge

## Owner request

The owner reported excessive speed and uncontrolled waving, requested a more deliberate animal-like motor that settles quickly, two tentacle sizes, and the first procedural capture/hold/throw cycle for Players as well as Mobs.

## Size variants

The committed model geometry spans 505 Blockbench pixels vertically (31.5625 blocks at scale 1).

- Small: `0.5F`, approximately 15.78 blocks tall.
- Big: `0.634F`, approximately 20.01 blocks tall.
- IDs: `create_kraken:tentacle_small`, `create_kraken:tentacle_big`.
- Legacy `create_kraken:tentacle` remains registered as Big.

One per-entity scale is shared by render geometry, F3+B outlines, server OBB geometry, simulation rest nodes/link lengths/reach and entity type bounds. The actual committed .bbmodel has not been replaced by the owner's new local asset; when that file is committed, compare pivots and segment order.

## Motor changes

- Air damping: `0.995` → `0.93` per game tick.
- Water damping: `0.93` → `0.90`.
- Idle muscle: `0.024` → `0.008`.
- The idle wave is slower and lower amplitude.
- Per-node Verlet displacement is capped at `0.018` of that segment's own rest length per substep.
- Target approach gain is `0.035`, with tip-velocity feedback and capped acceleration.
- Searching gain is `0.003`.
- Requested target/waypoint displacement is rate-limited to `0.055` of average link length per tick.

The aim is to limit jerk/overshoot and stop residual chain velocity quickly. These are first tuning values and require in-game approval.

## Capture/hold/throw

- The brain now has `WRAPPING`, `HOLDING`, `THROWING` and `RECOVERING` phases.
- The distal four nodes receive a spring target that traces a 316.8-degree coil around the live target AABB. The coil radius derives from the remaining rest-link lengths and target bounds.
- After 24 ticks of wrapping, a server-side capture manager claims the `LivingEntity`; the `Entity.move` Mixin blocks movement while held.
- Player collision-shape generation and SAT push-out are skipped while the player is captured, preventing the existing solid-hitbox layer from pushing the player out of the wrap.
- Hold duration varies from 55 to 145 ticks (2.75–7.25 seconds).
- The chain opens over 14 ticks, then releases the target with a directional throw impulse plus 28% of measured tip velocity. It continues uncoiling for 18 recovery ticks.
- No passenger mounting, target teleportation or damage is used.

This is a first distal-coil hold, not the final multi-coil whole-body capture. Slam, block-breaking escape, severing and ragdoll are not implemented.

## Biological grounding

The design borrows local contact/sensory feedback and distributed limb control from cephalopod arm research. It intentionally does not copy the extreme speed of specialized squid prey-strike tentacles; the current approach and capture controller is deliberately damped and rate-limited.

- Octopus arm search without visual feedback: https://pubmed.ncbi.nlm.nih.gov/37793413/
- Squid tentacle extension mechanics: https://pmc.ncbi.nlm.nih.gov/articles/PMC10620692/
- Neuronal segmentation in cephalopod arms: https://www.nature.com/articles/s41467-024-55475-5

## Runtime test matrix

1. Summon `/summon create_kraken:tentacle_small` and `/summon create_kraken:tentacle_big`; compare their actual heights, model-to-hitbox alignment and response. Big should be about 20 blocks tall; Small about 15.8.
2. Approach as a Player in survival. Verify the tentacle reaches the body surface without snapping to the center.
3. Allow the coil to close. Verify the last chain segments visibly wrap around the player instead of placing the player on the tip.
4. During HOLDING, try normal walking/jumping. Verify the player stays restrained and the wrap does not eject them.
5. Wait for the variable hold duration; verify the tentacle progressively opens before the player is thrown.
6. Check throw direction and whether the impulse feels physical but not excessive. Confirm the target inherits some tip motion.
7. Repeat with a Mob.
8. After release, verify the chain settles quickly instead of continuing a long uncontrolled oscillation.
9. Test a player disconnect/death and tentacle removal during HOLDING; verify the capture manager does not leave an entity stuck.
10. Repeat while moving on a Sable/Aeronautics ship deck; inspect any collision/coordinate differences.

GitHub Actions build success and owner runtime acceptance must be recorded separately.


## Build verification

**BUILD SUCCESSFUL.** GitHub Actions Build #101 passed `:kraken:neoforge:build` on code commit `757a7dd97f2ac28187733ea3bc917ebd58b096ad`.

- Workflow: [Build #101](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46471039590)
- Artifact ID: `15402659735`
- Artifact ZIP SHA-256: `981874400475d36491901a63f044872444d9da02cb592e2880a7498881c423e3`
- Mod JAR SHA-256: `15168b51f82ebc67832cababa8440c2048033dceac16a1f69c64416a2bb04a56`
- Sources JAR SHA-256: `145f40d958bba1786d4790be9e6998eed8b1f8cf1a3b901b7fd0045a62886e65`

The downloaded JAR was inspected. It contains compiled classes for `TentacleCaptureManager`, `TentacleModelScale`, the LivingEntity `TentacleBrain`, `TentacleSimulation`, `KrakenEntityTypes`, renderer, collision rig and player collision Mixin. The Sources JAR confirms Small=0.5, Big=0.634, legacy `tentacle` alias, slower/damped motor, variable 55–145 tick hold and the procedural throw phases.

Build #100 failed due generic inference in the new entity factory and two leftover static scale references in the rest-pivot table. Both were corrected in Build #101. Build #101 compile/package success does not prove runtime quality.

## Owner runtime status

No Minecraft runtime behavior is yet owner-approved. The in-game checklist above must be completed, especially visible coil placement, whether a Player remains restrained without being ejected, variable hold, procedural opening, throw impulse and rapid settling.


## Superseded by Build #104

The capture/motor values in this report describe Build #101 only. The owner tested that build and reported that the approach was too slow, the distal coil did not visibly wrap the target, and the target was not lifted. The active implementation is documented in TEST_REPORT_022_FAST_WRAP_LIFT_BACKSWING_THROW.md, built in Actions run [#104](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46475363245). Do not use this report's old 55–145 tick hold or 0.52-block/tick release as current behavior.