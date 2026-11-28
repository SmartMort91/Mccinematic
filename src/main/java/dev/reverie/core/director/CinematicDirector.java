package dev.reverie.core.director;

import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.Easing;
import dev.reverie.core.camera.ShotContext;
import dev.reverie.core.camera.ShotPresets;
import dev.reverie.core.camera.ShotSettings;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.project.Marker;
import dev.reverie.core.project.MarkerType;
import dev.reverie.core.scene.Scene;
import dev.reverie.core.scene.SceneType;
import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;
import dev.reverie.core.world.TerrainGrid;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * Builds one coherent edit out of several shot types: an introduction, a build, a high point and an ending,
 * choosing scenes (user markers first), styles (only the ones the user selected), durations and camera paths,
 * scoring each candidate internally and regenerating weak ones. Pure and deterministic for a given seed.
 */
public final class CinematicDirector {

    /** Everything the director needs; captured on the game thread, safe to use on a worker. */
    public record Context(TerrainGrid grid, List<Scene> scenes, Set<ShotStyle> styles,
                          Function<ShotStyle, ShotSettings> baseSettings, Map<String, Marker> markers,
                          Vec3d viewerPos, double viewerPitch, int timeTicks) {
    }

    private static final int CANDIDATES_PER_PAIR = 4;
    private static final int MAX_ROUNDS = 3;

    private CinematicDirector() {
    }

    private record Pair(Scene scene, ShotStyle style, double score) {
    }

    private record Cand(CameraPath path, ShotQuality.Evaluation eval, double bearing, ShotSettings settings) {
    }

    // ------------------------------------------------------------------ whole-edit generation

    /**
     * @throws IllegalStateException if there is nothing to film or no usable shot style
     */
    public static EditPlan generate(Context ctx, double targetSeconds, long seed, BooleanSupplier cancelled) {
        if (ctx.scenes().isEmpty()) {
            throw new IllegalStateException("No scenes found nearby - load some terrain, add a marker or select a player");
        }
        List<ShotStyle> usable = new ArrayList<>();
        for (ShotStyle s : ctx.styles()) {
            if (s.generatable()) {
                usable.add(s);
            }
        }
        if (usable.isEmpty()) {
            throw new IllegalStateException("Select at least one shot type");
        }

        SplittableRandom rng = new SplittableRandom(seed);
        EditPlan plan = new EditPlan(seed, targetSeconds, usable);
        List<ShotRole> roles = planRoles(targetSeconds);
        double[] durations = planDurations(roles, targetSeconds);
        double maxInterest = ctx.scenes().stream().mapToDouble(Scene::interest).max().orElse(1.0);
        List<ShotQuality.Used> history = new ArrayList<>();

        for (int i = 0; i < roles.size(); i++) {
            if (cancelled.getAsBoolean()) {
                throw new CancellationRequested();
            }
            ShotRole role = roles.get(i);
            List<Pair> pairs = rankPairs(ctx, usable, role, history, maxInterest, rng, null);
            Cand best = null;
            Pair bestPair = null;
            for (int round = 0; round < Math.min(MAX_ROUNDS, pairs.size()); round++) {
                Pair p = pairs.get(round);
                Cand c = bestCandidate(ctx, p.style(), p.scene(), role, durations[i], null, Double.NaN, 1.0,
                        CANDIDATES_PER_PAIR, rng, history);
                if (best == null || c.eval().total() > best.eval().total()) {
                    best = c;
                    bestPair = p;
                }
                if (best.eval().total() >= ShotQuality.WEAK_BELOW) {
                    break; // good enough; otherwise regenerate with the next-best scene/style
                }
            }
            PlannedShot shot = new PlannedShot(role, bestPair.style(), bestPair.scene(), durations[i], best.bearing(),
                    best.settings());
            shot.addVersion(new ShotVersion(UUID.randomUUID().toString(), "Original", best.path(),
                    System.currentTimeMillis()));
            plan.shots().add(shot);
            history.add(new ShotQuality.Used(bestPair.style(), bestPair.scene().id(), best.bearing()));
        }
        return plan;
    }

