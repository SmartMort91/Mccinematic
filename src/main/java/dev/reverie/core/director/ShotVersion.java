package dev.reverie.core.director;

import dev.reverie.core.camera.CameraPath;

import java.util.LinkedHashMap;
import java.util.Map;

/** One generated take of a shot. Kept so alternatives can be compared and the user picks which to keep. */
public record ShotVersion(String id, String label, CameraPath path, long createdAt) {

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("label", label);
        m.put("createdAt", createdAt);
        m.put("path", path.toJson());
        return m;
    }
}
