package dev.reverie.core.director;

import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.ShotSettings;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.scene.Scene;
import dev.reverie.core.scene.SceneType;
import dev.reverie.core.util.Json;
import dev.reverie.core.util.Vec3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One slot in the generated edit: its role, scene, style and the retained versions of its camera path. */
public final class PlannedShot {

    private final String id;
    private ShotRole role;
    private ShotStyle style;
    private Scene scene;
    private double duration;
    private double bearing;
    private ShotSettings settings;
    private final List<ShotVersion> versions = new ArrayList<>();
    private int active;

    public PlannedShot(ShotRole role, ShotStyle style, Scene scene, double duration, double bearing,
                       ShotSettings settings) {
        this(UUID.randomUUID().toString(), role, style, scene, duration, bearing, settings);
    }

    private PlannedShot(String id, ShotRole role, ShotStyle style, Scene scene, double duration, double bearing,
                        ShotSettings settings) {
        this.id = id;
        this.role = role;
        this.style = style;
        this.scene = scene;
        this.duration = duration;
        this.bearing = bearing;
        this.settings = settings;
    }

    public String id() {
        return id;
    }

    public ShotRole role() {
        return role;
    }

    public ShotStyle style() {
        return style;
    }

    public Scene scene() {
        return scene;
    }

    public double duration() {
        return duration;
    }

    public double bearing() {
        return bearing;
    }

    public ShotSettings settings() {
        return settings;
    }

    /** Replaces what the shot shows (used when a regeneration changes scene, style or framing). */
    public void retarget(ShotStyle style, Scene scene, double bearing, ShotSettings settings) {
        this.style = style;
        this.scene = scene;
        this.bearing = bearing;
        this.settings = settings;
    }

    public List<ShotVersion> versions() {
        return List.copyOf(versions);
    }

    public int activeIndex() {
        return active;
    }

    public ShotVersion activeVersion() {
        return versions.isEmpty() ? null : versions.get(active);
    }

    public CameraPath path() {
        ShotVersion v = activeVersion();
        return v == null ? null : v.path();
    }

    /** Adds a version and makes it the active one. */
    public void addVersion(ShotVersion v) {
        versions.add(v);
        active = versions.size() - 1;
    }

    public void setActive(int index) {
        if (index >= 0 && index < versions.size()) {
            active = index;
        }
    }

    /** Drops every version except the active one ("keep this take"). */
    public void keepOnlyActive() {
        if (versions.size() > 1) {
            ShotVersion keep = versions.get(active);
            versions.clear();
            versions.add(keep);
            active = 0;
        }
    }

    // ---- JSON

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("role", role.name());
        m.put("style", style.id());
        m.put("duration", duration);
        m.put("bearing", bearing);
        m.put("settings", settings.toJson());
        Map<String, Object> sc = new LinkedHashMap<>();
        sc.put("id", scene.id());
        sc.put("type", scene.type().name());
        sc.put("focus", scene.focus().toJson());
        sc.put("radius", scene.radius());
        sc.put("interest", scene.interest());
        sc.put("label", scene.label());
        if (scene.markerId() != null) {
            sc.put("marker", scene.markerId());
        }
        if (scene.playerUuid() != null) {
            sc.put("player", scene.playerUuid());
        }
        if (scene.hasBearing()) {
            sc.put("bearing", scene.bearing());
        }
        m.put("scene", sc);
        List<Object> vs = new ArrayList<>();
        for (ShotVersion v : versions) {
            vs.add(v.toJson());
        }
        m.put("versions", vs);
        m.put("active", active);
        return m;
    }

    /** Returns null for malformed entries. */
    public static PlannedShot fromJson(Object o) {
        Map<String, Object> m = Json.asMap(o);
        if (m == null) {
            return null;
        }
        ShotStyle style = ShotStyle.fromId(Json.str(m, "style", ""));
        Map<String, Object> sc = Json.obj(m, "scene");
        if (style == null || sc == null) {
            return null;
        }
        Vec3d focus = Vec3d.fromJson(sc.get("focus"), null);
        if (focus == null) {
            return null;
        }
        SceneType type;
        try {
            type = SceneType.valueOf(Json.str(sc, "type", "OPEN_LAND"));
        } catch (IllegalArgumentException e) {
            type = SceneType.OPEN_LAND;
        }
        Scene scene = new Scene(Json.str(sc, "id", "scene"), type, focus, Json.num(sc, "radius", 10.0),
                Json.num(sc, "interest", 0.0), Json.str(sc, "label", type.label()), Json.str(sc, "marker", null),
                Json.str(sc, "player", null), sc.containsKey("bearing") ? Json.num(sc, "bearing", Double.NaN) : Double.NaN);
        String id = Json.str(m, "id", UUID.randomUUID().toString());
        PlannedShot p = new PlannedShot(id, ShotRole.fromName(Json.str(m, "role", "BUILD")), style, scene,
                Json.num(m, "duration", 8.0), Json.num(m, "bearing", 0.0),
                ShotSettings.fromJson(Json.obj(m, "settings"), style));
        for (Object vo : Json.list(m, "versions")) {
            Map<String, Object> vm = Json.asMap(vo);
            CameraPath path = vm == null ? null : CameraPath.fromJson(vm.get("path"));
            if (path != null) {
                p.versions.add(new ShotVersion(Json.str(vm, "id", UUID.randomUUID().toString()),
                        Json.str(vm, "label", "Take"), path, Json.lng(vm, "createdAt", 0L)));
            }
        }
        if (p.versions.isEmpty()) {
            return null;
        }
        p.active = Math.max(0, Math.min(p.versions.size() - 1, Json.integer(m, "active", 0)));
        return p;
    }
}
