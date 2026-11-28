package dev.reverie.core.director;

import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.util.Json;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The generated shot sequence: ordered {@link PlannedShot}s that together form one edit. Phase 4 turns this
 * into the timeline; Phase 2 stores it in the project and lets each shot be previewed and regenerated.
 */
public final class EditPlan {

    private long seed;
    private double targetSeconds;
    private long generatedAt;
    private final List<ShotStyle> styles = new ArrayList<>();
    private final List<PlannedShot> shots = new ArrayList<>();

    public EditPlan(long seed, double targetSeconds, List<ShotStyle> styles) {
        this.seed = seed;
        this.targetSeconds = targetSeconds;
        this.generatedAt = System.currentTimeMillis();
        this.styles.addAll(styles);
    }

    public long seed() {
        return seed;
    }

    public double targetSeconds() {
        return targetSeconds;
    }

    public long generatedAt() {
        return generatedAt;
    }

    public List<ShotStyle> styles() {
        return Collections.unmodifiableList(styles);
    }

    public List<PlannedShot> shots() {
        return shots;
    }

    public double totalDuration() {
        double t = 0;
        for (PlannedShot s : shots) {
            t += s.duration();
        }
        return t;
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("seed", seed);
        m.put("target", targetSeconds);
        m.put("generatedAt", generatedAt);
        List<Object> st = new ArrayList<>();
        for (ShotStyle s : styles) {
            st.add(s.id());
        }
        m.put("styles", st);
        List<Object> sh = new ArrayList<>();
        for (PlannedShot s : shots) {
            sh.add(s.toJson());
        }
        m.put("shots", sh);
        return m;
    }

    /** Returns null when the object is absent; malformed shots are skipped. */
    public static EditPlan fromJson(Map<String, Object> m) {
        if (m == null) {
            return null;
        }
        List<ShotStyle> styles = new ArrayList<>();
        for (Object o : Json.list(m, "styles")) {
            ShotStyle s = o instanceof String id ? ShotStyle.fromId(id) : null;
            if (s != null) {
                styles.add(s);
            }
        }
        EditPlan p = new EditPlan(Json.lng(m, "seed", 0L), Json.num(m, "target", 60.0), styles);
        p.generatedAt = Json.lng(m, "generatedAt", p.generatedAt);
        for (Object o : Json.list(m, "shots")) {
            PlannedShot s = PlannedShot.fromJson(o);
            if (s != null) {
                p.shots.add(s);
            }
        }
        return p;
    }
}
