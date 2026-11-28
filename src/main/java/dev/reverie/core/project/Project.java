package dev.reverie.core.project;

import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.ShotSettings;
import dev.reverie.core.camera.ShotStyle;
import dev.reverie.core.director.EditPlan;
import dev.reverie.core.util.Json;
import dev.reverie.core.world.WorldOverride;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A REVERIE project (one cinematic). Mutate only on the game thread. To persist from another thread, take a
 * {@link #snapshot()} on the game thread (it serialises to plain strings) and hand that to the worker.
 *
 * <p>Unknown top-level JSON keys are preserved across load/save so files written by later phases are not
 * damaged by an older build.
 */
public final class Project {

    public static final int SCHEMA_VERSION = 1;

    private final String id;
    private String name;
    private final long createdAt;
    private long modifiedAt;
    private String modVersion = "";
    private String minecraftVersion = "";
    private String folder; // transient: directory name under Projects/, assigned by the store
    private String activePathId;

    private final Map<String, PlayerSelection> players = new LinkedHashMap<>();
    private final EnumMap<ShotStyle, ShotSettings> shotSettings = new EnumMap<>(ShotStyle.class);
    private final List<CameraPath> paths = new ArrayList<>();
    private final Map<String, Object> extra = new LinkedHashMap<>();
    private WorldOverride world = new WorldOverride();
    private final List<Marker> markers = new ArrayList<>();
    private EditPlan edit;

    public Project(String name) {
        this(UUID.randomUUID().toString(), name, System.currentTimeMillis());
    }

    private Project(String id, String name, long createdAt) {
        this.id = id;
        this.name = name;
        this.createdAt = createdAt;
        this.modifiedAt = createdAt;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        touch();
    }

    public long createdAt() {
        return createdAt;
    }

    public long modifiedAt() {
        return modifiedAt;
    }

    public String folder() {
        return folder;
    }

    public void setFolder(String folder) {
        this.folder = folder;
    }

    public void setVersions(String modVersion, String minecraftVersion) {
        this.modVersion = modVersion == null ? "" : modVersion;
        this.minecraftVersion = minecraftVersion == null ? "" : minecraftVersion;
    }

    public void touch() {
        this.modifiedAt = System.currentTimeMillis();
    }

    // ---- players

    public List<PlayerSelection> players() {
        return Collections.unmodifiableList(new ArrayList<>(players.values()));
    }

    public PlayerSelection player(String uuid) {
        return players.get(uuid);
    }

    public PlayerRole roleOf(String uuid) {
        PlayerSelection p = players.get(uuid);
        return p == null ? PlayerRole.NONE : p.role();
    }

    /** Sets a player's role; {@link PlayerRole#NONE} removes the selection. */
    public void setPlayerRole(String uuid, String name, PlayerRole role) {
        if (role == PlayerRole.NONE) {
            players.remove(uuid);
        } else {
            players.put(uuid, new PlayerSelection(uuid, name, role));
        }
        touch();
    }

    // ---- world look (client-side time of day + weather)

    public WorldOverride world() {
        return world;
    }

    public void setWorld(WorldOverride world) {
        this.world = world == null ? new WorldOverride() : world.copy();
        touch();
    }

    // ---- shot settings

    public ShotSettings shotSettings(ShotStyle style) {
        return shotSettings.computeIfAbsent(style, ShotSettings::defaultsFor);
    }

    public void setShotSettings(ShotStyle style, ShotSettings settings) {
        shotSettings.put(style, settings.copy().clamped());
        touch();
    }

    // ---- cinematic location markers

    public List<Marker> markers() {
        return Collections.unmodifiableList(markers);
    }

    public Marker marker(String id) {
        for (Marker m : markers) {
            if (m.id().equals(id)) {
                return m;
            }
        }
        return null;
    }

    public Marker addMarker(Marker m) {
        markers.add(m);
        touch();
        return m;
    }

    public boolean removeMarker(String id) {
        boolean removed = markers.removeIf(m -> m.id().equals(id));
        if (removed) {
            touch();
        }
        return removed;
    }

    public String uniqueMarkerName(String base) {
        String candidate = base;
        int n = 2;
        while (true) {
            boolean taken = false;
            for (Marker m : markers) {
                if (m.name().equalsIgnoreCase(candidate)) {
                    taken = true;
                }
            }
            if (!taken) {
                return candidate;
            }
            candidate = base + " " + n++;
        }
    }

    // ---- generated edit

    /** The generated shot sequence, or null if none has been generated yet. */
    public EditPlan edit() {
        return edit;
    }

    public void setEdit(EditPlan edit) {
        this.edit = edit;
        touch();
    }

    // ---- camera paths

    public List<CameraPath> paths() {
        return Collections.unmodifiableList(paths);
    }

    public CameraPath path(String pathId) {
        if (pathId == null) {
            return null;
        }
        for (CameraPath p : paths) {
            if (p.id().equals(pathId)) {
                return p;
            }
        }
        return null;
    }

    public CameraPath activePath() {
        return path(activePathId);
    }

    public void setActivePath(String pathId) {
        this.activePathId = path(pathId) == null ? null : pathId;
    }

    public CameraPath addPath(CameraPath path) {
        paths.add(path);
        activePathId = path.id();
        touch();
        return path;
    }

    public boolean removePath(String pathId) {
        boolean removed = paths.removeIf(p -> p.id().equals(pathId));
        if (removed) {
            if (pathId.equals(activePathId)) {
                activePathId = paths.isEmpty() ? null : paths.get(paths.size() - 1).id();
            }
            touch();
        }
        return removed;
    }

    /** Next unused "&lt;base&gt; N" name among this project's paths. */
    public String uniquePathName(String base) {
        int n = 1;
        while (true) {
            String candidate = base + " " + n;
            boolean taken = false;
            for (CameraPath p : paths) {
                if (p.name().equals(candidate)) {
                    taken = true;
                    break;
                }
            }
            if (!taken) {
                return candidate;
            }
            n++;
        }
    }

    // ---- serialisation

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>(extra);
        m.put("schemaVersion", SCHEMA_VERSION);
        m.put("id", id);
        m.put("name", name);
        m.put("createdAt", createdAt);
        m.put("modifiedAt", modifiedAt);
        m.put("modVersion", modVersion);
        m.put("minecraftVersion", minecraftVersion);

        List<Object> pl = new ArrayList<>();
        for (PlayerSelection p : players.values()) {
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("uuid", p.uuid());
            pm.put("name", p.name());
            pm.put("role", p.role().id());
            pl.add(pm);
        }
        m.put("players", pl);

        Map<String, Object> ss = new LinkedHashMap<>();
        for (Map.Entry<ShotStyle, ShotSettings> e : shotSettings.entrySet()) {
            ss.put(e.getKey().id(), e.getValue().toJson());
        }
        m.put("shotSettings", ss);

        List<Object> cp = new ArrayList<>();
        for (CameraPath p : paths) {
            cp.add(p.toJson());
        }
        m.put("cameraPaths", cp);
        m.put("world", world.toJson());
        List<Object> mk = new ArrayList<>();
        for (Marker k : markers) {
            mk.add(k.toJson());
        }
        m.put("markers", mk);
        if (edit != null) {
            m.put("edit", edit.toJson());
        }
        if (activePathId != null) {
            m.put("activePathId", activePathId);
        }
        return m;
    }

    /** Small file used for fast project listing without parsing the whole project. */
    public Map<String, Object> metadataJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("schemaVersion", SCHEMA_VERSION);
        m.put("id", id);
        m.put("name", name);
        m.put("createdAt", createdAt);
        m.put("modifiedAt", modifiedAt);
        m.put("modVersion", modVersion);
        m.put("minecraftVersion", minecraftVersion);
        m.put("pathCount", paths.size());
        m.put("playerCount", players.size());
        m.put("markerCount", markers.size());
        return m;
    }

    public ProjectSnapshot snapshot() {
        return new ProjectSnapshot(folder, id, name, Json.write(toJson()), Json.write(metadataJson()));
    }

    /** @throws Json.JsonException if the text is not a valid project document */
    public static Project fromJson(Map<String, Object> m) {
        if (m == null) {
            throw new Json.JsonException("Project root is not an object");
        }
        int schema = Json.integer(m, "schemaVersion", 1);
        if (schema > SCHEMA_VERSION) {
            throw new Json.JsonException("Project was saved by a newer REVERIE (schema " + schema + ")");
        }
        String id = Json.str(m, "id", null);
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        long now = System.currentTimeMillis();
        Project p = new Project(id, Json.str(m, "name", "Untitled"), Json.lng(m, "createdAt", now));
        p.modifiedAt = Json.lng(m, "modifiedAt", p.createdAt);
        p.modVersion = Json.str(m, "modVersion", "");
        p.minecraftVersion = Json.str(m, "minecraftVersion", "");

        for (Object o : Json.list(m, "players")) {
            Map<String, Object> pm = Json.asMap(o);
            String uuid = Json.str(pm, "uuid", null);
            PlayerRole role = PlayerRole.fromId(Json.str(pm, "role", "none"));
            if (uuid != null && role != PlayerRole.NONE) {
                p.players.put(uuid, new PlayerSelection(uuid, Json.str(pm, "name", "?"), role));
            }
        }

        Map<String, Object> ss = Json.obj(m, "shotSettings");
        if (ss != null) {
            for (Map.Entry<String, Object> e : ss.entrySet()) {
                ShotStyle style = ShotStyle.fromId(e.getKey());
                if (style != null) {
                    p.shotSettings.put(style, ShotSettings.fromJson(Json.asMap(e.getValue()), style));
                }
            }
        }

        for (Object o : Json.list(m, "cameraPaths")) {
            CameraPath path = CameraPath.fromJson(o);
            if (path != null) {
                p.paths.add(path);
            }
        }
        p.setActivePath(Json.str(m, "activePathId", null));
        p.world = WorldOverride.fromJson(Json.obj(m, "world"));
        for (Object o : Json.list(m, "markers")) {
            Marker k = Marker.fromJson(o);
            if (k != null) {
                p.markers.add(k);
            }
        }
        p.edit = EditPlan.fromJson(Json.obj(m, "edit"));

        for (Map.Entry<String, Object> e : m.entrySet()) {
            if (!KNOWN_KEYS.contains(e.getKey())) {
                p.extra.put(e.getKey(), e.getValue());
            }
        }
        return p;
    }

    private static final java.util.Set<String> KNOWN_KEYS = java.util.Set.of(
            "schemaVersion", "id", "name", "createdAt", "modifiedAt", "modVersion", "minecraftVersion",
            "players", "shotSettings", "cameraPaths", "activePathId", "world", "markers", "edit");
}
