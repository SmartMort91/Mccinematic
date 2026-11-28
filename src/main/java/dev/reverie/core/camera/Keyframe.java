package dev.reverie.core.camera;

import dev.reverie.core.util.Json;
import dev.reverie.core.util.Vec3d;

import java.util.LinkedHashMap;
import java.util.Map;

/** A camera pose at a point in time (seconds from path start). */
public record Keyframe(double time, Vec3d pos, double yaw, double pitch, double fov) {

    public boolean isValid() {
        return Double.isFinite(time) && time >= 0.0 && pos != null && pos.isFinite()
                && Double.isFinite(yaw) && Double.isFinite(pitch) && Double.isFinite(fov);
    }

    public Keyframe withTime(double newTime) {
        return new Keyframe(newTime, pos, yaw, pitch, fov);
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("t", time);
        m.put("pos", pos.toJson());
        m.put("yaw", yaw);
        m.put("pitch", pitch);
        m.put("fov", fov);
        return m;
    }

    /** Returns null when the entry is malformed. */
    public static Keyframe fromJson(Object o) {
        Map<String, Object> m = Json.asMap(o);
        if (m == null) {
            return null;
        }
        Vec3d pos = Vec3d.fromJson(m.get("pos"), null);
        if (pos == null) {
            return null;
        }
        Keyframe k = new Keyframe(Json.num(m, "t", Double.NaN), pos, Json.num(m, "yaw", 0.0),
                Json.num(m, "pitch", 0.0), Json.num(m, "fov", 70.0));
        return k.isValid() ? k : null;
    }
}
