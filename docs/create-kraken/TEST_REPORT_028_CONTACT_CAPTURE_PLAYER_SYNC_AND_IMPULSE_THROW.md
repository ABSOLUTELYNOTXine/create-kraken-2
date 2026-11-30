# Test Report 028 — Contact capture, player synchronization and impulse throw

Date: 2026-11-30  
Branch: feature/kraken-tentacle-prototype  
Base: Build #113, code commit `3c392ab8f6a3932daf6440a26f85fa5736e9266e`

## Owner report

- Mobs could remain uncaught even at close range.
- Player movement became completely frozen during capture.
- The release looked like an imposed movement animation rather than a real throw.

## Source audit findings

1. `TentacleBrain` only entered WRAPPING when the model tip came within 0.12 average link lengths of the target surface. The entity-contact solver could push the currently selected Mob away before that exact tip-distance condition was reached.
2. The Player movement Mixin used the same per-tick deduplication slot for regular Player movement and post-tick grip movement. The first move could consume the slot, causing the post-tick controller's move to become zero.
3. `PlayerTickEvent.Post` sent `ServerGamePacketListenerImpl.teleport` after every non-zero capture move. Repeated per-tick teleport corrections can keep the client in the position-acknowledgement path and starve ordinary movement updates.
4. The prior throw stored `ThrowData` and replaced the target's requested `Entity.move` vector with a scripted velocity for a fixed 20-tick window. That is a manually driven trajectory, not a one-time launch impulse.

## Changes in Build #114

### Terminal-segment contact capture

- The capture sensor checks transformed OBBs for model segment indices 7–9 against the target bounds expanded by a size-scaled contact margin.
- Once the assigned target touches the terminal three-link region, the Brain begins WRAPPING immediately. The old 0.12-link-length tip point-distance trigger is no longer required.
- The entity contact solver no longer applies repulsion to the currently assigned target. Other entities retain ordinary contact response.
- The same sensor handles Players and Mobs and does not depend on positive-volume overlap in the broad collision snapshot.

### Player movement

- The post-tick controller computes the delta from the Player's current feet position to the live segment_07 grip position and passes it to collision-aware `Player.move`.
- During that explicit controller call, the Entity Mixin permits the requested displacement; outside the context, regular Player movement remains suppressed while captured.
- The Player path no longer shares the same-tick movement deduplication slot with ordinary movement.
- Position correction packets are throttled to one per four Player ticks instead of being sent on every capture move.

### Real impulse throw

- The `THROWN` registry and its 20-tick custom movement override are removed.
- At the end of the forward snap, capture is released and the target receives one velocity assignment: 2.05 blocks/tick horizontally outward, 0.90 upward, plus the capped measured segment_07 velocity contribution.
- ServerPlayer receives an explicit motion packet so the client is informed of the launch velocity.
- After release, no Create: Kraken code replaces target movement. Vanilla gravity, air drag, block collision and normal LivingEntity/Player movement own the trajectory.

The six-tick arm snap and procedural backward wind-up remain in TentacleBrain/XPBD. The throw is the actual release impulse at the end of that arm motion, not a second scripted movement track.

## Verification boundary

**GitHub Actions compile/package verification: SUCCESS, Build #115.**

- Source commit: `503fe7b26830ef533efb6b8070592948f06186cb`
- Workflow: [Build #115](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46506603813)
- Artifact ID: `15419949320`
- ZIP SHA-256: `077ce96367cad59b864ae8d6b7af4f4dfc033582a0db52486552da9924421da4`
- Mod JAR SHA-256: `bafd1230313831ae57e49d5e04f150607e5c3832241cd17a5f170220be87c6b2`
- Sources JAR SHA-256: `3ab50e6717fecdbeb8e71493cc3924ee25cb7bb06f04b4d356aa2f06a81b82cf`

The artifact ZIP and both JARs were downloaded and inspected. Compilation and packaging passed. **Owner runtime approval remains pending.**

Owner runtime checks:
1. Approach a stationary Mob until one of the terminal three OBBs touches it. Confirm immediate WRAPPING and no outward repulsion.
2. Repeat with a Player. Confirm the target does not become locked in place by repeated teleport acknowledgements.
3. During capture, move the tentacle anchor through a vertical lift and backward wind-up. Confirm the Player remains near segment_07 and the triangle closes.
4. Confirm the forward snap visibly accelerates the chain, then the target is released in the same direction.
5. Confirm the target continues flying under vanilla movement without a 20-tick scripted controller, and world blocks stop it normally.
6. Confirm normal Player input returns immediately after release.
7. Confirm unassigned Mobs still receive ordinary tentacle contact response and are not globally immune to pushes.
