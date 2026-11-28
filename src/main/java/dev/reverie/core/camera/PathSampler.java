package dev.reverie.core.camera;

import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;

import java.util.List;

/**
 * Evaluates a {@link CameraPath} as a C1-continuous cubic Hermite spline in time.
 *
 * <p>Tangents are finite differences over the (non-uniform) keyframe times, so velocity is continuous
 * through every keyframe (no robotic stops) while the camera still passes exactly through each pose.
 * Yaw is unwrapped first so a path from 350° to 10° rotates 20° rather than 340°. The sampler is an
 * immutable copy of the path data and is safe to use from worker threads.
 */
public final class PathSampler {

    private final int n;
    private final double[] t;
    private final double[] x;
    private final double[] y;
    private final double[] z;
    private final double[] yaw;
    private final double[] pitch;
    private final double[] fov;
    private final Easing easing;

    public PathSampler(CameraPath path) {
        List<Keyframe> ks = path.keyframes();
        this.n = ks.size();
        this.easing = path.easing();
        t = new double[n];
        x = new double[n];
        y = new double[n];
        z = new double[n];
        yaw = new double[n];
        pitch = new double[n];
        fov = new double[n];
        double prevYaw = 0;
        for (int i = 0; i < n; i++) {
            Keyframe k = ks.get(i);
            t[i] = k.time();
            x[i] = k.pos().x();
            y[i] = k.pos().y();
            z[i] = k.pos().z();
            pitch[i] = k.pitch();
            fov[i] = k.fov();
            yaw[i] = i == 0 ? k.yaw() : prevYaw + MathUtil.angleDelta(prevYaw, k.yaw());
            prevYaw = yaw[i];
        }
    }

    public int size() {
        return n;
    }

    public double duration() {
        return n == 0 ? 0.0 : t[n - 1];
    }

    /** Samples at wall-clock path time, applying the path's global easing. Null if the path is empty. */
    public CameraSample sample(double timeSeconds) {
        if (n == 0) {
            return null;
        }
        double d = duration();
        double te = d <= 0.0 ? 0.0 : easing.apply(timeSeconds / d) * d;
        return sampleRaw(te);
    }

    /** Samples the spline without easing. Null if the path is empty. */
    public CameraSample sampleRaw(double time) {
        if (n == 0) {
            return null;
        }
        if (n == 1 || time <= t[0]) {
            return pose(0);
        }
        if (time >= t[n - 1]) {
            return pose(n - 1);
        }
        int i = 0;
        while (i < n - 2 && time >= t[i + 1]) {
            i++;
        }
        double dt = t[i + 1] - t[i];
        if (dt <= 1e-9) {
            return pose(i + 1);
        }
        double u = (time - t[i]) / dt;
        double px = hermite(x, i, u, dt);
        double py = hermite(y, i, u, dt);
        double pz = hermite(z, i, u, dt);
        double yw = hermite(yaw, i, u, dt);
        double pt = MathUtil.clamp(hermite(pitch, i, u, dt), -90.0, 90.0);
        double fv = MathUtil.clamp(hermite(fov, i, u, dt), 5.0, 160.0);
        return new CameraSample(new Vec3d(px, py, pz), yw, pt, fv);
    }

    private CameraSample pose(int i) {
        return new CameraSample(new Vec3d(x[i], y[i], z[i]), yaw[i], pitch[i], fov[i]);
    }

    private double tangent(double[] v, int i) {
        if (n < 2) {
            return 0.0;
        }
        if (i == 0) {
            double dt = t[1] - t[0];
            return dt <= 1e-9 ? 0.0 : (v[1] - v[0]) / dt;
        }
        if (i == n - 1) {
            double dt = t[n - 1] - t[n - 2];
            return dt <= 1e-9 ? 0.0 : (v[n - 1] - v[n - 2]) / dt;
        }
        double dt = t[i + 1] - t[i - 1];
        return dt <= 1e-9 ? 0.0 : (v[i + 1] - v[i - 1]) / dt;
    }

    private double hermite(double[] v, int i, double u, double dt) {
        double m0 = tangent(v, i) * dt;
        double m1 = tangent(v, i + 1) * dt;
        double u2 = u * u;
        double u3 = u2 * u;
        double h00 = 2 * u3 - 3 * u2 + 1;
        double h10 = u3 - 2 * u2 + u;
        double h01 = -2 * u3 + 3 * u2;
        double h11 = u3 - u2;
        return h00 * v[i] + h10 * m0 + h01 * v[i + 1] + h11 * m1;
    }
}
