# Test Report 034 — Expanded perception, exploratory search and tip-first capture

## Scope

Build #158 improves the existing autonomous tentacle agent without replacing the XPBD chain simulation, its 42 model-derived OBBs, the capture manager, passenger synchronization, or the Build #154 Player release path.

## Perception

- The brain now tests line of sight from four real points on the distal chain: the tip and the midpoints of model segments 9, 8 and 7.
- A target is acquired only when at least one of those points has an unobstructed block-collision ray to an inset lower-torso point on the target AABB. This is multi-point local perception, not through-wall sensing.
- During pursuit the same points refresh the target observation. If all are occluded, the brain uses only the stored last observation and bounded velocity prediction; it does not read the hidden target's current position as a new observation.
- On assignment, the already-visible position is recorded immediately. This prevents a target that moves behind a wall between coordinator and tentacle ticks from being dropped before the first memory sample.
- Target memory is 50 ticks (2.5 seconds), velocity lead is 1.25 ticks, and candidate capacity is 16. Movement speed remains only a small score penalty, so a moving target is not automatically discarded.

## Search movement

- The autonomous search goal now traces a larger, multi-frequency 3D sweep relative to the current average rest-link length: horizontal X amplitude 0.55 links, vertical amplitude 0.18 links and Z amplitude 0.42 links.
- Search steering rises from 0.003 to 0.022, while active target steering remains 0.16. Existing XPBD idle muscle, damping, constraint solver, node velocity limits and model geometry are unchanged.
- Idle base yaw sweep rises from 0.12 to 0.22 degrees per game tick. Target-facing yaw behavior and capture-phase yaw lock remain unchanged.

## Capture contact order and readability

- Capture initiation now requires collision with the actual tip link (segment index 9), instead of any of the three terminal links (indices 7, 8 or 9). Segments 8 and 7 therefore participate in closing the wrap after the tip first makes contact.
- The visible HOLDING phase now lasts 36–56 ticks (1.8–2.8 seconds) rather than 4–8 ticks (0.2–0.4 seconds). The deterministic per-capture variation remains.

## Verification boundary

This change does not add a central Kraken body, attach summoned tentacles to a common owner, assign multi-tentacle roles, recognize Aeronautics ships as prey, add sounds, or implement slam/severing/escape behavior. Standalone /summon create_kraken:tentacle remains one autonomous agent. Group behavior still requires the future body/mount integration described in KRAKEN_BODY_AND_TENTACLE_MOUNT_DESIGN.md.

Build #158 compilation and packaging must be verified by GitHub Actions. Even after CI passes, the following remain Minecraft runtime checks:
1. The larger search sweep remains fluid and does not make the chain twitch or scrape excessively.
2. A Mob/Player is acquired when visible to one distal segment while the tip itself is occluded, and is not acquired through opaque blocks.
3. Target memory expires after the last-observed window instead of tracking hidden positions.
4. The tip link makes first contact before the terminal wrap closes; the resulting capture remains reliable for differently sized targets.
5. The longer hold is visually readable, and the already accepted Player release/dismount behavior remains intact.

No Minecraft runtime result is claimed by this report.


## GitHub Actions verification

Build #158 GitHub Actions compile/package: **SUCCESS** on code commit `bdddaacc883557a00d975e67dd735579981942f4`; run [46744484698](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46744484698), artifact ID `15538519057`, artifact SHA-256 `d7f3e6d9d6e014b4239d1e55391182aff4412b1f0c8585579ae204c2f4b69ff3`. This verifies CI compilation and packaging only; it does not claim Minecraft runtime acceptance.

Minecraft runtime behavior remains unverified.