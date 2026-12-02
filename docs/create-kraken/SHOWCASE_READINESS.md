# Create: Kraken — presentation readiness

**Status: NOT READY**

Current branch: rebuild/build104-foundation  
Current source candidate: Build #177, commit 0a61f337ca569e092d8e83d021542ce916363137  
Build verification: GitHub Actions run 46899337221 passed compile/package.

## Runtime status

Build #175 was rejected by the owner after an in-game test on 2026-12-02. The reported issues were:
- tentacles overlap and interfere rather than behaving as a team;
- they repeatedly fail to reach the Player;
- the segment-7/8/9 capture triangle is loose and visually unconvincing;
- the tip fails to find and pass through openings reliably;
- the captured entity is not carried out into open space before the throw.

The supplied log confirms a team-identity problem: two test tentacles repeatedly assign the same Player as CAPTURE_TARGET under different owner UUIDs (both mount=-1), with no FLANK_PLAYER assignments. See TEST_REPORT_051_RUNTIME_REJECTION_AND_BUILD177_PATH_COORDINATION_CAPTURE_EXTRACTION.md.

Build #177 addresses those code-level causes and compiles successfully. No Build #177 in-game result has been supplied yet. **Do not treat CI success as presentation approval.**

## What Build #177 changes

- Untagged standalone test tentacles share a deterministic default test owner per dimension. Explicit owner UUIDs and kraken-team:<id> tags override this default.
- Root steering follows the current route waypoint while navigating, rather than fighting the tip by always facing the target.
- A* searches a wider local area with a larger expansion budget. Clearance-expanded block geometry is indexed in every cell it overlaps.
- Capture bounds follow the effective target position during the three-link wrap.
- The brain measures actual world-space closure error for nodes 7–10 and will not proceed to lift until segment-7 support and the terminal triangle have settled.
- A mandatory EXTRACTING phase plans and follows a path for the complete captured body. It checks body-sized openings, proximal-chain reach, free space at the destination, and swept volume for the wind-up/release stroke. When no safe route exists, the target remains held instead of being thrown into the hull.

Full details and acceptance steps: TEST_REPORT_051_RUNTIME_REJECTION_AND_BUILD177_PATH_COORDINATION_CAPTURE_EXTRACTION.md.

## Asset and scope state

The Kraken resource tree still contains one authored entity model: tentacle.bbmodel. Inspection records 42 cube elements, ten segment groups (segment_00_base through segment_9_tip), a tentacle_root, one embedded 512×512 texture, and zero authored keyframe animation tracks. Motion remains driven by the physical XPBD chain and procedural controller.

The current module still lacks the central Kraken body entity/model, final body mount locators, authored tentacle clips, dedicated Kraken sound assets, autonomous ship classification/hunting, distributed ship restraint, slam/severing and detached ragdoll behavior. These are separate presentation requirements and are not implied by Build #177.

## Required runtime gate before showing

1. Two arms in one default test group: one CAPTURE, one FLANK, one shared target owner.
2. Separate tagged test groups and explicit attached owner UUIDs do not cross-coordinate.
3. Small, offset and overhead openings: tip fits only where its own clearance fits.
4. A rotated/moving Sable ship opening: route and perception both respect SubLevel collision.
5. Mob and Player capture: physical nodes 7–10 close around the body; segment 7 supports it; target transfer tracks the same moving bounds.
6. No premature transition to LIFTING/THROWING while the triangle is still open.
7. Whole-target extraction through an opening into an open deck/room before wind-up.
8. No safe exit or unsafe back-swing: keep the target held; do not throw into the hull.
9. Existing Player dismount and release velocity remain correct.
10. Profile the intended number of arms and moving Sable ships.

**Current decision: keep developing. Not YouTube-ready.**
