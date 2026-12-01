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
