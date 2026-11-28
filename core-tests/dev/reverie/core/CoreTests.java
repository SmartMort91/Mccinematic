package dev.reverie.core;

import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.CameraSample;
import dev.reverie.core.camera.Easing;
import dev.reverie.core.camera.Keyframe;
import dev.reverie.core.camera.PathPlayer;
import dev.reverie.core.camera.PathSampler;
import dev.reverie.core.camera.ShotContext;
import dev.reverie.core.camera.ShotPresets;
import dev.reverie.core.camera.ShotSettings;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.camera.SubjectTracker;
import dev.reverie.core.project.AutosaveService;
import dev.reverie.core.project.PlayerRole;
import dev.reverie.core.project.Project;
import dev.reverie.core.project.ProjectInfo;
import dev.reverie.core.project.ProjectSnapshot;
import dev.reverie.core.project.ProjectStore;
import dev.reverie.core.project.RecoveryInfo;
import dev.reverie.core.settings.ReverieSettings;
import dev.reverie.core.settings.SettingsStore;
import dev.reverie.core.task.MainThreadExecutor;
import dev.reverie.core.task.TaskHandle;
import dev.reverie.core.task.TaskPriority;
import dev.reverie.core.task.TaskScheduler;
import dev.reverie.core.task.TaskState;
import dev.reverie.core.util.FileUtil;
import dev.reverie.core.util.Json;
import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;
import dev.reverie.core.world.WeatherMode;
import dev.reverie.core.world.WorldOverride;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Dependency-free test runner for the Minecraft-independent core. Run with scripts/test-core.sh.
 * Exit code 1 if any test fails.
 */
public final class CoreTests {

    private interface Body {
        void run() throws Exception;
    }

    private static int passed;
    private static final List<String> failures = new ArrayList<>();

