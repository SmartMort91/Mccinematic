package dev.reverie.core.director;

import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.CameraSample;
import dev.reverie.core.camera.PathSampler;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;
import dev.reverie.core.world.TerrainGrid;

import java.util.List;
import java.util.Set;

/**
 * Internal shot-quality evaluation used to choose between candidate shots and to regenerate weak ones.
 * Results are numbers for the director only: they are never serialised, drawn or logged into footage.
 */
public final class ShotQuality {

    /** What earlier/neighbouring shots looked like (for variety and repetition). */
    public record Used(ShotStyle style, String sceneId, double bearing) {
    }

    /** Component scores, each 0..1 (1 = good). */
    public record Evaluation(double smoothness, double obstruction, double visibility, double framing,
                             double composition, double depth, double lighting, double variety, double relevance) {

        public double total() {
            return 0.18 * smoothness + 0.20 * obstruction + 0.14 * visibility + 0.12 * framing
                    + 0.10 * composition + 0.06 * depth + 0.06 * lighting + 0.08 * variety + 0.06 * relevance;
        }
    }

    public static final double WEAK_BELOW = 0.66;

    private ShotQuality() {
    }

    static boolean isAimed(ShotStyle s) {
        return switch (s) {
            case CINEMATIC_PAN, FLYOVER, OVERHEAD, SILHOUETTE -> false;
            default -> true;
        };
    }

    /**
     * @param grid      terrain snapshot, or null when unavailable (obstruction/depth are then neutral)
     * @param timeTicks time of day (0 = 06:00), or -1 when unknown
     */
    public static Evaluation evaluate(CameraPath path, ShotStyle style, Vec3d focus, double sceneRadius,
                                      String sceneId, double bearing, TerrainGrid grid, int timeTicks,
                                      Set<ShotStyle> requested, ShotStyle preferred, List<Used> neighbours) {
        PathSampler sampler = new PathSampler(path);
        double dur = Math.max(0.5, sampler.duration());
        int n = Math.min(80, Math.max(12, (int) Math.ceil(dur / 0.15)));
        double dt = dur / n;

        double maxYawRate = 0;
        double maxPitchRate = 0;
        double maxSpeed = 0;
        double maxAccel = 0;
        double prevSpeed = 0;
        int blocked = 0;
        int losBlocked = 0;
        int inFrame = 0;
        double framingSum = 0;
        double pitchSum = 0;
        double heightScoreSum = 0;
        boolean aimed = isAimed(style);

        CameraSample prev = null;
        for (int i = 0; i <= n; i++) {
            CameraSample c = sampler.sample(dur * i / n);
            if (prev != null) {
                maxYawRate = Math.max(maxYawRate, Math.abs(MathUtil.angleDelta(prev.yaw(), c.yaw())) / dt);
                maxPitchRate = Math.max(maxPitchRate, Math.abs(c.pitch() - prev.pitch()) / dt);
                double speed = c.pos().distanceTo(prev.pos()) / dt;
                maxSpeed = Math.max(maxSpeed, speed);
                if (i > 1) {
                    maxAccel = Math.max(maxAccel, Math.abs(speed - prevSpeed) / dt);
                }
                prevSpeed = speed;
            }
            prev = c;

            if (grid != null) {
                if (grid.blocked(c.pos(), 1.0)) {
                    blocked++;
                }
                if (!grid.lineClear(c.pos(), focus.add(0, 0.5, 0), 0.2)) {
                    losBlocked++;
                }
            }

            Vec3d to = focus.sub(c.pos());
            double dist = to.length();
            double yawErr = Math.abs(MathUtil.angleDelta(c.yaw(), MathUtil.yawTo(c.pos(), focus)));
            double pitchErr = Math.abs(c.pitch() - MathUtil.pitchTo(c.pos(), focus));
            double half = c.fov() * 0.5;
            if (yawErr <= half * 0.9 && pitchErr <= half * 0.9) {
                inFrame++;
            }
            double ratio = dist / Math.max(2.0, sceneRadius);
            framingSum += ratio < 0.6 ? ratio / 0.6 : ratio <= 6.5 ? 1.0 : Math.max(0.2, 1.0 - (ratio - 6.5) / 10.0);
            pitchSum += c.pitch();
            double clear = grid == null ? Double.NaN : grid.groundAt(c.pos().x(), c.pos().z());
            double above = Double.isNaN(clear) ? 5.0 : c.pos().y() - clear;
            heightScoreSum += above < 1.0 ? 0.2 : above > 70.0 ? 0.5 : 1.0;
        }
        int samples = n + 1;

        double yawPenalty = clamp01((maxYawRate - 40.0) / 70.0);
        double pitchPenalty = clamp01((maxPitchRate - 30.0) / 60.0);
        double accelPenalty = clamp01((maxAccel - 12.0) / 30.0);
        double speedPenalty = clamp01((maxSpeed - 22.0) / 30.0);
        double smoothness = 1.0 - Math.min(1.0, 0.35 * yawPenalty + 0.25 * pitchPenalty + 0.2 * accelPenalty + 0.2 * speedPenalty);

        double obstruction = grid == null ? 1.0
                : clamp01(1.0 - 3.0 * blocked / samples) * clamp01(1.0 - 1.5 * losBlocked / samples);

        double frac = inFrame / (double) samples;
        double visibility = aimed ? clamp01(frac / 0.9) : clamp01(0.35 + frac);

        double framing = framingSum / samples;
        double avgPitch = pitchSum / samples;
        double pitchScore = style == ShotStyle.OVERHEAD ? 1.0
                : avgPitch >= -12 && avgPitch <= 42 ? 1.0 : Math.max(0.2, 1.0 - (Math.abs(avgPitch - 15) - 27) / 40.0);
        double composition = 0.5 * pitchScore + 0.5 * (heightScoreSum / samples);

        double depth = depthScore(sampler, dur, grid);
        double lighting = lighting(timeTicks);
        double variety = variety(style, sceneId, bearing, neighbours);
        double relevance = (requested == null || requested.isEmpty() || requested.contains(style)) ? 1.0 : 0.4;
        if (preferred != null && preferred == style) {
            relevance = 1.0;
        }
        return new Evaluation(smoothness, obstruction, visibility, framing, composition, depth, lighting, variety,
                relevance);
    }

