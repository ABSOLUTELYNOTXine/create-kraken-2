# Test Report 015 — Cooperative Tentacle Brain Foundation

Date: 2026-11-30  
Branch: `feature/kraken-tentacle-prototype`  
Code commit: `258ae023e937ddc9663db7625f92c0e5ce3f9c0f`  
Minecraft: 1.21.1 / NeoForge

## Goal

Start the Kraken AI while the owner authors the central body model. The first increment must establish a shared coordinator and independent local tentacle brains without hardcoding a final tentacle count or replacing the XPBD chain with scripted animation.

## Implemented

### TentacleBrain

Each `TentacleEntity` owns one `TentacleBrain`. Its current states are:

- `IDLE` — no currently assigned target;
- `APPROACHING` — steering the tip toward the assigned Mob;
- `CONTACT` — the current tip is within 1.8 blocks of the target point.

The initial target category is Minecraft `Mob`. Player entities are not included. The brain does not attack, damage, grab, or teleport the target.

Each brain gathers up to twelve reachable Mob candidates. The range is derived from the sum of the tentacle model's rest link lengths, with a small allowance, rather than a hardcoded full-Kraken diameter.

### KrakenMind

A `KrakenMind` is created per owner UUID group. The coordinator updates every ten game ticks.

- Valid existing assignments are retained to avoid rapid target switching.
- Remaining tentacle/target pairs are scored by tip-to-target distance plus a small base-distance penalty.
- Pairs are sorted globally and assigned greedily.
- A Mob target has one reservation per Kraken owner group in this initial prototype.
- Tentacles without a unique available target remain idle.

This prevents all tentacles in one attached Kraken group from independently selecting the same Mob. The capacity rule is intentionally simple for the first test; later ship tasks can expose distinct role/contact slots that allow multiple tentacles to cooperate on one ship deliberately.

### Physics integration

The brain supplies a desired world-space tip point. `TentacleSimulation` converts the error into local space and adds a bounded steering acceleration that increases toward the tip. It does not write node positions. The existing XPBD constraints, contact response, gravity, fluid behavior and server-authoritative synchronization remain responsible for the actual chain.

### Future body attachment contract

`TentacleEntity.attachToKraken(ownerId, socketIndex)` establishes stable group ownership and mount index. The owner UUID and mount index are saved in NBT.

A standalone `/summon create_kraken:tentacle` currently uses its own entity UUID as the group owner. Multiple manually summoned tentacles therefore do **not** automatically form one group. They will cooperate after a future central body entity attaches them to its UUID. No proximity-based fake grouping is used.

## Build verification

**BUILD SUCCESSFUL**

GitHub Actions run [#93](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46450656266) passed `:kraken:neoforge:build` on code commit `258ae023e937ddc9663db7625f92c0e5ce3f9c0f`.

- Artifact ID: `15394216573`
- ZIP SHA-256: `f269a4a64b815307bc4323e632afb0f96d9555e7cd3922bcd6715d1b9aa15797`
- JAR: `create_kraken-neoforge-1.21.1-1.3.3.jar`
- JAR SHA-256: `ddd747ab9f354b7532b65da0f337b0c9f32fc3c6e9cde4c8d7a28bd0d77122fb`

The Entity collider Mixin's `collectColliders` target is marked `remap = false` because the ModDevGradle annotation processor has no mapping entry for this NeoForge target. The unused refmap declaration was removed from the Mixin config. CI verifies compile and packaging only; runtime Mixin application and player collision still require in-game confirmation.

## Owner runtime test

1. Install Build #93.
2. In an open area, summon one tentacle: `/summon create_kraken:tentacle`.
3. Spawn a Mob within the tentacle's model-derived reach, for example a zombie or cow.
4. Observe whether the tentacle tip gradually steers toward the Mob while the rest of the chain continues to bend naturally.
5. Move the target around and check that the tip follows smoothly rather than snapping.
6. Move the target outside the derived reach or remove it; the tentacle should clear the task and return to idle behavior.
7. Verify that merely approaching a Mob causes no damage or attack.
8. Check the log for `[Create Kraken mind]` to see the current owner, mount, task and target UUID.
9. Re-test the Build #84 player collision behavior: side blocking, jumping onto the tentacle, standing on it, and walking across while it moves.

The one-tentacle approach behavior can be tested now. Multi-tentacle assignment requires the central body entity to attach multiple tentacles to a shared owner UUID; that integration is not implemented yet. No in-game runtime acceptance is claimed by this report.

## Not implemented

- central body Entity and body model parsing;
- body attachment locator loading and mount rotation;
- automatic creation of the final six/eight tentacle instances;
- Player targeting, grabbing, carrying or damage;
- ship detection/classification and ship-specific roles;
- multi-role reservations for a shared ship target;
- attacks, block destruction, severing, or combat behavior.
 
## Runtime correction — manual summon grouping (Build #177)

The original report correctly described the early coordinator: separate /summon instances were independent until a parent body attached them to a shared owner UUID. That statement is historical and is superseded for the current standalone testing stage.

Build #177 adds a deterministic default test owner per dimension for unmounted, untagged tentacles. This lets ordinary manually summoned test arms cooperate in one prototype group. An explicit kraken-team:<id> scoreboard tag selects a distinct test team, while attachToKraken(ownerUUID,mountIndex) remains authoritative. This is only a test bridge; it is not a substitute for the production body/mount entity.
