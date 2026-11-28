package dev.reverie.core.director;

import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.Keyframe;
import dev.reverie.core.camera.PathSampler;
import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;
import dev.reverie.core.world.TerrainGrid;

import java.util.List;

/**
 * Keeps a generated camera path above the terrain. Heightmap-based: it prevents flying into hills and the
 * ground, but cannot see caves, overhangs or buildings.
 */
public final class PathAvoidance {

    public static final double MARGIN = 1.8;

    private PathAvoidance() {
    }

    /**
     * @param aimTarget if non-null, keyframe rotations are recomputed to keep looking at it after lifting
     * @return a corrected copy (the input is not modified)
     */
    public static CameraPath lift(CameraPath in, TerrainGrid grid, Vec3d aimTarget) {
        CameraPath out = in.copy();
        if (grid == null || out.size() < 2) {
            return out;
        }
        for (int pass = 0; pass < 4; pass++) {
            boolean changed = false;
            List<Keyframe> ks = out.keyframes();
            Keyframe[] fixed = new Keyframe[ks.size()];
            for (int i = 0; i < ks.size(); i++) {
                fixed[i] = ks.get(i);
            }
            for (int i = 0; i < fixed.length; i++) {
                double g = grid.groundAt(fixed[i].pos().x(), fixed[i].pos().z());
                if (!Double.isNaN(g) && fixed[i].pos().y() < g + MARGIN) {
                    fixed[i] = withY(fixed[i], g + MARGIN, aimTarget);
                    changed = true;
                }
            }
            // spline overshoot between keyframes: raise the whole path by the worst deficit
            CameraPath tmp = rebuild(out, fixed);
            double deficit = worstDeficit(tmp, grid);
            if (deficit > 0) {
                double lift = Math.min(40.0, deficit + 0.5);
                for (int i = 0; i < fixed.length; i++) {
                    fixed[i] = withY(fixed[i], fixed[i].pos().y() + lift, aimTarget);
                }
                changed = true;
            }
            out = rebuild(out, fixed);
            if (!changed) {
                break;
            }
        }
        return out;
    }

    /** Largest amount (blocks) by which the sampled path dips below terrain + margin; 0 if clear. */
    public static double worstDeficit(CameraPath path, TerrainGrid grid) {
        if (grid == null || path.size() < 2) {
            return 0.0;
        }
        PathSampler s = new PathSampler(path);
        double worst = 0.0;
        int n = Math.max(10, (int) Math.ceil(s.duration() / 0.25));
        for (int i = 0; i <= n; i++) {
            Vec3d p = s.sample(s.duration() * i / n).pos();
            double g = grid.groundAt(p.x(), p.z());
            if (!Double.isNaN(g)) {
                worst = Math.max(worst, g + MARGIN - p.y());
            }
        }
        return worst;
    }

    private static Keyframe withY(Keyframe k, double y, Vec3d aimTarget) {
        Vec3d p = new Vec3d(k.pos().x(), y, k.pos().z());
        if (aimTarget == null) {
            return new Keyframe(k.time(), p, k.yaw(), k.pitch(), k.fov());
        }
        return new Keyframe(k.time(), p, MathUtil.yawTo(p, aimTarget), MathUtil.pitchTo(p, aimTarget), k.fov());
    }

    private static CameraPath rebuild(CameraPath template, Keyframe[] ks) {
        CameraPath p = template.copy();
        p.clearKeyframes();
        for (Keyframe k : ks) {
            p.addKeyframe(k);
        }
        return p;
    }
}
