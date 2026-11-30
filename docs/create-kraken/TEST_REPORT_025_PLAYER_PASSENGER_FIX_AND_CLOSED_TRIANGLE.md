
# Test Report 025 — Player passenger anchoring and closed three-link grip

Date: 2026-11-30  
Branch: feature/kraken-tentacle-prototype  
Minecraft: 1.21.1 / NeoForge  
Code commit: d368544e5dd07e5a14961407542514a0f37834a5

## Owner-reported problem

The owner reported that mobs can be lifted by the tentacle, but players cannot. The owner also reiterated that the last three segments must make a strict triangular enclosure: the third-from-tip link anchors the player, while the second-from-tip and tip links close around the body.

## Why the player path was different

The previous implementation only replaced the movement vector passed into Entity.move. That works for server-driven Mob movement, but a Player also receives client movement packets and has a separate server movement handler. The server could therefore correct or overwrite the target position that the tentacle was trying to impose.

This was a code-path diagnosis. The new passenger approach has compile/package verification but still requires in-game confirmation.

## Player-only server passenger anchoring

On capture:
- Mobs continue to use the existing server-side desired-position movement path.
- A Player is mounted as a passenger of the TentacleEntity for the duration of the grip and throw.
- CaptureData is registered before calling startRiding so the vehicle's positionRider callback can resolve the intended position immediately.
- The tentacle writes the desired player position into the existing synchronized chain CompoundTag (HasCaptureRider, CaptureRiderX/Y/Z).
- Server positionRider calls Player.move with the desired displacement. The existing Entity.move Mixin still applies the capture controller, and vanilla world-block clipping remains active.
- Client positionRider uses the synchronized desired position. This makes the carrier/tentacle, rather than client movement input, the authority while captured.
- On release, throw completion, capture cancellation or tentacle removal, the player is dismounted. The 20-tick launch remains passenger-controlled, then the passenger is released and ordinary player control resumes.

This should prevent client movement corrections from cancelling the tentacle's lift. It is not a permanent mount and no player state is saved as a passenger after the attack ends.

## Strict triangular wrap

The model has ten links. Counting back from the tip:
- owner link 3 = model segment index 7 (segment_07);
- owner link 2 = index 8 (segment_08);
- owner link 1 = index 9 (segment_9_tip).

Only links 7–9 are wrap-controlled. Their individual rest lengths are used to solve the natural circumscribed circle radius and the per-link chord angles. The three angles sum to 360 degrees, therefore node 10 returns to node 7 and closes the triangular path. The previous equal-angle approximation and four-link loop are superseded.

During wrapping, the XPBD bend constraints for this terminal three-link chain are deliberately softened. The segment-distance constraints remain active so each segment keeps its model length, but the old straight-arm bend preference no longer prevents the three links from folding into a triangle. The proximal seven links remain the supporting arm.

## Build verification

BUILD SUCCESSFUL. GitHub Actions Build #110 passed :kraken:neoforge:build on code commit d368544e5dd07e5a14961407542514a0f37834a5.

- Workflow: [Build #110](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46491357396)
- Artifact ID: 15412946398
- Artifact ZIP SHA-256: 878b2635def738ea9bd7f861d5b5a96c6e76b32abcd00d755914eb76cc6ecc55
- Mod JAR SHA-256: 7dab3e6a0f0286dbe2c5421632b8633238fda96631c4d2f75971e517ef231927
- Sources JAR SHA-256: 7959ff0da121510211c34ce4cc068d5a51c6887c49cb807fb0d7ec0119b28664

The artifact ZIP contains the mod JAR and Sources JAR. Inspected compiled classes include TentacleCaptureManager, TentacleEntity, TentacleSimulation, TentacleBrain and EntityPlayerCollisionMixin. The Sources JAR confirms Player-only startRiding, server/client rider-position handling, release/dismount paths, FIRST_WRAP_NODE = 7, cached three-link wrap geometry and weakened terminal bend constraints.

## Owner runtime status

Pending. CI verifies compile and packaging only. In Minecraft, verify:
1. A Player is actually attached to the tentacle and moves upward during LIFTING instead of being corrected back by client/server movement.
2. The player remains centered inside the grip, not at the carrier's base or a stale vehicle position.
3. segment_07 catches/anchors first; segment_08 and segment_9_tip close around the player from the other two sides.
4. The last three segments look like a closed triangle with the player inside, not a circular loop or a loose polygon beside the player.
5. Mobs still use the previous working capture/lift path.
6. The player dismounts after throw completion and gets normal movement control back.
7. Death, disconnect, tentacle removal, collision with walls/ceilings and moving Sable/Aeronautics SubLevels clean up correctly.

No slam, damage, block-breaking escape, severing or detached ragdoll is added.
