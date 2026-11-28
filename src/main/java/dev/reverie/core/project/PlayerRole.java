package dev.reverie.core.project;

/** How a selected player should be used by the cinematic director. */
public enum PlayerRole {
    NONE("none", "Not selected"),
    FEATURED("featured", "Featured subject"),
    SECONDARY("secondary", "Secondary subject"),
    GROUP("group", "Group subject"),
    TRACK("track", "Track this player"),
    SHOWCASE("showcase", "Showcase this player"),
    IGNORE("ignore", "Ignore this player");

    private final String id;
    private final String label;

    PlayerRole(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public PlayerRole next() {
        PlayerRole[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    public static PlayerRole fromId(String id) {
        for (PlayerRole r : values()) {
            if (r.id.equals(id)) {
                return r;
            }
        }
        return NONE;
    }
}
