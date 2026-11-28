# REVERIE - Phase 1 report

## Honest build status
- **Core (pure Java, 33+ files): compiled with `-Xlint:all -Werror`, 61/61 tests pass** (`scripts/test-core.sh`).
- **Minecraft-facing client layer (GUI, camera, world, mixins, entrypoint): written but NOT compiled or run.** The authoring environment has no access to Fabric/Mojang Maven, so `./gradlew build` was never executed. Expect a few small compile fixes on first build (see `docs/API_VERIFICATION.md`). Nothing in the client layer should be treated as "working" until you build and try it.
- Nothing was pushed (no GitHub write access); all work is in the local folder.

## Features implemented (in code)
- Fabric 26.2 project setup, architecture split (core / client), keybinds F7-F10 (rebindable).
- Studio GUI with sidebar; sections: Projects, Camera, Players, World, Settings; Generate/Music/Visuals/Typography/Locations/Timeline/Export are listed as "arrives in Phase N" with no fake controls.
- Projects: create, open, save, rename, duplicate, delete (two-click confirm), metadata, per-project folders, backups, autosave, crash recovery, session lock.
- Freecam with smoothing/speed; keyframe camera paths with easing; path playback; 8 generatable shot presets (aerial reveal, flyover, dolly, orbit, crane, slow zoom, pan, overhead) with live player tracking.
- Player selection with roles, saved in the project.
- **Time + weather changer (requested addition):** World section with a time-of-day slider, Sunrise/Noon/Sunset/Midnight buttons, override toggle, and Real/Clear/Rain/Thunder weather buttons. Client-side only, saved per project.
- Worker-thread foundation: prioritised task scheduler (cancel/pause), main-thread executor; file I/O off the game thread.

## Files
Created: everything (repo was empty) - `build.gradle`, `settings.gradle`, `gradle.properties`, wrapper, `fabric.mod.json`, `reverie.mixins.json`, lang file, `README.md`, `TODO.md`, `docs/*`, `scripts/test-core.sh`, `core-tests/.../CoreTests.java`, 64 Java sources under `src/main/java/dev/reverie/{core,client}`.
Modified: none (fresh start).

## Tests performed
Core unit tests only (JSON, math/easing, spline sampling, shot presets, settings, world override, project store/recovery/autosave, scheduler, architecture purity). No in-game testing.

## Known risks / bugs
- Unverified Minecraft APIs listed in `docs/API_VERIFICATION.md`; time override uses reflection and may be unavailable (the World page says so if so).
- Thunder mode darkens sky/rain but gives no lightning.

## Limitations
- FOV changes are whole degrees. Attack/place still act from the real player during freecam. No in-world path drawing. GUI has no scrolling (use GUI scale <= 2). The keybind opens but does not close the GUI (use Esc). Paths are stored inside project.json (the `camera_paths/` folder is reserved).

## Remaining work
Phases 2-6 per the spec, plus the follow-ups in `TODO.md`.
