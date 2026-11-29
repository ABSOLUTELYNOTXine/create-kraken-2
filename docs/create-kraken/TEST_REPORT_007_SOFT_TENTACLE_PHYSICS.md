# Prototype 007 — Soft Tentacle Physics 001

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Verified code commit: `c8ab91bcf344983a1e8f3d82bd8c83a5ff6d3f1d`

## Goal

Give the tentacle a first real interaction with the static Minecraft world while preserving its procedural, flexible-chain character. The solution must not turn the ten visual segments into ten rigid bodies or replace the procedural creature with a static entity AABB.

## Solver

`TentacleSimulation` now advances eleven chain nodes for ten intervals using an XPBD-style constraint solver.

- The base node is pinned to the summon anchor.
- Each link has a compliant distance constraint, allowing small numerical stretch rather than an absolutely rigid connection.
- Second-neighbour bend constraints resist sharp kinks, but use much greater compliance so the chain can still curve.
- Four physics substeps are run per game tick with six constraint iterations per substep.
- Node inverse mass increases toward the tip, giving the base more inertia and the tip more freedom.

The old low-frequency procedural waves remain. Their target is now a spring-like muscle acceleration, not a position that overwrites the simulated node. This allows the procedural drive, gravity, momentum, and contacts to influence the same chain state.

## Environmental forces

- Minecraft gravity acts on free nodes.
- Nodes inside water receive reduced effective gravity (buoyancy) and stronger damping.
- Air movement uses lighter damping.
- The simulation retains momentum between ticks.

Water currents, detailed fluid pressure, and air/water surface effects are not part of this first pass.

## Block collision response

The shared `SegmentCollisionRig` still creates the 42 model-derived OBB parts from the original Blockbench geometry and shared `SegmentPose`.

During solver contact passes:
1. each OBB checks nearby block collision `VoxelShape` components;
2. OBB-vs-AABB SAT computes the minimum separating direction and penetration depth;
3. the deepest current contact for a segment is selected;
4. correction is distributed to the adjacent chain nodes;
5. incoming normal velocity is damped with low restitution, while tangential velocity receives friction.

This is contact resolution against static Minecraft block geometry. The solver does not create rigid bodies or additional Minecraft entities for individual parts.

## Server authority and persistence

- Only the logical server advances physics and resolves block contacts.
- The eleven node positions are synchronized through vanilla `SynchedEntityData` using `EntityDataSerializers.COMPOUND_TAG`.
- Clients read the synchronized node snapshot and interpolate it for rendering; they do not run a second independent physics solver.
- The current chain positions are written to and restored from entity NBT.

The existing `noPhysics` setting remains enabled for the root entity. The vanilla entity AABB remains the broad-phase/culling envelope required by Minecraft; custom segment collision uses the 42 OBBs.

## What is implemented

- soft 11-node / 10-link procedural chain;
- compliant length and bend constraints;
- gravity and inertia;
- water buoyancy and damping;
- procedural muscle drive;
- block contact resolution using the model-derived OBB rig;
- server-authoritative simulation and client interpolation;
- NBT persistence for the chain state.

## What is not implemented

- physical response against other entities (their contacts remain in the detection snapshot only);
- moving contraption or Sable/SubLevel collision;
- ship forces, constraints, anchoring or grabbing;
- player/projectile hit registration, damage or severing;
- self-collision between distant parts of the same tentacle;
- a full fluid solver or water-current response.

The previous approved idle was a visual-only baseline. This stage deliberately lets gravity, water and block contacts change the resulting shape, so the owner must review the new feel in-game.

## Build verification

**BUILD SUCCESSFUL**

GitHub Actions run: [46325318272](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46325318272)

- Verified code commit: `c8ab91bcf344983a1e8f3d82bd8c83a5ff6d3f1d`
- Task: `:kraken:neoforge:build`
- Result: compile, JAR, assemble, build, and artifact upload succeeded.
- Artifact: `create-kraken-neoforge-1.21.1`
- Artifact ID: `15334784503`
- Archive size: 94,801 bytes
- [Download Actions artifact](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46325318272/artifacts/15334784503)

The workflow built the code commit above. Later changes in this branch for documentation do not change the packaged Java sources or resources.

## Runtime status and owner test

CI did not launch Minecraft. The new solver has not yet been verified in-game.

Test checklist:
1. Summon `/summon create_kraken:tentacle` in an open area and observe natural sag plus procedural motion.
2. Place/summon it near a floor, a wall, and an inside corner; check that OBB contacts prevent visible block penetration without snapping, jitter, or freezing the whole chain.
3. Test in water and compare buoyancy/damping with the air response.
4. Enable F3+B and verify that the green/amber contours still follow the model during physics motion.
5. Test with a second client and confirm both clients see the same shape.
6. Unload/reload the chunk and confirm the chain state is restored.
7. Observe server tick performance with one tentacle before multiplying the system.

The implementation is build-verified, not yet runtime-approved. Keep the scope at one tentacle until the owner confirms flexibility, stability, and performance.
