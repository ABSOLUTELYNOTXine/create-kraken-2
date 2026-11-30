# Test Report 024 — Three-segment triangular grip and whole-arm swing

Date: 2026-11-30  
Branch: feature/kraken-tentacle-prototype  
Minecraft: 1.21.1 / NeoForge  
Code commit: 91ca4bb14eccb42ef915fbc28c1da9c674b636b2

## Owner's segment-level specification

The owner clarified the desired grip and attack as three distinct terminal links:
- Link 3 is the first body-contact / anchor link.
- Links 2 and 1 fold around the player's body from the other sides, making a near-triangular enclosure.
- The remaining proximal chain holds and supports the player; it must participate in the lift, back-swing and forward snap.

The Blockbench model contains ten links in root-to-tip order:
`segment_00_base`, `segment_01`, ... `segment_08`, `segment_9_tip`.

Counting backward from the tip, the owner's three links map to:
- owner link 3: model segment index 7, `segment_07`;
- owner link 2: model segment index 8, `segment_08`;
- owner link 1: model segment index 9, `segment_9_tip`.

This mapping was checked against the actual Blockbench outliner/group names, not inferred from class labels.

## Implementation

### Triangular terminal grip

- `FIRST_WRAP_NODE = 7`, so nodes 7–10 and links 7–9 are the only wrap-controlled terminal chain.
- The three links use their individual model rest lengths to calculate the natural triangular loop radius and each link's angular step.
- The first terminal link (owner's link 3) is the base/contact side; the following two terminal links fold around the other sides and the three-link path closes back at its starting point.
- Target AABB still determines the needed minimum loop radius for wider/deeper targets.
- The stronger wrap spring remains active, but the previous four-link loop is gone.

### Proximal chain holds and moves the target

The seven proximal segments (model indices 0–6) are no longer treated as a passive tail.

At the end of the 18-tick wrap phase, `TentacleSimulation` snapshots the current physical chain pose. It then receives one world-space `armPoseOffset` from `TentacleBrain`:
- lift: offset moves upward over 12 ticks;
- hold: maintains the lifted offset;
- wind-up: moves the whole arm's distal end backward over 10 ticks;
- throw snap: drives the arm forward over 6 ticks;
- recovery: fades the arm pose back to its captured baseline over 16 ticks.

The offset is distributed quadratically over proximal nodes 1–6: the base node remains pinned, the nodes nearer the grip move more, and the proximal chain bends progressively. A spring motor applies this as acceleration; XPBD still owns node positions, segment lengths, bend constraints, contacts and render synchronization. The simulation does not teleport or rigidly rotate the whole chain.

### Target sequence and launch

The capture/lift/wind-up/throw timings and the sustained 20-tick server launch from Build #106 are retained:
- wrap: 18 ticks;
- lift: 12 ticks, at least 2.4 blocks or 1.35 × target height;
- hold: 4–8 ticks;
- wind-up: 10 ticks, at least 2.4 blocks or 1.35 × average link length;
- forward snap: 6 ticks;
- launch: 20 ticks, 1.25 horizontal velocity, 0.98 horizontal drag, gravity 0.08;
- recovery: 16 ticks.

The open-air horizontal trajectory remains approximately 20.8 blocks, subject to normal block collision clipping.

## Build verification

**BUILD SUCCESSFUL.** GitHub Actions Build #107 passed `:kraken:neoforge:build` on code commit `91ca4bb14eccb42ef915fbc28c1da9c674b636b2`.

- Workflow: [Build #107](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46487041375)
- Artifact ID: `15410026840`
- Artifact ZIP SHA-256: `24e289978e890b8630244df654416b41cf0a46c22eb37cb02b30c769eef40e23`
- Mod JAR SHA-256: `a9ae112697f96770cf258a48c2ebef20eb188f5f914b7cd12c32f53a3e580fda`
- Sources JAR SHA-256: `1067f2a61413730b14d9de18c9f0622e944e7469df2e6372ce63965d33866d99`

The ZIP and both JARs were inspected. Compiled classes include `TentacleSimulation$WrapGeometry`, `TentacleCaptureManager$ThrowData`, the updated `TentacleBrain`, `TentacleEntity` and `EntityPlayerCollisionMixin`. Sources confirm the first wrap node is 7, the three-link model-derived polygon, the arm pose snapshot, proximal-node spring motor and all attack phases.

## Owner runtime status

**Pending.** CI verifies compilation and packaging only. In-game acceptance still requires confirming:
1. segment_07 stays as the anchor/contact link;
2. segment_08 and segment_9_tip visibly fold around the player to form the triangular grip;
3. the seven proximal segments hold the player rather than drooping or remaining detached;
4. the entire arm visibly lifts and bends backward in stage 1;
5. stage 2 is a visibly faster forward snap, followed by an approximately 20-block throw in open terrain;
6. collision clipping, network synchronization, control restoration, recovery and settling are correct.

No slam, damage, block-breaking escape, severing or detached ragdoll is added.


## Superseded by Build #110

Build #110 replaces the old Player Entity.move-only capture path with Player-only passenger anchoring and replaces the approximate terminal loop with a closed triangle using the individual rest length of each of the three terminal links. Mobs retain their previous movement path. See TEST_REPORT_025_PLAYER_PASSENGER_FIX_AND_CLOSED_TRIANGLE.md and [Actions #110](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46491357396).