    private static void test(String name, Body body) {
        try {
            body.run();
            passed++;
            System.out.println("  ok   " + name);
        } catch (Throwable t) {
            failures.add(name + ": " + t);
            System.out.println("  FAIL " + name + " -> " + t);
            t.printStackTrace(System.out);
        }
    }

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    private static void eq(Object expected, Object actual, String msg) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(msg + " (expected " + expected + ", got " + actual + ")");
        }
    }

    private static void near(double expected, double actual, double tol, String msg) {
        if (Math.abs(expected - actual) > tol || Double.isNaN(actual)) {
            throw new AssertionError(msg + " (expected " + expected + " +/- " + tol + ", got " + actual + ")");
        }
    }

    private static Path tempDir() throws IOException {
        return Files.createTempDirectory("reverie-test");
    }

    private static void cleanup(Path dir) {
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException ignored) {
            // best effort
        }
    }

    public static void main(String[] args) throws Exception {
        System.out.println("REVERIE core tests");
        jsonTests();
        mathTests();
        cameraTests();
        presetTests();
        settingsTests();
        worldTests();
        projectTests();
        recoveryTests();
        autosaveTests();
        schedulerTests();
        purityTests();

        System.out.println();
        System.out.println(passed + " passed, " + failures.size() + " failed");
        if (!failures.isEmpty()) {
            failures.forEach(f -> System.out.println("  - " + f));
            System.exit(1);
        }
    }

    // ------------------------------------------------------------------ JSON

    private static void jsonTests() {
        System.out.println("[json]");
        test("round trip nested structure", () -> {
            String src = "{\"a\":[1,2.5,true,null,\"x\\n\\u00e9\"],\"b\":{\"c\":-3}}";
            Object parsed = Json.parse(src);
            Object again = Json.parse(Json.write(parsed));
            eq(parsed, again, "pretty round trip");
            eq(parsed, Json.parse(Json.writeCompact(parsed)), "compact round trip");
            Map<String, Object> m = Json.asMap(parsed);
            eq(-3L, Json.lng(Json.obj(m, "b"), "c", 0), "nested long");
            eq("x\né", Json.asList(m.get("a")).get(4), "escapes");
        });
        test("rejects malformed input", () -> {
            for (String bad : new String[]{"", "{", "[1,]", "{\"a\":}", "{\"a\" 1}", "nul", "[1] x", "\"abc", "{'a':1}"}) {
                try {
                    Json.parse(bad);
                    throw new AssertionError("accepted: " + bad);
                } catch (Json.JsonException expected) {
                    // good
                }
            }
        });
        test("refuses non-finite numbers and deep nesting", () -> {
            try {
                Json.write(Double.NaN);
                throw new AssertionError("wrote NaN");
            } catch (Json.JsonException expected) {
                // good
            }
            try {
                Json.parse("[".repeat(200) + "]".repeat(200));
                throw new AssertionError("accepted deep nesting");
            } catch (Json.JsonException expected) {
                // good
            }
        });
        test("doubles keep a decimal point, large longs survive", () -> {
            eq("1.0", Json.write(1.0), "double formatting");
            eq(Long.MAX_VALUE, Json.parse("9223372036854775807"), "max long");
        });
    }

    // ------------------------------------------------------------------ math / easing

    private static void mathTests() {
        System.out.println("[math]");
        test("wrapDegrees / angleDelta", () -> {
            near(-170, MathUtil.wrapDegrees(190), 1e-9, "190");
            near(30, MathUtil.angleDelta(350, 20), 1e-9, "350->20");
            near(-30, MathUtil.angleDelta(20, 350), 1e-9, "20->350");
        });
        test("yawTo / pitchTo follow Minecraft conventions", () -> {
            Vec3d o = Vec3d.ZERO;
            near(0, MathUtil.yawTo(o, new Vec3d(0, 0, 5)), 1e-9, "+Z is yaw 0");
            near(90, MathUtil.yawTo(o, new Vec3d(-5, 0, 0)), 1e-9, "-X is yaw 90");
            near(-90, MathUtil.yawTo(o, new Vec3d(5, 0, 0)), 1e-9, "+X is yaw -90");
            near(45, MathUtil.pitchTo(o, new Vec3d(0, -5, 5)), 1e-9, "looking down is positive");
            Vec3d look = Vec3d.fromRotation(MathUtil.yawTo(o, new Vec3d(3, 2, 4)), MathUtil.pitchTo(o, new Vec3d(3, 2, 4)));
            Vec3d expected = new Vec3d(3, 2, 4).normalize();
            near(0, look.sub(expected).length(), 1e-9, "fromRotation inverts yawTo/pitchTo");
        });
        test("approachExp is frame-rate independent", () -> {
            double a = 0;
            for (int i = 0; i < 60; i++) {
                a = MathUtil.approachExp(a, 1, 5, 1.0 / 60);
            }
            double b = 0;
            for (int i = 0; i < 30; i++) {
                b = MathUtil.approachExp(b, 1, 5, 1.0 / 30);
            }
            near(a, b, 1e-9, "60fps vs 30fps over 1s");
            near(1, MathUtil.approachExp(0, 1, 0, 0.01), 1e-9, "rate 0 snaps");
        });
        test("easing endpoints, range and monotonicity", () -> {
            for (Easing e : Easing.values()) {
                near(0, e.apply(0), 1e-12, e + " at 0");
                near(1, e.apply(1), 1e-12, e + " at 1");
                near(0, e.apply(-5), 1e-12, e + " clamps low");
                near(1, e.apply(5), 1e-12, e + " clamps high");
                double prev = -1;
                for (int i = 0; i <= 100; i++) {
                    double v = e.apply(i / 100.0);
                    check(v >= prev - 1e-12, e + " not monotonic at " + i);
                    prev = v;
                }
            }
            eq(Easing.EASE_IN_OUT, Easing.fromId("ease_in_out", null), "id lookup");
            eq(Easing.LINEAR, Easing.fromId("nope", Easing.LINEAR), "default");
        });
    }

    // ------------------------------------------------------------------ camera

    private static CameraPath simplePath() {
        CameraPath p = new CameraPath("test");
        p.setEasing(Easing.LINEAR);
        p.addKeyframe(new Keyframe(0, new Vec3d(0, 70, 0), 350, 10, 70));
        p.addKeyframe(new Keyframe(2, new Vec3d(10, 72, 0), 10, 20, 60));
        p.addKeyframe(new Keyframe(5, new Vec3d(10, 80, 30), 90, 40, 50));
        return p;
    }

    private static void cameraTests() {
        System.out.println("[camera]");
        test("sampler passes through every keyframe", () -> {
            CameraPath p = simplePath();
            PathSampler s = new PathSampler(p);
            for (Keyframe k : p.keyframes()) {
                CameraSample c = s.sample(k.time());
                near(k.pos().x(), c.pos().x(), 1e-9, "x@" + k.time());
                near(k.pos().y(), c.pos().y(), 1e-9, "y@" + k.time());
                near(k.pos().z(), c.pos().z(), 1e-9, "z@" + k.time());
                near(k.fov(), c.fov(), 1e-9, "fov@" + k.time());
                near(0, MathUtil.angleDelta(k.yaw(), c.yaw()), 1e-9, "yaw@" + k.time());
            }
        });
        test("yaw takes the short way round (350 -> 10 never swings through 180)", () -> {
            PathSampler s = new PathSampler(simplePath());
            for (double t = 0; t <= 2.0; t += 0.05) {
                double yaw = MathUtil.wrapDegrees(s.sample(t).yaw());
                check(Math.abs(yaw) < 30, "yaw " + yaw + " at t=" + t);
            }
        });
        test("motion is continuous: no position jumps and no velocity kinks at keyframes", () -> {
            PathSampler s = new PathSampler(simplePath());
            double dt = 1e-4;
            for (double kt : new double[]{2.0}) {
                CameraSample before = s.sample(kt - dt);
                CameraSample at = s.sample(kt);
                CameraSample after = s.sample(kt + dt);
                Vec3d vIn = at.pos().sub(before.pos()).scale(1 / dt);
                Vec3d vOut = after.pos().sub(at.pos()).scale(1 / dt);
                check(vIn.sub(vOut).length() < 0.05 * Math.max(1, vIn.length()), "velocity kink " + vIn + " vs " + vOut);
            }
            CameraSample prev = s.sample(0);
            for (double t = 0.01; t <= 5.0; t += 0.01) {
                CameraSample c = s.sample(t);
                check(c.pos().distanceTo(prev.pos()) < 1.0, "position jump at t=" + t);
                prev = c;
            }
        });
        test("global easing remaps time but keeps endpoints", () -> {
            CameraPath p = simplePath();
            p.setEasing(Easing.EASE_IN_OUT);
            PathSampler s = new PathSampler(p);
            near(0, s.sample(0).pos().x(), 1e-9, "start");
            near(10, s.sample(5).pos().x(), 1e-9, "end");
            CameraPath lin = simplePath();
            double quarterEased = s.sample(1.25).pos().distanceTo(new Vec3d(0, 70, 0));
            double quarterLinear = new PathSampler(lin).sample(1.25).pos().distanceTo(new Vec3d(0, 70, 0));
            check(quarterEased < quarterLinear, "ease-in-out should be slower at the start");
        });
        test("single keyframe / empty paths are handled", () -> {
            CameraPath empty = new CameraPath("e");
            check(new PathSampler(empty).sample(1) == null, "empty -> null");
            CameraPath one = new CameraPath("o");
            one.addKeyframe(new Keyframe(0, new Vec3d(1, 2, 3), 0, 0, 70));
            CameraSample c = new PathSampler(one).sample(5);
            near(1, c.pos().x(), 1e-9, "single pose");
            check(!new PathPlayer(one).canPlay(), "one keyframe cannot play");
        });
        test("addKeyframe keeps order and rejects invalid frames", () -> {
            CameraPath p = new CameraPath("o");
            check(p.addKeyframe(new Keyframe(5, Vec3d.ZERO, 0, 0, 70)), "ok");
            check(p.addKeyframe(new Keyframe(1, Vec3d.ZERO, 0, 0, 70)), "ok");
            check(p.addKeyframe(new Keyframe(3, Vec3d.ZERO, 0, 0, 70)), "ok");
            eq(1.0, p.keyframes().get(0).time(), "sorted first");
            eq(5.0, p.duration(), "duration");
            check(!p.addKeyframe(new Keyframe(Double.NaN, Vec3d.ZERO, 0, 0, 70)), "NaN time rejected");
            check(!p.addKeyframe(new Keyframe(1, new Vec3d(Double.NaN, 0, 0), 0, 0, 70)), "NaN pos rejected");
            check(!p.addKeyframe(new Keyframe(-1, Vec3d.ZERO, 0, 0, 70)), "negative time rejected");
            eq(3, p.size(), "size");
        });
        test("player advances with real time, clamps and finishes", () -> {
            PathPlayer pl = new PathPlayer(simplePath());
            pl.play();
            for (int i = 0; i < 1000 && pl.isPlaying(); i++) {
                pl.advance(1.0 / 60);
            }
            check(pl.isFinished(), "finished");
            near(5.0, pl.time(), 1e-9, "clamped to duration");
            pl.play();
            near(0.0, pl.time(), 1e-9, "replay restarts");
            pl.setSpeed(2.0);
            pl.advance(1.0);
            near(2.0, pl.time(), 1e-9, "speed multiplier");
        });
        test("path JSON round trip preserves everything", () -> {
            CameraPath p = simplePath();
            p.setStyle("orbit");
            p.setSubject(new CameraPath.Subject("uuid-1", "Steve", new Vec3d(1, 2, 3), 1.2, true, true));
            CameraPath q = CameraPath.fromJson(Json.parse(Json.write(p.toJson())));
            eq(p.id(), q.id(), "id");
            eq(p.size(), q.size(), "size");
            eq(p.keyframes(), q.keyframes(), "keyframes");
            eq(p.subject(), q.subject(), "subject");
            eq("orbit", q.style(), "style");
        });
        test("fromJson skips malformed keyframes instead of failing", () -> {
            Object o = Json.parse("{\"id\":\"x\",\"name\":\"n\",\"keyframes\":[{\"t\":0,\"pos\":[0,0,0]},{\"t\":\"bad\"},5,{\"t\":1,\"pos\":[1,1]}]}");
            CameraPath p = CameraPath.fromJson(o);
            eq(1, p.size(), "only the valid keyframe survives");
        });
        test("subject tracker follows a moving player and aims smoothly", () -> {
            CameraPath.Subject subj = new CameraPath.Subject("u", "n", new Vec3d(0, 64, 0), 1.0, true, true);
            CameraSample base = new CameraSample(new Vec3d(0, 66, -8), 0, 10, 70);
            SubjectTracker t = new SubjectTracker(6.0);
            CameraSample first = t.apply(subj, base, new Vec3d(0, 64, 0), 0.016);
            near(0, first.yaw(), 1e-6, "aimed straight at the subject");
            // subject walks 20 blocks along +X; follow keeps the offset
            CameraSample later = null;
            for (int i = 0; i < 300; i++) {
                later = t.apply(subj, base, new Vec3d(20, 64, 0), 0.016);
            }
            near(20, later.pos().x(), 1e-9, "camera moved with the subject");
            near(0, later.yaw(), 0.5, "converges to looking at the subject");
            // missing subject: baked sample is returned untouched
            check(t.apply(subj, base, null, 0.016) == base, "no live subject -> baked pose");
            check(t.apply(null, base, new Vec3d(5, 5, 5), 0.016) == base, "no subject -> baked pose");
        });
    }

    private static ShotContext ctx(boolean player) {
        return new ShotContext(new Vec3d(100, 64, -40), 1.0, new Vec3d(90, 66, -50), 35, 12,
                player ? "uuid-a" : null, player ? "Alex" : null);
    }

    private static void presetTests() {
        System.out.println("[shot presets]");
        test("every generatable style produces a valid, smooth path", () -> {
            for (ShotStyle style : ShotStyle.generatableStyles()) {
                ShotSettings s = ShotSettings.defaultsFor(style);
                CameraPath p = ShotPresets.generate(style, s, ctx(false), "t");
                check(p.size() >= 3, style + " has too few keyframes");
                near(0, p.keyframes().get(0).time(), 1e-9, style + " starts at 0");
                near(s.duration, p.duration(), 1e-9, style + " duration");
                eq(style.id(), p.style(), style + " style id");
                PathSampler sampler = new PathSampler(p);
                CameraSample prev = sampler.sample(0);
                for (double t = 0.05; t <= p.duration(); t += 0.05) {
                    CameraSample c = sampler.sample(t);
                    check(c.pos().isFinite(), style + " non-finite at " + t);
                    check(c.pitch() >= -90 && c.pitch() <= 90, style + " pitch out of range");
                    check(c.fov() >= 5 && c.fov() <= 160, style + " fov out of range");
                    // max speed sanity: nothing should teleport (<= 60 blocks/s at default settings)
                    check(c.pos().distanceTo(prev.pos()) / 0.05 < 60.0, style + " too fast at " + t);
                    prev = c;
                }
            }
        });
        test("orbit keeps constant distance, faces the subject and sweeps the requested arc", () -> {
            ShotSettings s = ShotSettings.defaultsFor(ShotStyle.ORBIT);
            s.sweepDegrees = 180;
            ShotContext c = ctx(false);
            CameraPath p = ShotPresets.generate(ShotStyle.ORBIT, s, c, "o");
            Vec3d focus = c.focus();
            for (Keyframe k : p.keyframes()) {
                Vec3d rel = k.pos().sub(focus);
                near(s.distance, Math.hypot(rel.x(), rel.z()), 1e-6, "radius at t=" + k.time());
                near(s.height, rel.y(), 1e-6, "height at t=" + k.time());
                near(0, MathUtil.angleDelta(MathUtil.yawTo(k.pos(), focus), k.yaw()), 1e-6, "faces focus");
            }
            double total = Math.abs(MathUtil.angleDelta(p.keyframes().get(0).yaw(), p.keyframes().get(p.size() - 1).yaw()));
            near(180, total, 1e-6, "swept arc"); // 180 is the ambiguous half-turn: magnitude must still match
        });
        test("orbit starts at the viewer's bearing", () -> {
            ShotContext c = ctx(false);
            CameraPath p = ShotPresets.generate(ShotStyle.ORBIT, ShotSettings.defaultsFor(ShotStyle.ORBIT), c, "o");
            near(0, MathUtil.angleDelta(c.viewerYaw(), p.keyframes().get(0).yaw()), 1e-6, "initial yaw");
        });
        test("dolly pushes in, slow zoom narrows fov, crane rises", () -> {
            ShotContext c = ctx(false);
            Vec3d focus = c.focus();
            CameraPath dolly = ShotPresets.generate(ShotStyle.DOLLY, ShotSettings.defaultsFor(ShotStyle.DOLLY), c, "d");
            double d0 = dolly.keyframes().get(0).pos().distanceTo(focus);
            double d1 = dolly.keyframes().get(dolly.size() - 1).pos().distanceTo(focus);
            check(d1 < d0 * 0.6, "dolly should end much closer: " + d0 + " -> " + d1);
            CameraPath zoom = ShotPresets.generate(ShotStyle.SLOW_ZOOM, ShotSettings.defaultsFor(ShotStyle.SLOW_ZOOM), c, "z");
            check(zoom.keyframes().get(zoom.size() - 1).fov() < zoom.keyframes().get(0).fov() * 0.6, "fov narrows");
            CameraPath crane = ShotPresets.generate(ShotStyle.CRANE, ShotSettings.defaultsFor(ShotStyle.CRANE), c, "c");
            check(crane.keyframes().get(crane.size() - 1).pos().y() > crane.keyframes().get(0).pos().y() + 5, "crane rises");
        });
        test("pan stays at the viewer position; flyover crosses over the subject", () -> {
            ShotContext c = ctx(false);
            CameraPath pan = ShotPresets.generate(ShotStyle.CINEMATIC_PAN, ShotSettings.defaultsFor(ShotStyle.CINEMATIC_PAN), c, "p");
            for (Keyframe k : pan.keyframes()) {
                eq(c.viewerPos(), k.pos(), "pan does not translate");
            }
            CameraPath fly = ShotPresets.generate(ShotStyle.FLYOVER, ShotSettings.defaultsFor(ShotStyle.FLYOVER), c, "f");
            CameraSample mid = new PathSampler(fly).sampleRaw(fly.duration() / 2);
            check(mid.pos().y() > c.focus().y() + 10, "flies above");
            near(0, Math.hypot(mid.pos().x() - c.focus().x(), mid.pos().z() - c.focus().z()), 1.0, "passes over the subject");
        });
        test("player subjects get tracking info; point subjects do not", () -> {
            ShotSettings s = ShotSettings.defaultsFor(ShotStyle.ORBIT);
            CameraPath withPlayer = ShotPresets.generate(ShotStyle.ORBIT, s, ctx(true), "x");
            check(withPlayer.subject() != null, "subject recorded");
            eq("uuid-a", withPlayer.subject().playerUuid(), "uuid");
            check(withPlayer.subject().follow() && withPlayer.subject().aim(), "live follow + aim");
            s.trackLive = false;
            CameraPath baked = ShotPresets.generate(ShotStyle.ORBIT, s, ctx(true), "x");
            check(!baked.subject().follow() && !baked.subject().aim(), "baked when trackLive=false");
            check(ShotPresets.generate(ShotStyle.ORBIT, s, ctx(false), "x").subject() == null, "no subject for a point");
            CameraPath pan = ShotPresets.generate(ShotStyle.CINEMATIC_PAN, ShotSettings.defaultsFor(ShotStyle.CINEMATIC_PAN), ctx(true), "x");
            check(!pan.subject().aim(), "a pan never re-aims at the subject");
        });
        test("settings are clamped and styles without generators are refused", () -> {
            ShotSettings s = new ShotSettings();
            s.distance = 9999;
            s.duration = -3;
            s.fov = 500;
            s.clamped();
            eq(ShotSettings.MAX_DISTANCE, s.distance, "distance clamp");
            eq(ShotSettings.MIN_DURATION, s.duration, "duration clamp");
            eq(ShotSettings.MAX_FOV, s.fov, "fov clamp");
            try {
                ShotPresets.generate(ShotStyle.SILHOUETTE, new ShotSettings(), ctx(false), "x");
                throw new AssertionError("generated an unsupported style");
            } catch (IllegalArgumentException expected) {
                // good
            }
            eq(ShotStyle.ORBIT, ShotStyle.fromId("orbit"), "fromId");
            check(ShotStyle.values().length == 22, "all 22 styles are declared");
        });
    }

    // ------------------------------------------------------------------ settings

    private static void settingsTests() {
        System.out.println("[settings]");
        test("round trip, clamping, auto thread selection", () -> {
            Path dir = tempDir();
            try {
                SettingsStore store = new SettingsStore(dir);
                ReverieSettings s = new ReverieSettings();
                s.autosaveIntervalSeconds = 30;
                s.freecamSpeed = 2.5;
                s.projectsRoot = "  /some/where ";
                store.save(s);
                ReverieSettings back = store.load();
                eq(30, back.autosaveIntervalSeconds, "interval");
                near(2.5, back.freecamSpeed, 1e-9, "speed");
                eq("/some/where", back.projectsRoot, "trimmed root");

                ReverieSettings wild = ReverieSettings.fromJson(Json.asMap(Json.parse(
                        "{\"autosaveIntervalSeconds\":1,\"workerThreads\":999,\"freecamSpeed\":-4,\"hudHints\":\"yes\"}")));
                eq(10, wild.autosaveIntervalSeconds, "interval clamped up");
                eq(32, wild.workerThreads, "threads clamped");
                near(0.1, wild.freecamSpeed, 1e-9, "speed clamped");
                check(wild.hudHints, "wrong-typed value falls back to the default");

                ReverieSettings auto = new ReverieSettings();
                eq(1, auto.resolvedWorkerThreads(2), "2 cores -> 1 worker");
                eq(4, auto.resolvedWorkerThreads(16), "16 cores -> 4 workers");
                eq(8, auto.resolvedWorkerThreads(128), "capped at 8");
                auto.workerThreads = 6;
                eq(2, auto.resolvedWorkerThreads(2), "never more than the cores");
            } finally {
                cleanup(dir);
            }
        });
        test("corrupt settings file is moved aside and defaults are used", () -> {
            Path dir = tempDir();
            try {
                Files.writeString(dir.resolve("settings.json"), "{ not json");
                ReverieSettings s = new SettingsStore(dir).load();
                eq(60, s.autosaveIntervalSeconds, "defaults");
                check(!Files.exists(dir.resolve("settings.json")), "bad file moved");
                try (Stream<Path> files = Files.list(dir)) {
                    check(files.anyMatch(p -> p.getFileName().toString().startsWith("settings.corrupt-")), "kept aside");
                }
            } finally {
                cleanup(dir);
            }
        });
    }

    // ------------------------------------------------------------------ world override

    private static void worldTests() {
        System.out.println("[world override]");
        test("clock text and phases match Minecraft's day ticks", () -> {
            eq("06:00", WorldOverride.clockText(0), "tick 0 is 06:00");
            eq("12:00", WorldOverride.clockText(6000), "noon");
            eq("18:00", WorldOverride.clockText(12000), "sunset");
            eq("00:00", WorldOverride.clockText(18000), "midnight");
            eq("05:30", WorldOverride.clockText(23500), "late pre-dawn");
            eq("06:00", WorldOverride.clockText(24000), "wraps");
            eq("06:00", WorldOverride.clockText(-0), "zero");
            eq("Sunrise", WorldOverride.phaseName(0), "sunrise");
            eq("Noon", WorldOverride.phaseName(6000), "noon");
            eq("Sunset", WorldOverride.phaseName(12000), "sunset");
            eq("Midnight", WorldOverride.phaseName(18000), "midnight");
            for (int t = -50000; t < 50000; t += 137) {
                check(!WorldOverride.phaseName(t).isEmpty(), "phase for " + t);
            }
        });
        test("time is always normalised into one day; presets line up with the phases", () -> {
            WorldOverride w = new WorldOverride();
            w.setTimeTicks(24000 + 500);
            eq(500, w.timeTicks(), "wrapped forward");
            w.setTimeTicks(-1);
            eq(23999, w.timeTicks(), "wrapped backward");
            for (WorldOverride.TimePreset p : WorldOverride.TimePreset.values()) {
                eq(p.label(), WorldOverride.phaseName(p.ticks()), "preset " + p + " matches its own phase");
            }
        });
        test("round trip, defaults and bad data", () -> {
            WorldOverride w = new WorldOverride();
            w.setTimeEnabled(true);
            w.setTimeTicks(13500);
            w.setWeather(WeatherMode.THUNDER);
            WorldOverride back = WorldOverride.fromJson(Json.asMap(Json.parse(Json.write(w.toJson()))));
            check(back.timeEnabled(), "enabled");
            eq(13500, back.timeTicks(), "ticks");
            eq(WeatherMode.THUNDER, back.weather(), "weather");
            WorldOverride bad = WorldOverride.fromJson(Json.asMap(Json.parse("{\"weather\":\"hail\",\"timeTicks\":\"x\"}")));
            eq(WeatherMode.REAL, bad.weather(), "unknown weather falls back to real");
            check(!bad.timeEnabled(), "disabled by default");
            check(!WorldOverride.fromJson(null).timeEnabled(), "null is fine");
            w.setWeather(null);
            eq(WeatherMode.REAL, w.weather(), "null weather -> real");
        });
        test("world look is saved with the project", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Look");
                WorldOverride w = new WorldOverride();
                w.setTimeEnabled(true);
                w.setTimeTicks(12000);
                w.setWeather(WeatherMode.RAIN);
                p.setWorld(w);
                store.save(p.snapshot(), 0);
                WorldOverride back = store.load("Look").world();
                check(back.timeEnabled(), "enabled");
                eq(12000, back.timeTicks(), "ticks");
                eq(WeatherMode.RAIN, back.weather(), "weather");
                check(p.world() != w, "project keeps its own copy");
            } finally {
                cleanup(root);
            }
        });
    }

    // ------------------------------------------------------------------ projects

    private static void projectTests() {
        System.out.println("[projects]");
        test("create builds the documented folder layout", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("My Cinematic");
                eq("My_Cinematic", p.folder(), "folder name");
                eq("My Cinematic", p.name(), "display name keeps spaces");
                Path dir = store.projectDir(p.folder());
                for (String sub : ProjectStore.PROJECT_SUBDIRS) {
                    check(Files.isDirectory(dir.resolve(sub)), "missing " + sub);
                }
                check(Files.isRegularFile(dir.resolve("project.json")), "project.json");
                check(Files.isRegularFile(dir.resolve("project_metadata.json")), "project_metadata.json");
                check(Files.isDirectory(store.renderQueueDir()) && Files.isDirectory(store.temporaryDir())
                        && Files.isDirectory(store.settingsDir()), "top-level folders");
            } finally {
                cleanup(root);
            }
        });
        test("automatic and colliding names are unique", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                eq("Cinematic_001", store.create("").folder(), "first auto name");
                eq("Cinematic_002", store.create(null).folder(), "second auto name");
                eq("Same", store.create("Same").folder(), "first");
                eq("Same_2", store.create("Same").folder(), "collision gets a suffix");
                eq("Same_3", store.create("Same!").folder(), "sanitised collision");
            } finally {
                cleanup(root);
            }
        });
        test("sanitize blocks path tricks and reserved names", () -> {
            eq("etc", ProjectStore.sanitize("../../etc"), "slashes and leading dots stripped, harmless name remains");
            eq("Cinematic", ProjectStore.sanitize("../.."), "nothing usable left -> fallback name");
            check(!ProjectStore.sanitize("a/b\\c:d").contains("/"), "no slash");
            eq("_con", ProjectStore.sanitize("con"), "reserved name is prefixed, case kept");
            eq("_NUL", ProjectStore.sanitize("NUL"), "reserved name upper");
            eq("Cinematic", ProjectStore.sanitize("   "), "blank");
            check(ProjectStore.sanitize("x".repeat(500)).length() <= 48, "length limit");
            for (String bad : new String[]{"..", "../x", "a/b", "a\\b", ".hidden", "", " x"}) {
                try {
                    new ProjectStore(Path.of("/tmp/reverie-x")).projectDir(bad);
                    throw new AssertionError("accepted folder " + bad);
                } catch (IOException expected) {
                    // good
                }
            }
        });
        test("save/load round trip including players, settings and paths", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Round Trip");
                p.setPlayerRole("u1", "Alex", PlayerRole.FEATURED);
                p.setPlayerRole("u2", "Sam", PlayerRole.TRACK);
                ShotSettings ss = ShotSettings.defaultsFor(ShotStyle.ORBIT);
                ss.distance = 17;
                p.setShotSettings(ShotStyle.ORBIT, ss);
                CameraPath path = ShotPresets.generate(ShotStyle.ORBIT, ss, ctx(true), p.uniquePathName("Orbit"));
                p.addPath(path);
                store.save(p.snapshot(), 5);

                Project q = store.load("Round_Trip");
                eq(p.id(), q.id(), "id");
                eq(2, q.players().size(), "players");
                eq(PlayerRole.TRACK, q.roleOf("u2"), "role");
                near(17, q.shotSettings(ShotStyle.ORBIT).distance, 1e-9, "shot settings");
                eq(1, q.paths().size(), "paths");
                eq(path.keyframes(), q.paths().get(0).keyframes(), "keyframes survive exactly");
                eq(path.id(), q.activePath().id(), "active path");
                eq("Orbit 1", path.name(), "unique path name");
                eq("Orbit 2", p.uniquePathName("Orbit"), "next unique path name");
                p.setPlayerRole("u1", "Alex", PlayerRole.NONE);
                eq(1, p.players().size(), "NONE removes the selection");
            } finally {
                cleanup(root);
            }
        });
        test("unknown fields written by a newer build survive a load/save cycle", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Future");
                Path file = store.projectDir("Future").resolve("project.json");
                Map<String, Object> raw = Json.asMap(Json.parse(FileUtil.readString(file)));
                raw.put("timeline", Json.parse("{\"clips\":[1,2,3]}"));
                Files.writeString(file, Json.write(raw));
                Project loaded = store.load("Future");
                store.save(loaded.snapshot(), 0);
                Map<String, Object> after = Json.asMap(Json.parse(FileUtil.readString(file)));
                check(after.containsKey("timeline"), "unknown key preserved");
                eq(3, Json.asList(Json.obj(after, "timeline").get("clips")).size(), "value preserved");
                check(p.id().equals(Json.str(after, "id", "")), "id stable");
            } finally {
                cleanup(root);
            }
        });
        test("a project from a newer schema is refused with a clear error", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                store.create("New");
                Path file = store.projectDir("New").resolve("project.json");
                Map<String, Object> raw = Json.asMap(Json.parse(FileUtil.readString(file)));
                raw.put("schemaVersion", 99);
                Files.writeString(file, Json.write(raw));
                try {
                    store.load("New");
                    throw new AssertionError("loaded a future schema");
                } catch (IOException expected) {
                    check(expected.getMessage().contains("newer"), expected.getMessage());
                }
            } finally {
                cleanup(root);
            }
        });
        test("damaged project.json reports an error instead of crashing", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                store.create("Broken");
                Files.writeString(store.projectDir("Broken").resolve("project.json"), "{ truncated");
                try {
                    store.load("Broken");
                    throw new AssertionError("loaded garbage");
                } catch (IOException expected) {
                    check(expected.getMessage().contains("damaged"), expected.getMessage());
                }
            } finally {
                cleanup(root);
            }
        });
        test("save keeps a bounded number of backups", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Bk");
                for (int i = 0; i < 6; i++) {
                    p.touch();
                    store.save(p.snapshot(), 3);
                    Thread.sleep(3); // distinct timestamps
                }
                try (Stream<Path> s = Files.list(store.projectDir("Bk").resolve("backups"))) {
                    eq(3L, s.count(), "backups pruned to 3");
                }
            } finally {
                cleanup(root);
            }
        });
        test("list reports metadata, newest first", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project a = store.create("Alpha");
                Thread.sleep(5);
                Project b = store.create("Beta");
                b.setPlayerRole("u", "X", PlayerRole.FEATURED);
                b.addPath(new CameraPath("p"));
                store.save(b.snapshot(), 0);
                Files.createDirectories(store.projectsDir().resolve("NotAProject"));
                List<ProjectInfo> list = store.list("s");
                eq(2, list.size(), "stray folders are ignored");
                eq("Beta", list.get(0).name(), "newest first");
                eq(1, list.get(0).playerCount(), "player count");
                eq(1, list.get(0).pathCount(), "path count");
                check(list.get(0).sizeBytes() > 0, "size");
                eq(a.id(), list.get(1).id(), "id");
            } finally {
                cleanup(root);
            }
        });
        test("rename updates name and folder, keeps content, resolves collisions", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Old");
                p.addPath(new CameraPath("keep me"));
                store.save(p.snapshot(), 0);
                store.create("Taken");
                String nf = store.rename("Old", "Brand New");
                eq("Brand_New", nf, "new folder");
                check(!store.exists("Old") && store.exists("Brand_New"), "moved");
                Project q = store.load(nf);
                eq("Brand New", q.name(), "name");
                eq(1, q.paths().size(), "content preserved");
                eq("Taken_2", store.rename("Brand_New", "Taken"), "collision gets a suffix");
                eq("Taken_2", store.rename("Taken_2", "Taken 2"), "case/spacing variant that maps to same folder");
                try {
                    store.rename("Taken_2", "   ");
                    throw new AssertionError("blank rename accepted");
                } catch (IOException expected) {
                    // good
                }
            } finally {
                cleanup(root);
            }
        });
        test("duplicate copies content under a new id and drops autosaves/lock", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Orig");
                p.addPath(new CameraPath("a path"));
                store.save(p.snapshot(), 0);
                store.writeAutosave(p.snapshot(), 5);
                store.acquireLock("Orig", "sess");
                Files.writeString(store.projectDir("Orig").resolve("audio").resolve("song.txt"), "audio asset");
                String copy = store.duplicate("Orig");
                eq("Orig_Copy", copy, "folder");
                Project c = store.load(copy);
                check(!c.id().equals(p.id()), "new id");
                eq("Orig Copy", c.name(), "name");
                eq(1, c.paths().size(), "paths copied");
                check(Files.exists(store.projectDir(copy).resolve("audio").resolve("song.txt")), "assets copied");
                check(!Files.exists(store.projectDir(copy).resolve(".reverie.lock")), "lock not copied");
                try (Stream<Path> s = Files.list(store.projectDir(copy).resolve("autosaves"))) {
                    eq(0L, s.count(), "autosaves not copied");
                }
                check(store.exists("Orig"), "original untouched");
            } finally {
                cleanup(root);
            }
        });
        test("delete requires confirmation and cannot escape the projects folder", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                store.create("Doomed");
                Path outside = root.resolve("precious.txt");
                Files.writeString(outside, "keep");
                try {
                    store.delete("Doomed", false);
                    throw new AssertionError("deleted without confirmation");
                } catch (IllegalStateException expected) {
                    // good
                }
                check(store.exists("Doomed"), "still there");
                try {
                    store.delete("../precious.txt", true);
                    throw new AssertionError("escaped");
                } catch (IOException expected) {
                    // good
                }
                store.delete("Doomed", true);
                check(!store.exists("Doomed"), "deleted");
                check(Files.exists(outside), "unrelated file untouched");
                try {
                    FileUtil.deleteRecursive(store.projectsDir(), store.projectsDir());
                    throw new AssertionError("deleted the base itself");
                } catch (IOException expected) {
                    // good
                }
            } finally {
                cleanup(root);
            }
        });
        test("temporary cleanup only removes old files in Temporary/", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                store.ensureLayout();
                Path oldFile = store.temporaryDir().resolve("old.tmp");
                Path newFile = store.temporaryDir().resolve("new.tmp");
                Files.writeString(oldFile, "x");
                Files.writeString(newFile, "x");
                Files.setLastModifiedTime(oldFile, FileTime.fromMillis(System.currentTimeMillis() - 3_600_000L));
                eq(1, store.cleanupTemporary(60_000L), "one deleted");
                check(!Files.exists(oldFile) && Files.exists(newFile), "only the old file went");
            } finally {
                cleanup(root);
            }
        });
    }

    // ------------------------------------------------------------------ crash recovery

    private static void recoveryTests() {
        System.out.println("[recovery]");
        test("crash with a newer autosave is detected and recovered; clean shutdown is not flagged", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Crashy");
                store.save(p.snapshot(), 0);
                store.acquireLock("Crashy", "session-1");
                // user keeps working; an autosave lands after the last manual save
                p.addPath(new CameraPath("unsaved work"));
                Path project = store.projectDir("Crashy").resolve("project.json");
                Files.setLastModifiedTime(project, FileTime.fromMillis(System.currentTimeMillis() - 10_000));
                store.writeAutosave(p.snapshot(), 5);

                check(store.list("session-1").get(0).recoverable() == false, "own session is not 'crashed'");
                // "restart": a lock from a dead session (pid that cannot exist) + a different session id
                Path lock = store.projectDir("Crashy").resolve(".reverie.lock");
                Map<String, Object> l = Json.asMap(Json.parse(FileUtil.readString(lock)));
                l.put("pid", 2_000_000_000L);
                Files.writeString(lock, Json.write(l));

                check(store.list("session-2").get(0).recoverable(), "flagged recoverable after crash");
                RecoveryInfo info = store.recoveryInfo("Crashy", "session-2");
                check(info != null && info.autosaveTime() > info.projectTime(), "autosave newer than project");
                check(!store.isOpenElsewhere("Crashy", "session-2"), "dead pid is not 'open elsewhere'");

                Project rec = store.recover("Crashy");
                eq(1, rec.paths().size(), "unsaved work restored");
                eq(1, store.load("Crashy").paths().size(), "project.json updated on disk");
                check(!Files.exists(lock), "lock cleared");
                check(!store.list("session-2").get(0).recoverable(), "no longer flagged");
                try (Stream<Path> s = Files.list(store.projectDir("Crashy").resolve("backups"))) {
                    check(s.anyMatch(f -> f.getFileName().toString().startsWith("pre-recovery_")), "pre-recovery backup kept");
                }
            } finally {
                cleanup(root);
            }
        });
        test("a lock held by a live process is 'open elsewhere', not recoverable", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Busy");
                store.writeAutosave(p.snapshot(), 5);
                Path lock = store.projectDir("Busy").resolve(".reverie.lock");
                writeForeignLock(lock, ProcessHandle.current().parent().map(ProcessHandle::pid).orElse(1L));
                check(store.isOpenElsewhere("Busy", "other-session"), "live foreign pid is detected");
                check(!store.list("other-session").get(0).recoverable(), "not offered for recovery");
            } finally {
                cleanup(root);
            }
        });
        test("corrupt newest autosave falls back to an older readable one", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Fallback");
                p.addPath(new CameraPath("good"));
                store.writeAutosave(p.snapshot(), 5);
                Thread.sleep(5);
                Path bad = store.writeAutosave(p.snapshot(), 5);
                Files.writeString(bad, "{ half written");
                Project rec = store.recover("Fallback");
                eq(1, rec.paths().size(), "recovered from the older autosave");
            } finally {
                cleanup(root);
            }
        });
        test("recover with no usable autosave fails cleanly and leaves project.json alone", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("None");
                try {
                    store.recover("None");
                    throw new AssertionError("recovered from nothing");
                } catch (IOException expected) {
                    // good
                }
                eq(p.id(), store.load("None").id(), "project untouched");
                store.acquireLock("None", "s");
                store.releaseLock("None", "someone-else");
                check(Files.exists(store.projectDir("None").resolve(".reverie.lock")), "foreign release ignored");
                store.releaseLock("None", "s");
                check(!Files.exists(store.projectDir("None").resolve(".reverie.lock")), "own release works");
            } finally {
                cleanup(root);
            }
        });
        test("autosave pruning keeps the newest N", () -> {
            Path root = tempDir();
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Prune");
                for (int i = 0; i < 8; i++) {
                    store.writeAutosave(p.snapshot(), 3);
                    Thread.sleep(3);
                }
                try (Stream<Path> s = Files.list(store.projectDir("Prune").resolve("autosaves"))) {
                    eq(3L, s.count(), "3 kept");
                }
            } finally {
                cleanup(root);
            }
        });
    }

    private static void writeForeignLock(Path lock, long pid) throws IOException {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("sessionId", "foreign");
        m.put("pid", pid);
        m.put("startedAt", 0L);
        Files.writeString(lock, Json.write(m));
    }

    // ------------------------------------------------------------------ autosave service

    private static void autosaveTests() {
        System.out.println("[autosave]");
        test("autosaves only when dirty, enabled and the interval has elapsed", () -> {
            Path root = tempDir();
            TaskScheduler sched = new TaskScheduler(1, "test");
            try {
                ProjectStore store = new ProjectStore(root);
                Project p = store.create("Auto");
                ReverieSettings s = new ReverieSettings();
                s.autosaveIntervalSeconds = 10;
                AutosaveService svc = new AutosaveService(store, sched, () -> s);
                long t0 = System.currentTimeMillis();

                check(!svc.tick(t0 + 60_000, p::snapshot), "not dirty -> nothing");
                svc.markDirty();
                check(!svc.tick(t0 + 1_000, p::snapshot), "interval not elapsed");
                s.autosaveEnabled = false;
                check(!svc.tick(t0 + 60_000, p::snapshot), "disabled");
                s.autosaveEnabled = true;
                check(svc.tick(t0 + 60_000, p::snapshot), "due -> submitted");
                check(!svc.isDirty(), "dirty cleared at snapshot time");
                check(!svc.tick(t0 + 61_000, p::snapshot), "not dirty again");

                long deadline = System.currentTimeMillis() + 3000;
                Path autosaves = store.projectDir("Auto").resolve("autosaves");
                while (System.currentTimeMillis() < deadline && FileUtil.list(autosaves).length == 0) {
                    Thread.sleep(10);
                }
                eq(1, FileUtil.list(autosaves).length, "one autosave file written on the worker");
                Project fromAuto = Project.fromJson(Json.asMap(Json.parse(FileUtil.readString(FileUtil.list(autosaves)[0]))));
                eq(p.id(), fromAuto.id(), "autosave is a complete project document");
            } finally {
                sched.close();
                cleanup(root);
            }
        });
        test("snapshots are immutable: later edits do not leak into an in-flight write", () -> {
            Project p = new Project("Snap");
            ProjectSnapshot snap = p.snapshot();
            p.addPath(new CameraPath("added later"));
            check(!snap.projectJson().contains("added later"), "snapshot is a frozen string");
        });
    }

    // ------------------------------------------------------------------ scheduler

    private static void schedulerTests() {
        System.out.println("[scheduler]");
        test("runs tasks and returns results on the main-thread executor", () -> {
            try (TaskScheduler s = new TaskScheduler(2, "t")) {
                MainThreadExecutor main = new MainThreadExecutor();
                AtomicInteger got = new AtomicInteger(-1);
                TaskHandle<Integer> h = s.submit("add", TaskPriority.NORMAL, ctx -> {
                    ctx.progress(0.5, "half");
                    return 40 + 2;
                });
                h.whenDone(main, (r, e) -> got.set(r));
                eq(42, h.future().get(2, TimeUnit.SECONDS), "result");
                long deadline = System.currentTimeMillis() + 2000;
                while (got.get() < 0 && System.currentTimeMillis() < deadline) {
                    main.drain(5);
                    Thread.sleep(2);
                }
                eq(42, got.get(), "callback ran on the draining thread");
                eq(TaskState.COMPLETED, h.state(), "state");
                near(1.0, h.progress(), 1e-9, "progress");
            }
        });
        test("main-thread callbacks run only when drained, on the draining thread", () -> {
            MainThreadExecutor main = new MainThreadExecutor();
            Thread[] ranOn = new Thread[1];
            Thread worker = new Thread(() -> main.execute(() -> ranOn[0] = Thread.currentThread()));
            worker.start();
            worker.join();
            check(ranOn[0] == null, "not run yet");
            eq(1, main.pending(), "queued");
            main.drain(5);
            check(ranOn[0] == Thread.currentThread(), "ran on drain thread");
            main.execute(() -> {
                throw new IllegalStateException("boom");
            });
            main.drain(5); // must not propagate
        });
        test("priorities order the queue (single worker)", () -> {
            try (TaskScheduler s = new TaskScheduler(1, "t")) {
                CountDownLatch gate = new CountDownLatch(1);
                s.submit("blocker", TaskPriority.NORMAL, ctx -> {
                    gate.await();
                    return null;
                });
                Thread.sleep(50);
                List<String> order = java.util.Collections.synchronizedList(new ArrayList<>());
                TaskHandle<?> low = s.submit("low", TaskPriority.BACKGROUND, ctx -> order.add("low"));
                TaskHandle<?> norm = s.submit("norm", TaskPriority.NORMAL, ctx -> order.add("norm"));
                TaskHandle<?> hi = s.submit("hi", TaskPriority.INTERACTIVE, ctx -> order.add("hi"));
                TaskHandle<?> norm2 = s.submit("norm2", TaskPriority.NORMAL, ctx -> order.add("norm2"));
                gate.countDown();
                for (TaskHandle<?> h : List.of(low, norm, hi, norm2)) {
                    h.future().get(2, TimeUnit.SECONDS);
                }
                eq(List.of("hi", "norm", "norm2", "low"), order, "execution order");
            }
        });
        test("queued tasks cancel immediately; running tasks cancel at a checkpoint", () -> {
            try (TaskScheduler s = new TaskScheduler(1, "t")) {
                CountDownLatch started = new CountDownLatch(1);
                AtomicInteger iterations = new AtomicInteger();
                TaskHandle<Void> running = s.submit("loop", TaskPriority.NORMAL, ctx -> {
                    started.countDown();
                    while (true) {
                        ctx.checkpoint();
                        iterations.incrementAndGet();
                        Thread.sleep(1);
                    }
                });
                started.await();
                AtomicInteger ran = new AtomicInteger();
                TaskHandle<?> queued = s.submit("queued", TaskPriority.NORMAL, ctx -> ran.incrementAndGet());
                queued.cancel();
                eq(TaskState.CANCELLED, queued.state(), "queued cancelled at once");
                running.cancel();
                long deadline = System.currentTimeMillis() + 2000;
                while (!running.state().isTerminal() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(2);
                }
                eq(TaskState.CANCELLED, running.state(), "running cancelled");
                int frozen = iterations.get();
                Thread.sleep(30);
                eq(frozen, iterations.get(), "loop really stopped");
                eq(0, ran.get(), "cancelled queued task never ran");
                check(running.future().isCompletedExceptionally(), "future reflects cancellation");
            }
        });
        test("failures are captured, logged and do not kill the pool", () -> {
            try (TaskScheduler s = new TaskScheduler(1, "t")) {
                TaskHandle<Void> bad = s.submit("bad", TaskPriority.NORMAL, ctx -> {
                    throw new IllegalStateException("kaput");
                });
                try {
                    bad.future().get(2, TimeUnit.SECONDS);
                    throw new AssertionError("no failure");
                } catch (java.util.concurrent.ExecutionException expected) {
                    // good
                }
                eq(TaskState.FAILED, bad.state(), "state");
                check(bad.error() instanceof IllegalStateException, "error captured");
                eq(7, s.submit("after", TaskPriority.NORMAL, ctx -> 7).future().get(2, TimeUnit.SECONDS), "pool still alive");
            }
        });
        test("pause holds queued work and checkpoints; resume releases it", () -> {
            try (TaskScheduler s = new TaskScheduler(2, "t")) {
                s.pause();
                check(s.isPaused(), "paused");
                AtomicInteger ran = new AtomicInteger();
                TaskHandle<?> h = s.submit("held", TaskPriority.NORMAL, ctx -> ran.incrementAndGet());
                Thread.sleep(150);
                eq(0, ran.get(), "nothing ran while paused");
                eq(TaskState.QUEUED, h.state(), "still queued");
                s.resume();
                h.future().get(2, TimeUnit.SECONDS);
                eq(1, ran.get(), "ran after resume");

                CountDownLatch inside = new CountDownLatch(1);
                AtomicInteger steps = new AtomicInteger();
                TaskHandle<?> loop = s.submit("loop", TaskPriority.NORMAL, ctx -> {
                    inside.countDown();
                    for (int i = 0; i < 1000; i++) {
                        ctx.checkpoint();
                        steps.incrementAndGet();
                        Thread.sleep(2);
                    }
                    return null;
                });
                inside.await();
                s.pause();
                Thread.sleep(60);
                int atPause = steps.get();
                Thread.sleep(120);
                check(steps.get() - atPause <= 1, "running task parks at its checkpoint while paused");
                s.resume();
                Thread.sleep(80);
                check(steps.get() > atPause + 3, "and continues after resume");
                loop.cancel();
            }
        });
        test("a cancelled task is released even while the scheduler is paused", () -> {
            try (TaskScheduler s = new TaskScheduler(1, "t")) {
                s.pause();
                TaskHandle<?> h = s.submit("x", TaskPriority.NORMAL, ctx -> null);
                h.cancel();
                eq(TaskState.CANCELLED, h.state(), "cancelled");
                s.resume();
            }
        });
        test("shutdown cancels queued and running work and rejects new work", () -> {
            TaskScheduler s = new TaskScheduler(1, "t");
            CountDownLatch started = new CountDownLatch(1);
            TaskHandle<?> running = s.submit("loop", TaskPriority.NORMAL, ctx -> {
                started.countDown();
                while (true) {
                    ctx.checkpoint();
                    Thread.sleep(1);
                }
            });
            started.await();
            TaskHandle<?> queued = s.submit("q", TaskPriority.NORMAL, ctx -> null);
            s.shutdown(2000);
            eq(TaskState.CANCELLED, running.state(), "running cancelled");
            eq(TaskState.CANCELLED, queued.state(), "queued cancelled");
            eq(TaskState.CANCELLED, s.submit("late", TaskPriority.NORMAL, ctx -> null).state(), "late submit refused");
        });
        test("thread count can be resized", () -> {
            try (TaskScheduler s = new TaskScheduler(1, "t")) {
                eq(1, s.threadCount(), "initial");
                s.setThreadCount(4);
                eq(4, s.threadCount(), "grown");
                s.setThreadCount(2);
                eq(2, s.threadCount(), "shrunk");
                eq(1, new TaskScheduler(0, "z").threadCount(), "at least one thread");
            }
        });
    }

    // ------------------------------------------------------------------ architecture guard

    private static void purityTests() {
        System.out.println("[architecture]");
        test("core sources never import Minecraft, Fabric or LWJGL (keeps core testable and thread-safe)", () -> {
            Path core = Path.of("src/main/java/dev/reverie/core");
            check(Files.isDirectory(core), "run from the repository root");
            try (Stream<Path> s = Files.walk(core)) {
                for (Path f : (Iterable<Path>) s.filter(p -> p.toString().endsWith(".java"))::iterator) {
                    String text = Files.readString(f);
                    for (String banned : new String[]{"net.minecraft", "net.fabricmc", "com.mojang", "org.lwjgl", "org.spongepowered"}) {
                        check(!text.contains("import " + banned) && !text.contains(banned + "."), f + " references " + banned);
                    }
                }
            }
        });
    }
}
