# REVERIE

Client-side automated cinematic editor for Minecraft (Fabric, 26.2). **Status: Phase 2 of 6** - see `docs/PHASE1_REPORT.md`, `docs/PHASE2_REPORT.md`.

## Build
- JDK 25, then `./gradlew build` (jar in `build/libs/`). Run with `./gradlew runClient`.
- Core logic tests (no Minecraft needed, JDK 21+): `bash scripts/test-core.sh` (74 tests).

## Use
- **F7** open the studio window - **F8** freecam - **F9** add keyframe - **F10** play/stop path (all rebindable).
- Freecam: your normal movement keys (jump/sneak = up/down, sprint = faster), mouse look, scroll changes speed.
- Sections available now: Generate, Projects, Camera, Players, World (time + weather), Locations, Settings. Others are listed but marked with the phase that delivers them.
- Projects live in `<game dir>/REVERIE/` by default.

## Layout
- `src/main/java/dev/reverie/core` - pure Java (no Minecraft imports): JSON, camera math, shot presets, projects, tasks.
- `src/main/java/dev/reverie/client` - Minecraft-facing code: GUI, camera/world controllers, mixins.
- `docs/API_VERIFICATION.md` - which Minecraft APIs were verified and which are assumed.