    private static double depthScore(PathSampler s, double dur, TerrainGrid grid) {
        if (grid == null) {
            return 0.6;
        }
        CameraSample mid = s.sample(dur * 0.5);
        Vec3d dir = Vec3d.fromRotation(mid.yaw(), 0.0);
        double lo = Double.MAX_VALUE;
        double hi = -Double.MAX_VALUE;
        int found = 0;
        for (double d : new double[]{8, 20, 40, 70}) {
            Vec3d p = mid.pos().add(dir.scale(d));
            double g = grid.groundAt(p.x(), p.z());
            if (!Double.isNaN(g)) {
                lo = Math.min(lo, g);
                hi = Math.max(hi, g);
                found++;
            }
        }
        if (found < 2) {
            return 0.5;
        }
        return 0.4 + 0.6 * clamp01((hi - lo) / 18.0);
    }

    /** Golden-hour light scores highest, midday good, night poor. 0 = 06:00. */
    static double lighting(int ticks) {
        if (ticks < 0) {
            return 0.7;
        }
        int t = Math.floorMod(ticks, 24000);
        if (t <= 1500 || t >= 22500 || (t >= 10500 && t <= 13500)) {
            return 1.0;
        }
        if (t < 10500) {
            return 0.8;
        }
        return t < 22500 && t > 14000 ? 0.45 : 0.7;
    }

    private static double variety(ShotStyle style, String sceneId, double bearing, List<Used> neighbours) {
        if (neighbours == null || neighbours.isEmpty()) {
            return 1.0;
        }
        double v = 1.0;
        Used last = neighbours.get(neighbours.size() - 1);
        if (last.style() == style) {
            v -= 0.4;
        }
        if (last.sceneId().equals(sceneId)) {
            v -= 0.3;
        }
        int same = 0;
        for (Used u : neighbours) {
            if (u.style() == style) {
                same++;
            }
            if (u.sceneId().equals(sceneId) && Math.abs(MathUtil.angleDelta(u.bearing(), bearing)) < 35.0) {
                v -= 0.25;
            }
        }
        v -= 0.08 * same;
        return clamp01(v);
    }

    private static double clamp01(double v) {
        return v < 0 ? 0 : Math.min(v, 1);
    }
}
