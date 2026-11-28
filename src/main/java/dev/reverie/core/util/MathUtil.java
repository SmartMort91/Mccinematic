package dev.reverie.core.util;

/** Small numeric helpers shared by camera, GUI and persistence code. */
public final class MathUtil {

    private MathUtil() {
    }

    public static double clamp(double v, double min, double max) {
        return v < min ? min : Math.min(v, max);
    }

    public static int clamp(int v, int min, int max) {
        return v < min ? min : Math.min(v, max);
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }

    /** Wraps an angle in degrees to [-180, 180). */
    public static double wrapDegrees(double deg) {
        double d = deg % 360.0;
        if (d >= 180.0) {
            d -= 360.0;
        }
        if (d < -180.0) {
            d += 360.0;
        }
        return d;
    }

    /** Shortest signed rotation (degrees) that takes {@code from} to {@code to}. */
    public static double angleDelta(double from, double to) {
        return wrapDegrees(to - from);
    }

    /**
     * Frame-rate independent exponential approach: moves {@code current} towards {@code target}
     * with the given rate (1/seconds). A rate of 0 or less snaps instantly.
     */
    public static double approachExp(double current, double target, double rate, double dt) {
        if (rate <= 0.0) {
            return target;
        }
        double k = 1.0 - Math.exp(-rate * Math.max(0.0, dt));
        return current + (target - current) * k;
    }

    /** Yaw (degrees, Minecraft convention: 0 = +Z, 90 = -X) from {@code from} looking at {@code to}. */
    public static double yawTo(Vec3d from, Vec3d to) {
        double dx = to.x() - from.x();
        double dz = to.z() - from.z();
        if (Math.abs(dx) < 1e-9 && Math.abs(dz) < 1e-9) {
            return 0.0;
        }
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    /** Pitch (degrees, positive = looking down) from {@code from} looking at {@code to}. */
    public static double pitchTo(Vec3d from, Vec3d to) {
        double dx = to.x() - from.x();
        double dy = to.y() - from.y();
        double dz = to.z() - from.z();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        return Math.toDegrees(-Math.atan2(dy, horizontal));
    }
}
