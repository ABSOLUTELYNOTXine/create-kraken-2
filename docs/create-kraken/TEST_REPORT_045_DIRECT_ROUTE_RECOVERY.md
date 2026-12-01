# Test Report 045 — direct-route recovery after obstruction clears

## Finding

The local obstacle planner retained an already-selected waypoint while its first leg remained clear, even if the obstruction between the tip and the target had since disappeared. The appendage would finish the now-unnecessary detour before returning to a direct approach.

## Correction

- While a waypoint is active, the brain now first tests whether the direct tip-to-target block-collision ray is clear again.
- If clear, it discards the stale waypoint, clears the blocked flag, resets the retry/progress timer, and falls through to the ordinary direct-route decision in the same tick.
- If the direct route remains blocked, the selected waypoint is retained and the existing arrival/stall/rejection logic is unchanged.
- No change to waypoint scoring, target memory, sensing points, motor strength, XPBD physics or capture.

## Verification boundary

Build #170 must pass Actions. Runtime matrix:
1. Acquire a target behind a single solid block and observe a detour.
2. Remove the obstruction while the tip is still en route to the waypoint; verify the tip returns to direct approach rather than completing the obsolete arc.
3. Keep the obstruction in place; verify the waypoint remains stable and no oscillation is introduced.
4. Move the target around an obstacle; confirm existing target-movement replanning still works.
5. Confirm opaque blocks remain respected by the direct and waypoint rays.

No Minecraft runtime result is claimed.


## Build #170 Actions and artifact verification

Build #170: **GitHub Actions SUCCESS**; code commit `6ff1186b366b62aa2b8a0574eef200d9637b21ff`; run [46752292365](https://github.com/ABSOLUTELYNOTXine/create-kraken-2/actions/runs/46752292365); artifact ID `15541919911`; ZIP SHA-256 `3c49cc34745fed7bead61baee0360f971aa02f536d50d52c2419d08f970c7c2a`; mod JAR SHA-256 `17c769f0a13f7218634ccf644fd133f94a67a38aac7385ebba63ec3a599ce914`; sources JAR SHA-256 `b72f97d09442dcad115581dc6888b9ec9139b75cdaff7ca3c7a0ca6a69da507f`. CI proves compile/package, not Minecraft runtime acceptance.

The ZIP and mod JAR were downloaded and hashed. Bytecode inspection confirms the active waypoint is cleared when the direct tip-to-target ray is clear, before the old waypoint-follow branch can return.