    /** Thrown when generation is cancelled part-way. */
    public static final class CancellationRequested extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public CancellationRequested() {
            super("Cancelled", null, false, false);
        }
    }

    // ------------------------------------------------------------------ single-shot regeneration

    /**
     * Adds a new take to one shot. Neighbouring shots are not touched; the new take becomes the active one and
     * earlier takes are kept so they can be compared.
     *
     * @throws IllegalStateException if the mode cannot be applied (for example no other style fits the scene)
     */
    public static ShotVersion regenerate(Context ctx, EditPlan plan, int index, RegenMode mode, long seed) {
        PlannedShot shot = plan.shots().get(index);
        SplittableRandom rng = new SplittableRandom(seed);
        List<ShotQuality.Used> around = new ArrayList<>();
        if (index > 0) {
            around.add(usedOf(plan.shots().get(index - 1)));
        }
        if (index + 1 < plan.shots().size()) {
            around.add(usedOf(plan.shots().get(index + 1)));
        }

        List<ShotStyle> usable = new ArrayList<>();
        for (ShotStyle s : ctx.styles()) {
            if (s.generatable()) {
                usable.add(s);
            }
        }
        if (usable.isEmpty()) {
            usable.add(shot.style());
        }

        ShotStyle style = shot.style();
        Scene scene = shot.scene();
        double bearing = shot.bearing();
        ShotSettings base = shot.settings().copy();
        double jitter = 1.0;
        int k = CANDIDATES_PER_PAIR;
        Double fixedBearing = null;

        switch (mode) {
            case CAMERA_ONLY -> bearing = Double.NaN;
            case COMPOSITION -> {
                fixedBearing = bearing;
                jitter = 1.6;
            }
            case ENTIRE_SHOT -> {
                double maxInterest = ctx.scenes().stream().mapToDouble(Scene::interest).max().orElse(1.0);
                List<Pair> pairs = rankPairs(ctx, usable, shot.role(), around, maxInterest, rng, shot);
                if (pairs.isEmpty()) {
                    throw new IllegalStateException("No other scene fits this shot");
                }
                Pair p = pairs.get(0);
                style = p.style();
                scene = p.scene();
                base = null;
                bearing = Double.NaN;
            }
            case ANOTHER_STYLE -> {
                List<ShotStyle> options = new ArrayList<>();
                for (ShotStyle s : usable) {
                    if (s != shot.style() && fitness(s, scene, ctx.markers().get(scene.markerId())) > 0) {
                        options.add(s);
                    }
                }
                if (options.isEmpty()) {
                    throw new IllegalStateException("No other selected shot type fits this scene");
                }
                style = options.get(rng.nextInt(options.size()));
                base = null;
                bearing = Double.NaN;
            }
            case MORE_CINEMATIC -> {
                k = 10;
                base.easing = Easing.SINE_IN_OUT;
                base.fov = base.fov * 0.92;
                fixedBearing = Double.NaN;
            }
            case SLOWER -> {
                base.sweepDegrees *= 0.6;
                base.distance *= 1.1;
                base.easing = Easing.SINE_IN_OUT;
                fixedBearing = bearing;
            }
            case MORE_DYNAMIC -> {
                base.sweepDegrees = Math.abs(base.sweepDegrees) < 30.0 ? 60.0 : base.sweepDegrees * 1.5;
                base.distance *= 0.85;
                base.easing = Easing.EASE_IN_OUT;
                fixedBearing = bearing;
            }
            case IMPROVE_COMPOSITION -> {
                k = 12;
                fixedBearing = bearing;
                jitter = 1.3;
            }
            case DIFFERENT_ANGLE -> {
                double turn = rng.nextDouble(70.0, 180.0) * (rng.nextBoolean() ? 1 : -1);
                bearing = bearing + turn;
            }
            default -> {
            }
        }
        if (mode == RegenMode.CAMERA_ONLY || mode == RegenMode.ENTIRE_SHOT || mode == RegenMode.ANOTHER_STYLE) {
            fixedBearing = null; // free choice of angle
        }
        Double forced = fixedBearing != null && !Double.isNaN(fixedBearing) ? fixedBearing
                : (Double.isNaN(bearing) ? null : (mode == RegenMode.DIFFERENT_ANGLE ? Double.valueOf(bearing) : null));

        Cand c = bestCandidate(ctx, style, scene, shot.role(), shot.duration(), base, forced == null ? Double.NaN : forced,
                jitter, k, rng, around);
        // a regeneration must not silently produce a worse take than a weak one: try a few more if weak
        int extra = 0;
        while (c.eval().total() < ShotQuality.WEAK_BELOW && extra++ < 2) {
            Cand again = bestCandidate(ctx, style, scene, shot.role(), shot.duration(), base,
                    forced == null ? Double.NaN : forced, jitter, k, rng, around);
            if (again.eval().total() > c.eval().total()) {
                c = again;
            }
        }
        shot.retarget(style, scene, c.bearing(), c.settings());
        ShotVersion v = new ShotVersion(UUID.randomUUID().toString(),
                mode.label() + " (take " + (shot.versions().size() + 1) + ")", c.path(), System.currentTimeMillis());
        shot.addVersion(v);
        return v;
    }

    private static ShotQuality.Used usedOf(PlannedShot s) {
        return new ShotQuality.Used(s.style(), s.scene().id(), s.bearing());
    }

    // ------------------------------------------------------------------ planning

    static List<ShotRole> planRoles(double targetSeconds) {
        int count = MathUtil.clamp((int) Math.round(targetSeconds / 8.0), 2, 14);
        List<ShotRole> roles = new ArrayList<>();
        int climax = count >= 4 ? Math.min(count - 2, (int) Math.round((count - 1) * 0.7)) : -1;
        for (int i = 0; i < count; i++) {
            if (i == 0) {
                roles.add(ShotRole.INTRO);
            } else if (i == count - 1) {
                roles.add(ShotRole.OUTRO);
            } else if (i == climax) {
                roles.add(ShotRole.CLIMAX);
            } else {
                roles.add(ShotRole.BUILD);
            }
        }
        return roles;
    }

    static double[] planDurations(List<ShotRole> roles, double target) {
        double[] w = new double[roles.size()];
        double sum = 0;
        for (int i = 0; i < w.length; i++) {
            w[i] = switch (roles.get(i)) {
                case INTRO -> 1.15;
                case BUILD -> 0.85;
                case CLIMAX -> 1.1;
                case OUTRO -> 1.2;
            };
            sum += w[i];
        }
        double[] d = new double[w.length];
        for (int i = 0; i < w.length; i++) {
            d[i] = MathUtil.clamp(Math.round(target * w[i] / sum * 2.0) / 2.0, 3.0, ShotSettings.MAX_DURATION);
        }
        return d;
    }

    private static List<Pair> rankPairs(Context ctx, List<ShotStyle> styles, ShotRole role,
                                        List<ShotQuality.Used> history, double maxInterest, SplittableRandom rng,
                                        PlannedShot exclude) {
        List<Pair> pairs = new ArrayList<>();
        ShotStyle lastStyle = history.isEmpty() ? null : history.get(history.size() - 1).style();
        for (Scene sc : ctx.scenes()) {
            Marker mk = sc.markerId() == null ? null : ctx.markers().get(sc.markerId());
            for (ShotStyle st : styles) {
                if (exclude != null && sc.id().equals(exclude.scene().id()) && st == exclude.style()) {
                    continue;
                }
                double fit = fitness(st, sc, mk);
                if (fit <= 0) {
                    continue;
                }
                double score = 0.35 * (sc.interest() / Math.max(1.0, maxInterest)) + 0.30 * fit
                        + roleStyleBonus(role, st) + sceneRoleBonus(role, sc, mk);
                if (mk != null && mk.preferredStyle() == st) {
                    score += 0.25;
                }
                if (st == lastStyle) {
                    score -= 0.25;
                }
                int sceneUses = 0;
                int styleUses = 0;
                for (ShotQuality.Used u : history) {
                    if (u.sceneId().equals(sc.id())) {
                        sceneUses++;
                    }
                    if (u.style() == st) {
                        styleUses++;
                    }
                }
                score -= 0.30 * sceneUses + 0.07 * styleUses;
                score += rng.nextDouble(0.0, 0.08);
                pairs.add(new Pair(sc, st, score));
            }
        }
        if (pairs.isEmpty() && exclude == null) {
            // the chosen styles do not suit any scene: still honour them, with a weak fit, rather than ignore the choice
            for (Scene sc : ctx.scenes()) {
                for (ShotStyle st : styles) {
                    pairs.add(new Pair(sc, st, 0.15 * sc.interest() / Math.max(1.0, maxInterest) + rng.nextDouble(0.0, 0.05)));
                }
            }
        }
        pairs.sort(Comparator.comparingDouble(Pair::score).reversed());
        return pairs;
    }

    static double roleStyleBonus(ShotRole role, ShotStyle s) {
        return switch (role) {
            case INTRO -> switch (s) {
                case AERIAL_REVEAL, LANDSCAPE_ESTABLISHING -> 0.35;
                case FLYOVER, CRANE -> 0.2;
                default -> 0.0;
            };
            case OUTRO -> switch (s) {
                case SLOW_ZOOM, LANDSCAPE_ESTABLISHING -> 0.3;
                case CRANE, AERIAL_REVEAL, DOLLY -> 0.15;
                default -> 0.0;
            };
            case CLIMAX -> switch (s) {
                case ORBIT, SILHOUETTE, BUILDING_SHOWCASE -> 0.3;
                case CRANE, CLOSE, DOLLY -> 0.15;
                default -> 0.0;
            };
            case BUILD -> switch (s) {
                case DOLLY, PLAYER_TRACKING, FOREGROUND_PARALLAX, CINEMATIC_PAN -> 0.12;
                default -> 0.0;
            };
        };
    }

    static double sceneRoleBonus(ShotRole role, Scene sc, Marker mk) {
        double b = 0.0;
        if (mk != null) {
            if (role == ShotRole.INTRO && mk.type() == MarkerType.OPENING_SHOT) {
                b += 1.0;
            } else if (role == ShotRole.OUTRO && mk.type() == MarkerType.ENDING_SHOT) {
                b += 1.0;
            } else if (mk.type() == MarkerType.OPENING_SHOT && role != ShotRole.INTRO) {
                b -= 0.6;
            } else if (mk.type() == MarkerType.ENDING_SHOT && role != ShotRole.OUTRO) {
                b -= 0.6;
            }
        }
        if (role == ShotRole.CLIMAX && sc.type().isPlayerScene()) {
            b += 0.2;
        }
        if (role == ShotRole.INTRO && sc.type().isPlayerScene()) {
            b -= 0.15; // open on the place, not the person
        }
        return b;
    }

    /** How well a shot style suits a scene: 0 = not usable, 1 = ideal. */
    static double fitness(ShotStyle st, Scene sc, Marker mk) {
        boolean player = sc.type() == SceneType.PLAYER;
        boolean group = sc.type() == SceneType.GROUP;
        return switch (st) {
            case PLAYER_TRACKING, CLOSE -> player ? 1.0 : 0.0;
            case GROUP -> group ? 1.0 : 0.0;
            case BUILDING_SHOWCASE -> mk != null && (mk.type() == MarkerType.BUILDING_SHOWCASE
                    || mk.type() == MarkerType.LANDMARK) ? 1.0 : sc.type() == SceneType.MARKER ? 0.5 : 0.0;
            case SILHOUETTE -> player ? 0.9 : sc.type() == SceneType.PEAK || sc.type() == SceneType.CLIFF
                    || sc.type() == SceneType.MARKER ? 0.8 : 0.4;
            case FOREGROUND_PARALLAX -> sc.type() == SceneType.FOREST ? 1.0 : player ? 0.7 : 0.8;
            case AERIAL_REVEAL, LANDSCAPE_ESTABLISHING -> player ? 0.5 : group ? 0.7 : 1.0;
            case FLYOVER -> player ? 0.3 : 1.0;
            case ORBIT -> 0.9;
            case DOLLY, SLOW_ZOOM -> player || group ? 0.9 : 0.7;
            case CRANE -> 0.9;
            case CINEMATIC_PAN -> player ? 0.3 : sc.type() == SceneType.WATER || sc.type() == SceneType.PEAK ? 1.0 : 0.8;
            case OVERHEAD -> group ? 0.9 : player ? 0.6 : 0.5;
            default -> 0.2;
        };
    }

    // ------------------------------------------------------------------ candidate generation

    private static Cand bestCandidate(Context ctx, ShotStyle style, Scene scene, ShotRole role, double duration,
                                      ShotSettings baseOrNull, double forcedBearing, double jitter, int tries,
                                      SplittableRandom rng, List<ShotQuality.Used> neighbours) {
        Marker mk = scene.markerId() == null ? null : ctx.markers().get(scene.markerId());
        ShotSettings base = baseOrNull != null ? baseOrNull : ctx.baseSettings().apply(style).copy();
        Cand best = null;
        for (int t = 0; t < Math.max(1, tries); t++) {
            double bearing;
            if (!Double.isNaN(forcedBearing)) {
                bearing = forcedBearing + (t == 0 ? 0.0 : rng.nextDouble(-15.0, 15.0));
            } else if (scene.hasBearing()) {
                bearing = scene.bearing() + rng.nextDouble(-25.0, 25.0);
            } else {
                bearing = rng.nextDouble(0.0, 360.0);
            }
            ShotSettings s = base.copy();
            s.duration = duration;
            boolean playerScene = scene.type().isPlayerScene();
            double scale = baseOrNull != null ? 1.0 : scene.type() == SceneType.GROUP ? MathUtil.clamp(scene.radius() / 6.0, 1.0, 2.5)
                    : playerScene ? 1.0 : MathUtil.clamp(scene.radius() / 12.0, 0.7, 2.0);
            if (baseOrNull == null || t > 0) {
                double spread = 0.2 * jitter;
                s.distance *= scale * rng.nextDouble(1.0 - spread, 1.0 + spread);
                s.height *= rng.nextDouble(1.0 - spread, 1.0 + spread);
                s.fov *= rng.nextDouble(1.0 - 0.08 * jitter, 1.0 + 0.08 * jitter);
                if (s.sweepDegrees != 0.0 && rng.nextBoolean()) {
                    s.sweepDegrees = -s.sweepDegrees;
                }
            } else {
                s.distance *= scale;
            }
            s.lookHeight = lookHeightFor(scene);
            s = s.clamped();
            Vec3d focus = scene.focus().add(0.0, s.lookHeight, 0.0);
            double b = Math.toRadians(bearing);
            Vec3d vantage = focus.add(Math.sin(b) * s.distance, s.height, -Math.cos(b) * s.distance);
            ShotContext sc = new ShotContext(scene.focus(), s.lookHeight, vantage, bearing, ctx.viewerPitch(),
                    scene.playerUuid(), scene.playerUuid() == null ? null : scene.label());
            CameraPath path = ShotPresets.generate(style, s, sc, "Shot");
            Vec3d aim = ShotQuality.isAimed(style) ? focus
                    : style == ShotStyle.SILHOUETTE ? focus.add(0.0, 2.5, 0.0) : null;
            path = PathAvoidance.lift(path, ctx.grid(), aim);
            ShotQuality.Evaluation e = ShotQuality.evaluate(path, style, focus, scene.radius(), scene.id(), bearing,
                    ctx.grid(), ctx.timeTicks(), ctx.styles(), mk == null ? null : mk.preferredStyle(), neighbours);
            Cand c = new Cand(path, e, MathUtil.wrapDegrees(bearing), s);
            if (best == null || e.total() > best.eval().total()) {
                best = c;
            }
        }
        return best;
    }

    private static double lookHeightFor(Scene scene) {
        return switch (scene.type()) {
            case PEAK -> 3.0;
            case WATER, SHORE -> 0.5;
            case PLAYER, GROUP -> 1.0;
            case FOREST -> 4.0;
            default -> 2.0;
        };
    }
}
