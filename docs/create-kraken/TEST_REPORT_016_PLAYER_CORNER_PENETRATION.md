# Test Report 016 — Player corner penetration correction

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Code commit: `43f6cceebfbe05912ccc87491981798fd546bd79`  
Documentation commit: `7f4b3dcfee68fb97f5de572c0a3545c38bb1a7ba`  
Minecraft: 1.21.1 / NeoForge 21.1.247

## Problem

The owner reports that a player can enter the tentacle collision volume near segment corners/edges when approaching at a slight diagonal angle. The existing native collider path supplies the enclosing AABB for each of the 42 model-derived OBB parts to vanilla movement. That path remains useful for ordinary block-like side blocking and for standing on the tentacle, but the observed corner penetration shows that it is not sufficient by itself.

## Change

The existing `Entity.collectColliders` integration remains intact. A second correction pass has been added to `EntityPlayerCollisionMixin`:

- Inject at the tail of `Entity.move(MoverType, Vec3)`, for players on both client and server.
- Gather active tentacles from the same level tracking registry plus nearby loaded tentacle entities.
- Test the player's current AABB against each candidate model-derived segment OBB using the existing exact SAT `WorldHitbox.penetration(AABB)` method.
- If a real OBB overlap exists, calculate the minimum separating translation from the SAT penetration result.
- Before moving the player, ask the level whether the candidate player AABB is clear of ordinary world collision. If a world block would be intersected, that correction candidate is rejected rather than moving the player through the wall.
- Apply up to four correction passes so overlapping adjacent segment parts can be resolved in sequence.
- Remove only the velocity component directed into the hitbox along the contact normal.
- Emit `[Create Kraken player SAT resolver]` on the server every 20 ticks for runtime diagnosis.

The first AABB/VoxelShape layer is deliberately retained. It continues to provide vanilla side/vertical clipping, step-up behavior and standing support. The SAT pass supplements it when the player's final position still intersects the actual rotated model hitbox; it does not replace the collision rig or alter tentacle geometry.

## Build verification

**BUILD SUCCESSFUL.**

GitHub Actions run [#95](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46453800695) passed `:kraken:neoforge:build` for code commit `43f6cceebfbe05912ccc87491981798fd546bd79`.

- Artifact ID: `15393504437`
- Artifact ZIP: `create-kraken-neoforge-1.21.1`
- ZIP SHA-256: `4f97e25862b7858b5c80087f16ba986dd0956c0fde0c6696c95e274807b5a465`
- Mod JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`
- JAR SHA-256: `9e6ec6098675d1a990bc960492440b8cb64c9db83033d2fb4180f4bb29ab04b2`

The downloaded JAR was inspected: it contains `EntityPlayerCollisionMixin.class` and the registered `create_kraken.mixins.json`. Build #95 verifies compilation and packaging only.

## Owner runtime test required

1. Install the Build #95 JAR.
2. Summon the tentacle and walk into the middle and outer corners of several segment hitboxes at shallow diagonal angles.
3. Repeat while sprinting and while the tentacle is moving through idle.
4. Try entering from multiple directions, not only straight-on.
5. Verify ordinary side blocking and that the player can still jump onto and stand on the upper surface.
6. Repeat beside a wall, corner or other solid terrain to ensure the SAT correction never pushes the player through world blocks.
7. Check the server log for `[Create Kraken player SAT resolver]`. Record `correctionPasses`, `blockedCandidates`, `correctionDistance` and `remainingContacts`.

## Verification boundary

The Minecraft client was not launched in this CI run, and no owner runtime test is claimed. The corner-penetration correction is implemented and build-verified, but it is not yet runtime-approved. If the diagonal test still reproduces penetration, use the new SAT resolver log values and a short clip to isolate whether the Mixin runs, whether SAT finds the overlap, or whether world geometry blocks every safe correction.

## Repository scope

Only `feature/kraken-tentacle-prototype` was changed. `main` remains at `b1ce4ba896c20f6d50e2ed66408f4c844fece137`.
