# Kraken body, tentacle mounts and cooperative control

Status: owner-approved architectural direction, 2026-11-30. Implementation details that depend on the final Blockbench body asset remain open.

## 1. Two primary model assets

The Kraken will use two primary authored model assets:

1. **Central body model** — the body mesh, attachment-point locators for the tentacles, and the beak as a decorative part.
2. **Tentacle model** — the existing independently simulated tentacle asset. It remains a separate reusable model and simulation instance.

The beak is decorative at this stage. It does not yet define an attack, player interaction, damage channel, or gameplay collider. It can later receive its own behavior without coupling it to the tentacle chain renderer.

## 2. Body attachment points

The body model will contain one attachment locator for each tentacle. These are transform markers, not necessarily visible geometry. Each locator must provide:

- a stable identifier/index;
- a position in body-local coordinates;
- a local orientation describing the neutral direction of the tentacle root;
- a pivot position around which the mount can rotate.

Recommended authoring approach: use named empty/helper groups in the Blockbench outliner, with pivots placed exactly at the body-side attachment points. The precise group names and hierarchy will be finalized after the owner supplies the body .bbmodel; do not invent mesh geometry or alter the tentacle asset to compensate for a misplaced socket.

The total number of active tentacles is **not finalized**. Six is the current likely direction, but six versus eight remains open. The architecture must discover/use the available mount locators and create the corresponding number of tentacle instances rather than hardcoding eight.

## 3. Body-side rotating mount and tentacle-side base

Every tentacle has a base. In the current tentacle asset, segment_00_base is the tentacle-side root segment/pivot and the first chain node is the pinned base point.

The body-side locator becomes a **rotating mount/socket** for that base:

- the socket pivot stays attached to the body;
- the socket can rotate relative to the body;
- the tentacle's pinned root follows the socket's world position;
- the root orientation / first-link boundary direction follows the socket orientation;
- the rest of the chain remains a flexible XPBD simulation and bends independently after the base.

This distinction is important: rotating the socket must not rotate the entire tentacle as one rigid object. The socket supplies the boundary transform at the root; the tentacle solver remains responsible for all downstream nodes, bending, inertia, contacts, and shape.

The allowed rotation axes, angular limits, and whether the joint is torque-driven or target-orientation-driven are deliberately left open until the body model's socket pivots and intended motion are reviewed. Do not assume a specific yaw/pitch range now.

## 4. Transform ownership and attachment lifecycle

A body/root Kraken controller owns the body transform, mount transforms, and the set of attached tentacle identities. Each tentacle remains an independent entity/agent with its own simulation and brain.

A tentacle attachment must identify its parent Kraken and mount index (or equivalent stable locator ID). The relation must survive save/load and entity tracking; a one-time spawn at the socket position is not sufficient. If the body moves or a socket rotates, the tentacle root boundary must follow it on the authoritative server and be synchronized to clients.

World transforms must be composed from:

1. body world transform;
2. body-local attachment locator transform;
3. runtime socket/joint rotation.

Do not mix model-local, entity/world, SubLevel-local, and render coordinates. Use the same authoritative mount pose for the chain solver, collision rig, and renderer so the visible base and physical anchor cannot drift apart.

The body is the structural owner of attachment points, not a monolithic animator. It must not directly set every tentacle node or dictate the complete chain shape each tick.

## 5. Cooperative AI ownership

The intended AI hierarchy is:

- **KrakenMind** — one coordinator per Kraken. Maintains shared awareness and a task board, assigns/reassigns work, and prevents unnecessary duplication.
- **TentacleBrain** — one independent brain per tentacle. Executes its assigned task locally, chooses its local approach and motion intent, and reports progress, failure, contacts, and availability.
- **TentacleSimulation** — continues to own the flexible chain physics. It consumes root boundary/mount pose and approved movement/force intents; it does not become a task planner.

The coordinator should prevent all tentacles from blindly selecting the same target. Use explicit task reservations/leases and assignment evaluation. A task/target may allow one tentacle or several depending on its role/capacity; intentional multi-tentacle cooperation must be represented as separate roles or contact slots, not as accidental duplicate pursuit.

A possible assignment score can consider travel distance, reachability, current role, load, current target commitment, and whether the task is already covered. Exact weights and target capacity rules are not decided yet and must be developed from tests rather than guessed.

The coordinator distributes goals and constraints, not per-node coordinates. Every tentacle can still respond locally to obstacles and contacts without waiting for the central brain to animate it.

## 6. Decisions fixed now and details left open

Fixed by the owner:

