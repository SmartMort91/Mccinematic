package dev.reverie.core.project;

import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.util.Json;
import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * A saved cinematic location: where the user stood (camera position) and which way they were looking.
 * The director films what the marker looks at, from roughly the saved direction, and prioritises it.
 */
public final class Marker {

    public static final int MIN_PRIORITY = 1;
    public static final int MAX_PRIORITY = 5;

    private final String id;
    private String name;
    private MarkerType type;
    private final Vec3d pos;
    private final double yaw;
    private final double pitch;
    private int priority = 3;
    private boolean enabled = true;
    private ShotStyle preferredStyle; // optional camera preference

    public Marker(String name, MarkerType type, Vec3d pos, double yaw, double pitch) {
        this(UUID.randomUUID().toString(), name, type, pos, yaw, pitch);
    }

    private Marker(String id, String name, MarkerType type, Vec3d pos, double yaw, double pitch) {
        this.id = id;
        this.name = name;
        this.type = type;
        this.pos = pos;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        if (name != null && !name.isBlank()) {
            this.name = name.trim();
        }
    }

    public MarkerType type() {
        return type;
    }

    public void setType(MarkerType type) {
        this.type = type;
    }

    public Vec3d pos() {
        return pos;
    }

    public double yaw() {
        return yaw;
    }

    public double pitch() {
        return pitch;
    }

    public int priority() {
        return priority;
    }

    public void setPriority(int p) {
        this.priority = MathUtil.clamp(p, MIN_PRIORITY, MAX_PRIORITY);
    }

    public boolean enabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public ShotStyle preferredStyle() {
        return preferredStyle;
    }

    public void setPreferredStyle(ShotStyle s) {
        this.preferredStyle = s;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("type", type.id());
        m.put("pos", pos.toJson());
        m.put("yaw", yaw);
        m.put("pitch", pitch);
        m.put("priority", priority);
        m.put("enabled", enabled);
        if (preferredStyle != null) {
            m.put("style", preferredStyle.id());
        }
        return m;
    }

    /** Returns null if the entry is malformed. */
    public static Marker fromJson(Object o) {
        Map<String, Object> m = Json.asMap(o);
        if (m == null) {
            return null;
        }
        Vec3d pos = Vec3d.fromJson(m.get("pos"), null);
        String id = Json.str(m, "id", null);
        if (pos == null || !pos.isFinite() || id == null || id.isBlank()) {
            return null;
        }
        Marker k = new Marker(id, Json.str(m, "name", "Marker"), MarkerType.fromId(Json.str(m, "type", "custom")),
                pos, Json.num(m, "yaw", 0.0), Json.num(m, "pitch", 0.0));
        k.setPriority(Json.integer(m, "priority", 3));
        k.enabled = Json.bool(m, "enabled", true);
        String style = Json.str(m, "style", null);
        k.preferredStyle = style == null ? null : ShotStyle.fromId(style);
        return k;
    }
}
