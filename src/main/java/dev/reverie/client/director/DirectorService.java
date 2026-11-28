package dev.reverie.client.director;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.client.camera.CameraController;
import dev.reverie.client.compat.ClockBridge;
import dev.reverie.client.world.PlayerLookup;
import dev.reverie.client.world.TerrainScanner;
import dev.reverie.core.camera.CameraSample;
import dev.reverie.core.camera.ShotSettings;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.director.CinematicDirector;
import dev.reverie.core.director.EditPlan;
import dev.reverie.core.director.PlannedShot;
import dev.reverie.core.director.RegenMode;
import dev.reverie.core.project.Marker;
import dev.reverie.core.project.Project;
import dev.reverie.core.scene.Scene;
import dev.reverie.core.scene.SceneAnalyzer;
import dev.reverie.core.scene.SubjectInfo;
import dev.reverie.core.snapshot.PlayerSnapshot;
import dev.reverie.core.task.TaskHandle;
import dev.reverie.core.task.TaskPriority;
import dev.reverie.core.util.Vec3d;
import dev.reverie.core.world.TerrainGrid;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;

/**
 * Runs "Generate edit" and single-shot regeneration. Game-thread flow: capture an immutable snapshot of the
 * world inputs, read the terrain a few columns per tick ({@link TerrainScanner}), then hand the finished
 * grid to a worker that analyses scenes and runs the director. The result is applied back on the game thread.
 * Quality scores stay inside the director and are never shown.
 */
public final class DirectorService {

    public enum State { IDLE, SCANNING, DIRECTING }

    private enum Kind { GENERATE, REGENERATE }

    private record Job(Project project, Kind kind, Set<ShotStyle> styles, double seconds, int index, RegenMode mode,
                       String shotId, Vec3d viewerPos, double viewerPitch, List<SubjectInfo> players,
                       List<Marker> markers, Map<ShotStyle, ShotSettings> settings, int timeTicks, long seed,
                       EditPlan planCopy) {
    }

    private record Result(EditPlan plan, PlannedShot shot) {
    }

    private final ReverieRuntime rt;
    private State state = State.IDLE;
    private TerrainScanner scanner;
    private TaskHandle<Result> handle;
    private Job job;
    private String message = "";
    private TerrainGrid lastGrid;

    public DirectorService(ReverieRuntime rt) {
        this.rt = rt;
    }

    public State state() {
        return state;
    }

    public boolean busy() {
        return state != State.IDLE;
    }

    /** Last status line for the GUI. */
    public String message() {
        return message;
    }

    /** Terrain-scan progress 0..1 while scanning, otherwise -1. */
    public double progress() {
        return state == State.SCANNING && scanner != null ? scanner.progress() : -1.0;
    }

    // ------------------------------------------------------------------ requests

    /** @return an error message, or null when generation started */
    public String generate(Minecraft mc, Set<ShotStyle> styles, double seconds) {
        String err = precheck(mc);
        if (err != null) {
            return err;
        }
        if (styles.isEmpty()) {
            return "Select at least one shot type";
        }
        CameraSample view = CameraController.currentPose(mc);
        if (view == null) {
            return "Join a world first";
        }
        Job j = capture(mc, Kind.GENERATE, styles, seconds, -1, null, null, view);
        startScan(mc, j, view.pos().x(), view.pos().z());
        return null;
    }

    /** @return an error message, or null when regeneration started */
    public String regenerate(Minecraft mc, int index, RegenMode mode) {
        String err = precheck(mc);
        if (err != null) {
            return err;
        }
        Project p = rt.active();
        EditPlan plan = p.edit();
        if (plan == null || index < 0 || index >= plan.shots().size()) {
            return "That shot no longer exists";
        }
        CameraSample view = CameraController.currentPose(mc);
        if (view == null) {
            return "Join a world first";
        }
        PlannedShot shot = plan.shots().get(index);
        Job j = capture(mc, Kind.REGENERATE, new LinkedHashSet<>(plan.styles()), plan.targetSeconds(), index, mode,
                shot, view);
        Vec3d f = shot.scene().focus();
        if (lastGrid != null && !Double.isNaN(lastGrid.groundAt(f.x(), f.z()))) {
            state = State.DIRECTING; // terrain around this shot is already known
            startDirecting(j, lastGrid);
        } else {
            startScan(mc, j, f.x(), f.z());
        }
        return null;
    }