- two main model assets: central body and tentacle;
- body model contains the tentacle attachment locators;
- every tentacle attaches by its root/base to a body-side mount;
- the body-side mount rotates to provide root mobility;
- the tentacle chain remains soft and independently simulated after the mount;
- the beak is decorative for now;
- the number of tentacles is not fixed yet; six is likely, but support must not be hardcoded to six or eight;
- multi-tentacle coordination is required.

Still open:

- final tentacle count;
- final body model/outliner hierarchy and locator names;
- number and limits of rotational degrees of freedom per mount;
- mount motor/physics implementation;
- exact task types, capacities, and assignment-score weights;
- beak gameplay and collision behavior.

## 7. Suggested implementation order

1. Owner completes the central body Blockbench model with named mount locators and decorative beak.
2. Parse and visualize the locator transforms without spawning tentacles; verify their positions and neutral directions against the model.
3. Add a root mount transform to the tentacle entity/simulation. Prove that the pinned base follows the socket while the downstream chain stays flexible.
4. Add runtime socket rotation and verify that the chain bends naturally rather than rotating rigidly.
5. Add the per-Kraken KrakenMind task board and a small number of TentacleBrain instances.
6. Test cooperation with deliberately simple targets and role slots before integrating real ship recognition or combat behavior.
7. Scale the same data-driven implementation to the owner's final tentacle count.

The body model can be authored in parallel with the first brain work. The code should not guess its final socket transforms before the actual asset is available.


## 8. First AI code integration

The first behavior foundation is implemented without requiring the body asset:

- a standalone tentacle gets an independent `TentacleBrain`;
- the future body can group multiple tentacles by calling `attachToKraken(ownerUUID, mountIndex)`;
- owner UUID and mount index persist in tentacle NBT;
- `KrakenMind` groups active tentacles by owner UUID and assigns reachable Mob targets one-to-one by default;
- each brain outputs a tip goal, while the XPBD solver handles the actual movement.

Until a central body entity exists and attaches several tentacles to the same owner UUID, separate `/summon` instances are separate coordination groups. Thus the current build can demonstrate one tentacle approaching a Mob, but cannot yet demonstrate the final six-tentacle team in-game. This avoids fake proximity-based grouping. Build and implementation status: `TEST_REPORT_015_COOPERATIVE_TENTACLE_BRAIN.md`.


## 9. Future combat and escape behavior

The body/mount system must expose enough stable tentacle ownership and geometry for the future behaviors in `TENTACLE_COMBAT_CAPTURE_BEHAVIOR.md`. The central KrakenMind coordinates tasks and reservations; each TentacleBrain performs local wrapping/escape intent; TentacleSimulation keeps ownership of all chain nodes and physical response. Capture must be a multi-segment procedural wrap, not a mounted passenger. All distances and wrap positions must follow the resized tentacle asset and rest lengths. The detailed slam, throw, severed-ragdoll and enclosure-escape requirements are recorded in that document and are not yet implemented.
## 10. Manual showcase grouping before the body entity exists

Separate `/summon` instances remain independent by default. For a controlled showcase test only, `TentacleEntity.getKrakenOwnerId()` may derive a deterministic owner UUID from a scoreboard tag named `kraken-team:<id>`. Apply the same tag to the intended tentacles to make KrakenMind coordinate them. Example:

~~~mcfunction
/tag @e[type=create_kraken:tentacle,limit=2,sort=nearest] add kraken-team:showcase
~~~

The explicit persisted `KrakenOwner` UUID set by `attachToKraken(ownerUUID, mountIndex)` always takes precedence over a scoreboard tag. This is not proximity-based grouping and does not merge unrelated nearby Kraken instances. The tag is a temporary integration bridge for manually spawned showcase arms; the eventual body/mount entity remains the production source of owner identity and socket index.
 
## 11. Current manual test-team ownership rule (Build #177)

The earlier section describing separate untagged /summon instances as separate coordination groups is superseded for the current standalone prototype test stage.

- If a tentacle has attachToKraken(ownerUUID,mountIndex), that explicit owner and socket index take precedence.
- Otherwise, the first kraken-team:<id> scoreboard tag supplies a deterministic team UUID.
- Otherwise, an unmounted and untagged test tentacle resolves to one deterministic default test owner per dimension. This lets two nearby manual summons share one KrakenMind without proximity heuristics.

Thus, for two appended test arms in one dimension, no tag is required. To keep separate manually summoned prototype teams apart, apply different tags to the intended members:

~~~mcfunction
/tag @e[type=create_kraken:tentacle,limit=2,sort=nearest] add kraken-team:showcase_a
~~~

Use a different suffix such as showcase_b for another team. Do not rely on the dimension-wide default grouping to represent multiple independent Kraken bodies; the real production solution remains one body entity assigning explicit owner UUID and mount indices.
