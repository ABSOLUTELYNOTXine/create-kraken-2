# Test Report 027 — Adaptive downward reach and target selection

Date: 2026-11-30  
Branch: feature/kraken-tentacle-prototype  
Minecraft: 1.21.1 / NeoForge  
Base: Build #112, code commit `bfd7e6d21fc3af18ac2e1ec74923d69f9d331c40`

## Owner report

- The tentacle could no longer lower toward its target.
- It could remain committed to a distant target while a closer Mob stood within its reach in front of it.
- The target selector should reason about actual reach and compare alternatives rather than blindly following the first valid target.

## Source findings

1. The idle spring restored every chain node toward the upright rest pose at full strength even while the target motor was active. After Build #112 this drive had been increased to `0.18`, while target steering was still `0.16`. The two forces competed during downward pursuit.
2. KrakenMind reserved every valid current target before considering new candidates, so a closer Mob could not replace a distant target until the old target left the candidate list.
3. Candidate scoring was almost entirely tip-distance based (`tipDistance + baseDistance * 0.04`). It could prefer something near the current elevated tip even when another target was much closer to the tentacle root.

## Changes

### Downward pursuit without deleting idle

When target steering is active, the upright idle-restoring muscle contribution is scaled to 12%. When no target is assigned or route planning is blocked, the idle baseline remains at full strength. Existing XPBD constraints, gravity, damping, target steering gain and collision response are otherwise unchanged.

### Reach-aware target score

The candidate scan is centered around the entity's root. A target must be within 90% of the sum of physical chain rest lengths, preserving a margin for a bent chain rather than chasing the theoretical full-extension limit.

Candidates are scored primarily by distance from the root to the nearest point on the target bounds, with a smaller tip-distance term, a quadratic penalty near maximum reach, and small memory/movement penalties. New targets still require the existing visible block-collision ray; this is not omniscient targeting.

### Cooperative re-evaluation

Every two ticks, KrakenMind now compares all available tentacle/target pairs, including the current assignment. It uses a 0.55-average-link retention bonus to prevent target thrashing while allowing a materially better target to take over. Assignment remains one-to-one within an owner group. A target already captured or still in its throw-control window stays reserved to its current tentacle.

## Verification boundary

**GitHub Actions compile/package verification: SUCCESS, Build #113.**

- Code commit: `3c392ab8f6a3932daf6440a26f85fa5736e9266e`
- Workflow: [Build #113](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46499082078)
- Artifact ID: `15416405855`
- ZIP SHA-256: `ebd9b6ba4d2b78345f6ce983a43c38992dd57a6ccc74fa5b22812a6b160980e2`
- Mod JAR SHA-256: `5ff8c25250097058e8e730963074334f7ddc92f7795f54b6bba13d2128c0e41f`
- Sources JAR SHA-256: `11591215a7cbb1f39f40daf12138ef5d2b9e9a3175cab8f317803f8bf74ce330`

The downloaded artifact ZIP and JAR contents were inspected. Compilation and packaging passed. **Runtime approval is pending.**

Owner test matrix:
1. Place a Mob notably below the tip and confirm the tentacle bends down to pursue it.
2. Place a Mob to the side and confirm the chain can lower/turn rather than holding its upright rest pose.
3. Assign a farther Mob, then place a closer Mob within reachable range in front. Confirm the closer Mob can replace the distant target.
4. Keep two Mobs at similar distances and confirm the target does not switch every two ticks.
5. With two tentacles sharing one owner UUID, confirm they do not pursue the same unclaimed Mob.
6. Put a block in the route and confirm local waypoint navigation still retries without disabling idle forever.
7. Remove all targets and confirm the original continuous idle motion returns at full strength.
