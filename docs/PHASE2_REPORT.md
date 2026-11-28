# REVERIE - Phase 2 report (world analysis + cinematic director)

## Honest build status
- Core (pure Java): compiles with `-Xlint:all -Werror`; **74/74 tests pass** (`bash scripts/test-core.sh`).
- Minecraft-facing code (new: TerrainScanner, DirectorService, Generate/Locations pages): **written, not compiled or run** (no access to Fabric/Mojang Maven here). Phase 1 client code is in the same state until you build it.

## Implemented
- **World analysis**: `TerrainScanner` reads loaded chunks a limited number of columns per tick (default 500, setting) into a `TerrainGrid` heightmap (ground / water / foliage). `SceneAnalyzer` finds peaks, cliffs, valleys, open water, shorelines and forests, plus selected players, a group scene, and your markers. Runs on a worker thread.
- **Location markers** (Locations page): save camera position + direction, 9 types (film here, best viewpoint, landmark, building showcase, player meeting, scenic, opening shot, ending shot, custom), priority 1-5, enable/disable, preferred shot style, rename, delete. Saved in the project.
- **Director** (Generate page): builds one edit from several shot types with an intro / build / climax / outro arc. Uses only the shot types you tick; markers rank first (opening marker opens, ending marker closes); players become subjects with live tracking. Length is set on the page (music arrives in Phase 3).
- **New shot styles (15 generatable total)**: landscape establishing, player tracking, foreground parallax, silhouette, close player composition, group, building showcase (+ the 8 from Phase 1).
- **Obstacle avoidance**: paths are lifted above the terrain heightmap (keyframes and spline overshoot).
- **Internal quality scoring** (smoothness, obstruction, visibility, framing, composition, depth, lighting by time of day, variety, style relevance). Weak shots are regenerated with other scene/style pairs. Scores are never displayed or saved.
- **Single-shot regeneration** (9 modes: camera only, composition, entire shot, another shot type, more cinematic, slower, more dynamic, improve composition, same scene new angle). Only that shot changes; previous takes are kept (`<` `>` to switch, Keep to discard the rest); duration is preserved.
- Per-shot **Play** preview; whole-edit timeline preview is Phase 4.

## Files
Created: `core/world/TerrainGrid`, `core/scene/{Scene,SceneType,SceneAnalyzer,SubjectInfo}`, `core/project/{Marker,MarkerType}`, `core/director/{CinematicDirector,EditPlan,PlannedShot,ShotVersion,ShotQuality,PathAvoidance,RegenMode,ShotRole}`, `client/world/TerrainScanner`, `client/director/DirectorService`, `client/gui/LocationsPage`.
Modified: `ShotStyle/ShotSettings/ShotPresets`, `Project` (markers + edit), `ReverieSettings` (scan radius/speed), `ReverieRuntime`, `ReverieClient`, `ReverieScreen/Page/Section/GeneratePage/SettingsPage`, `CoreTests`.

## Known limits (honest)
- Analysis is a **heightmap**: it cannot see caves, interiors, overhangs or buildings. Player-built structures are not auto-detected - use markers (Building showcase / Landmark).
- Only already-loaded chunks are scanned (radius 32-192 blocks); far terrain is unknown.
- "Parallel" scoring is not parallel yet (one worker task); performance tuning is Phase 6.
- Music-driven pacing, sunrise/sunset timing and weather-aware shots are not in yet (Phase 3 / later). Styles such as follow, walkthrough, detail, dramatic reveal, long wide, environmental transition remain unimplemented.
- New unverified Minecraft APIs: `LevelReader.hasChunkAt/getHeight`, `Heightmap.Types.MOTION_BLOCKING`, `BlockTags.LEAVES` (see `docs/API_VERIFICATION.md`).
