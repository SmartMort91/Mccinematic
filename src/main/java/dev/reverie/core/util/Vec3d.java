package dev.reverie.core.util;

import java.util.ArrayList;
import java.util.List;

/** Immutable double-precision 3D vector. Minecraft-independent so camera maths is unit-testable. */
public record Vec3d(double x, double y, double z) {

    public static final Vec3d ZERO = new Vec3d(0, 0, 0);

    public Vec3d add(Vec3d o) {
        return new Vec3d(x + o.x, y + o.y, z + o.z);
    }

    public Vec3d add(double dx, double dy, double dz) {
        return new Vec3d(x + dx, y + dy, z + dz);
    }

    public Vec3d sub(Vec3d o) {
        return new Vec3d(x - o.x, y - o.y, z - o.z);
    }

    public Vec3d scale(double f) {
        return new Vec3d(x * f, y * f, z * f);
    }

    public double dot(Vec3d o) {
        return x * o.x + y * o.y + z * o.z;
    }

    public double lengthSq() {
        return x * x + y * y + z * z;
    }

    public double length() {
        return Math.sqrt(lengthSq());
    }

    public double distanceTo(Vec3d o) {
        return sub(o).length();
    }

    public Vec3d normalize() {
        double len = length();
        return len < 1e-12 ? ZERO : scale(1.0 / len);
    }

    public Vec3d lerp(Vec3d o, double t) {
        return new Vec3d(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t);
    }

    public boolean isFinite() {
        return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z);
    }

    /** Unit look vector for a Minecraft yaw/pitch pair (degrees, pitch positive = down). */
    public static Vec3d fromRotation(double yawDeg, double pitchDeg) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cp = Math.cos(pitch);
        return new Vec3d(-Math.sin(yaw) * cp, -Math.sin(pitch), Math.cos(yaw) * cp);
    }

    public List<Object> toJson() {
        List<Object> l = new ArrayList<>(3);
        l.add(x);
        l.add(y);
        l.add(z);
        return l;
    }

    /** Returns {@code def} when the value is missing or malformed. */
    public static Vec3d fromJson(Object o, Vec3d def) {
        List<Object> l = Json.asList(o);
        if (l == null || l.size() != 3) {
            return def;
        }
        if (l.get(0) instanceof Number a && l.get(1) instanceof Number b && l.get(2) instanceof Number c) {
            Vec3d v = new Vec3d(a.doubleValue(), b.doubleValue(), c.doubleValue());
            return v.isFinite() ? v : def;
        }
        return def;
    }
}
