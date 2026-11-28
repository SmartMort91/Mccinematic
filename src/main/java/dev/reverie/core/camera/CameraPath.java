package dev.reverie.core.camera;

import dev.reverie.core.util.Json;
import dev.reverie.core.util.Vec3d;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An editable camera path: keyframes sorted by time, a global easing curve and optional live-subject
 * tracking info. Mutated only on the game thread; background work must use {@link #copy()} snapshots.
 */
public final class CameraPath {

    /**
     * Describes a player the camera should keep framed during playback.
     *
     * @param playerUuid UUID of the tracked player
     * @param playerName last known name (display only)
     * @param origin     the player's position when the path was generated
     * @param lookHeight height above the player's position that the camera aims at
     * @param follow     if true, keyframe positions move with the player (offset = live - origin)
     * @param aim        if true, rotation is overridden to look at the live subject
     */
    public record Subject(String playerUuid, String playerName, Vec3d origin, double lookHeight,
                          boolean follow, boolean aim) {

        Map<String, Object> toJson() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("uuid", playerUuid);
            m.put("name", playerName);
            m.put("origin", origin.toJson());
            m.put("lookHeight", lookHeight);
            m.put("follow", follow);
            m.put("aim", aim);
            return m;
        }

        static Subject fromJson(Object o) {
            Map<String, Object> m = Json.asMap(o);
            if (m == null) {
                return null;
            }
            String uuid = Json.str(m, "uuid", null);
            Vec3d origin = Vec3d.fromJson(m.get("origin"), null);
            if (uuid == null || origin == null) {
                return null;
            }
            return new Subject(uuid, Json.str(m, "name", "?"), origin, Json.num(m, "lookHeight", 1.0),
                    Json.bool(m, "follow", false), Json.bool(m, "aim", true));
        }
    }

    private final String id;
    private String name;
    private Easing easing = Easing.EASE_IN_OUT;
    private String style; // ShotStyle id for generated paths, null for hand-recorded ones
    private Subject subject;
    private final List<Keyframe> keyframes = new ArrayList<>();

    public CameraPath(String name) {
        this(UUID.randomUUID().toString(), name);
    }

    public CameraPath(String id, String name) {
        this.id = id;
        this.name = name;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Easing easing() {
        return easing;
    }

    public void setEasing(Easing easing) {
        this.easing = easing;
    }

    public String style() {
        return style;
    }

    public void setStyle(String style) {
        this.style = style;
    }

    public Subject subject() {
        return subject;
    }

    public void setSubject(Subject subject) {
        this.subject = subject;
    }

    public List<Keyframe> keyframes() {
        return Collections.unmodifiableList(keyframes);
    }

    public int size() {
        return keyframes.size();
    }

    public double duration() {
        return keyframes.isEmpty() ? 0.0 : keyframes.get(keyframes.size() - 1).time();
    }

    /** Inserts keeping time order. Returns false (and ignores the frame) if it is invalid. */
    public boolean addKeyframe(Keyframe k) {
        if (k == null || !k.isValid()) {
            return false;
        }
        int idx = keyframes.size();
        while (idx > 0 && keyframes.get(idx - 1).time() > k.time()) {
            idx--;
        }
        keyframes.add(idx, k);
        return true;
    }

    public boolean removeKeyframe(int index) {
        if (index < 0 || index >= keyframes.size()) {
            return false;
        }
        keyframes.remove(index);
        return true;
    }

    public void clearKeyframes() {
        keyframes.clear();
    }

    public CameraPath copy() {
        CameraPath c = new CameraPath(id, name);
        c.easing = easing;
        c.style = style;
        c.subject = subject;
        c.keyframes.addAll(keyframes);
        return c;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("name", name);
        m.put("easing", easing.id());
        if (style != null) {
            m.put("style", style);
        }
        if (subject != null) {
            m.put("subject", subject.toJson());
        }
        List<Object> ks = new ArrayList<>(keyframes.size());
        for (Keyframe k : keyframes) {
            ks.add(k.toJson());
        }
        m.put("keyframes", ks);
        return m;
    }

    /** Returns null for unusable entries; malformed keyframes inside a path are skipped. */
    public static CameraPath fromJson(Object o) {
        Map<String, Object> m = Json.asMap(o);
        if (m == null) {
            return null;
        }
        String id = Json.str(m, "id", null);
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        CameraPath p = new CameraPath(id, Json.str(m, "name", "Path"));
        p.easing = Easing.fromId(Json.str(m, "easing", null), Easing.EASE_IN_OUT);
        p.style = Json.str(m, "style", null);
        p.subject = Subject.fromJson(m.get("subject"));
        for (Object ko : Json.list(m, "keyframes")) {
            p.addKeyframe(Keyframe.fromJson(ko));
        }
        return p;
    }
}