    public void cancel() {
        if (handle != null) {
            handle.cancel();
        }
        if (state != State.IDLE) {
            state = State.IDLE;
            scanner = null;
            job = null;
            message = "Cancelled";
        }
    }

    private String precheck(Minecraft mc) {
        if (rt.active() == null) {
            return "Open or create a project first";
        }
        if (mc.level == null) {
            return "Join a world first";
        }
        if (busy()) {
            return "Already working - cancel first";
        }
        return null;
    }

    private Job capture(Minecraft mc, Kind kind, Set<ShotStyle> styles, double seconds, int index, RegenMode mode,
                        PlannedShot shot, CameraSample view) {
        Project p = rt.active();
        List<SubjectInfo> players = new ArrayList<>();
        for (PlayerSnapshot s : PlayerLookup.loadedPlayers(mc)) {
            players.add(new SubjectInfo(s.uuid(), s.name(), s.pos(), p.roleOf(s.uuid())));
        }
        List<Marker> markers = new ArrayList<>();
        for (Marker m : p.markers()) {
            Marker copy = Marker.fromJson(m.toJson());
            if (copy != null) {
                markers.add(copy);
            }
        }
        Map<ShotStyle, ShotSettings> settings = new EnumMap<>(ShotStyle.class);
        for (ShotStyle s : ShotStyle.values()) {
            if (s.generatable()) {
                settings.put(s, p.shotSettings(s).copy());
            }
        }
        int ticks = -1;
        WorldControl wc = WorldControl.read(rt, mc);
        if (wc.known) {
            ticks = wc.ticks;
        }
        EditPlan planCopy = kind == Kind.REGENERATE ? EditPlan.fromJson(p.edit().toJson()) : null;
        return new Job(p, kind, styles, seconds, index, mode, shot == null ? null : shot.id(), view.pos(),
                view.pitch(), players, markers, settings, ticks, System.nanoTime() ^ 0x5DEECE66DL, planCopy);
    }

    /** Time of day for the lighting estimate: the user's override if set, otherwise the world clock. */
    private record WorldControl(boolean known, int ticks) {
        static WorldControl read(ReverieRuntime rt, Minecraft mc) {
            var w = rt.world();
            if (w.timeEnabled()) {
                return new WorldControl(true, w.timeTicks());
            }
            long t = ClockBridge.readTicks(mc);
            return t < 0 ? new WorldControl(false, -1) : new WorldControl(true, (int) Math.floorMod(t, 24000L));
        }
    }

    private void startScan(Minecraft mc, Job j, double cx, double cz) {
        job = j;
        scanner = new TerrainScanner(mc, cx, cz, rt.settings().analysisRadius);
        state = State.SCANNING;
        message = "Scanning terrain...";
    }

    // ------------------------------------------------------------------ per-tick

    public void tick(Minecraft mc) {
        if (state != State.SCANNING || scanner == null) {
            return;
        }
        if (rt.active() != job.project()) {
            cancel();
            message = "Cancelled: the project was closed";
            return;
        }
        try {
            if (scanner.step(rt.settings().scanColumnsPerTick)) {
                TerrainGrid g = scanner.grid();
                scanner = null;
                lastGrid = g;
                startDirecting(job, g);
            }
        } catch (RuntimeException e) {
            fail("Terrain scan failed: " + ReverieRuntime.rootMessage(e));
        }
    }

