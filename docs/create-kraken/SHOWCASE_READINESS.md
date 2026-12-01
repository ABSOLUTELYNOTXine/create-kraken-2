# Create: Kraken — presentation readiness

## What the current branch actually contains

Branch: `rebuild/build104-foundation`. The current code stage in this document is Build #171, after focused hunting, navigation and capture-state fixes.

The current autonomous creature unit is a **single physically simulated tentacle**. It uses actual Blockbench segment geometry and an XPBD chain, senses LivingEntity targets from four distal-chain points, retains bounded observation memory, turns/searches, approaches, locally detours around obstacles, starts capture only after segment-9 tip contact, wraps through the terminal links, holds and throws.

This is not a grid navmesh and it does not use omniscient target coordinates through walls. It uses local block-collision rays and limited waypoints around the current obstacle. If a route opens, it abandons the stale detour. If a target is genuinely lost, it investigates a frozen last-known position; if another appendage captures it, it resumes ordinary search instead of treating the prey as lost.

The physical simulation remains the existing XPBD chain with four substeps, ten solver iterations and model-derived collision geometry. These hunting changes do not replace that simulation.

## Actual asset state

The Kraken resource tree currently contains one entity model: `tentacle.bbmodel`.

Direct inspection of its Blockbench JSON shows:
- 42 cube elements;
- ten segment groups, from `segment_00_base` through `segment_9_tip`;
- a `tentacle_root` group;
- one embedded 512×512 texture;
- zero authored keyframe animation tracks.

Visible movement is driven by the physical chain and procedural motor, not authored Blockbench animation clips. There is currently no central Kraken body model/entity asset in the Kraken module and no dedicated Kraken sound folder or `sounds.json`.

## What Builds #158–#171 changed

| Build | Change | Verification |
|---|---|---|
| #158 | Four-point distal perception, expanded 3D search, segment-9-first capture, readable hold | Actions and artifact |
| #159 | Target commitment hysteresis | Actions |
| #160 | Progressive close-range physical lunge | Actions |
| #161 | Cheap reach prefilter before perception rays | Actions |
| #162 | Frozen last-known-position investigation | Actions |
| #163 | First physical sublevel telemetry attempt; failed compile because direct Aeronautics balloon types are not on Kraken compile classpath | Failure recorded |
| #164 | Corrected Sable-only telemetry probe | Actions and artifact |
| #165 | Bounded root yaw sector instead of indefinite one-way sweep | Actions and artifact |
| #166 | Root yaw obeys target observation memory; no hidden live-AABB focus | Actions and bytecode |
| #167 | UUID phase initialized after entity load, not in constructor | Actions and bytecode |
| #168 | Capture ownership checked against the exact holder tentacle | Actions and bytecode |
| #169 | External capture does not trigger false lost-prey investigation | Actions and bytecode |
| #170 | Obsolete detour removed once direct block line becomes clear | Actions and bytecode |
| #171 | Rejected-waypoint penalty cleared when navigation context resets | Actions and bytecode |

## Before calling it presentation-ready

### Required Minecraft runtime pass

1. Spawn one Big and one Small tentacle separately. Confirm scale, root anchoring, render culling and idle movement.
2. Watch idle search for at least two full 9-second sector cycles. It should scan smoothly without visible snapping or repetitive mechanical jitter.
3. Place a target in clear view at near, middle and far reach. Confirm acquisition, stable target commitment and readable final approach acceleration.
4. Move the target behind an opaque wall. Confirm neither tip nor root tracks its hidden live position. After the 50-tick observation memory expires, confirm the 60-tick frozen-point investigation, then ordinary search.
5. Place one block between tip and prey. Confirm a stable local detour, no continuous waypoint flicker, and immediate direct-route recovery when the obstruction is removed.
6. Keep the obstacle and move the target around it. Confirm local replanning and blocked retry without pushing the tip through the wall.
7. Confirm capture starts only on physical segment-9 OBB contact; inspect segment9/8-to-7 support hand-off, 36–56 tick hold, lift, wind-up and release.
8. Repeat capture with a Mob and a Player. Verify passenger alignment, no teleport, correct dismount anchor, no collision trap, and the previously accepted Player release/throw.
9. Spawn two independent tendrils near the same target. Confirm only the actual holder retains capture, the other resumes search or chooses another target, and it does not circle prey held by its neighbor.
10. Save and reload two tendrils. Confirm root search phase derives from restored UUID and the first scan does not jump.
11. Profile one, three and six attached tendrils in a populated scene. No server-performance improvement is claimed until measured.

### Required art/audio integration

A finished Kraken presentation still needs the owner's central-body model, body-side mount locators, mount transforms shared across simulation/collision/rendering, and dedicated sound assets. These should be integrated against the body/mount design, not replaced with generic placeholder cubes or random vanilla sounds.

### Scope truth

The current code contains a substantially improved hunting controller for a tentacle. It does **not** yet contain the central-bodied Kraken, true mounted multi-tentacle coordination, autonomous ship classification/hunting, distributed ship restraint, authored tentacle animation clips, custom Kraken sounds, slam/severing or detached ragdoll behavior.

GitHub Actions and bytecode inspection prove compile/package and the inspected code paths. They do not prove live Minecraft motion or that the mob looks and feels camera-ready. Only the runtime checklist above can establish that.