    private void startDirecting(Job j, TerrainGrid grid) {
        job = j;
        state = State.DIRECTING;
        message = j.kind() == Kind.GENERATE ? "Directing edit..." : "Regenerating shot...";
        handle = rt.scheduler().submit("Director", TaskPriority.INTERACTIVE, ctx -> {
            List<Scene> scenes = SceneAnalyzer.analyze(grid, j.viewerPos(), j.players(), j.markers());
            Map<String, Marker> byId = new HashMap<>();
            for (Marker m : j.markers()) {
                byId.put(m.id(), m);
            }
            CinematicDirector.Context dc = new CinematicDirector.Context(grid, scenes, j.styles(),
                    st -> j.settings().getOrDefault(st, new ShotSettings()), byId, j.viewerPos(), j.viewerPitch(),
                    j.timeTicks());
            if (j.kind() == Kind.GENERATE) {
                return new Result(CinematicDirector.generate(dc, j.seconds(), j.seed(), ctx::isCancelled), null);
            }
            CinematicDirector.regenerate(dc, j.planCopy(), j.index(), j.mode(), j.seed());
            return new Result(null, j.planCopy().shots().get(j.index()));
        });
        handle.whenDone(rt.mainExecutor(), (res, err) -> finish(j, res, err));
    }

    private void finish(Job j, Result res, Throwable err) {
        if (job != j) {
            return; // cancelled (or replaced) while the worker was still running
        }
        state = State.IDLE;
        handle = null;
        job = null;
        if (err != null) {
            Throwable root = err;
            while ((root instanceof java.util.concurrent.CompletionException || root instanceof java.util.concurrent.ExecutionException)
                    && root.getCause() != null) {
                root = root.getCause();
            }
            if (root instanceof CancellationException || root instanceof CinematicDirector.CancellationRequested) {
                message = "Cancelled";
            } else {
                fail(ReverieRuntime.rootMessage(root));
            }
            return;
        }
        if (rt.active() != j.project()) {
            message = "Discarded: the project was closed";
            return;
        }
        Project p = j.project();
        if (j.kind() == Kind.GENERATE) {
            p.setEdit(res.plan());
            rt.markDirty();
            message = "Generated " + res.plan().shots().size() + " shots, "
                    + Math.round(res.plan().totalDuration()) + " s";
        } else {
            EditPlan plan = p.edit();
            if (plan != null && j.index() < plan.shots().size() && plan.shots().get(j.index()).id().equals(j.shotId())) {
                plan.shots().set(j.index(), res.shot());
                rt.markDirty();
                message = "Shot " + (j.index() + 1) + " regenerated";
            } else {
                message = "Discarded: the edit changed meanwhile";
            }
        }
        rt.toast(message);
    }

    private void fail(String msg) {
        state = State.IDLE;
        scanner = null;
        job = null;
        message = msg;
        rt.toast(msg);
    }

    // ------------------------------------------------------------------ shot actions (game thread)

    public boolean previewShot(Minecraft mc, int index) {
        EditPlan plan = rt.active() == null ? null : rt.active().edit();
        if (plan == null || index < 0 || index >= plan.shots().size()) {
            return false;
        }
        var path = plan.shots().get(index).path();
        return path != null && CameraController.startPlayback(mc, path);
    }

    public void setActiveVersion(int shotIndex, int versionIndex) {
        EditPlan plan = rt.active() == null ? null : rt.active().edit();
        if (plan != null && shotIndex >= 0 && shotIndex < plan.shots().size()) {
            plan.shots().get(shotIndex).setActive(versionIndex);
            rt.markDirty();
        }
    }

    public void keepOnlyActive(int shotIndex) {
        EditPlan plan = rt.active() == null ? null : rt.active().edit();
        if (plan != null && shotIndex >= 0 && shotIndex < plan.shots().size()) {
            plan.shots().get(shotIndex).keepOnlyActive();
            rt.markDirty();
        }
    }

    public void clearEdit() {
        Project p = rt.active();
        if (p != null && p.edit() != null) {
            p.setEdit(null);
            rt.markDirty();
        }
    }
}
