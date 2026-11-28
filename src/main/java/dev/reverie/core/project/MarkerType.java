package dev.reverie.core.project;

/** Kinds of cinematic location marker. */
public enum MarkerType {
    FILM_HERE("film_here", "Film here"),
    BEST_VIEWPOINT("best_viewpoint", "Best viewpoint"),
    LANDMARK("landmark", "Landmark"),
    BUILDING_SHOWCASE("building_showcase", "Building showcase"),
    PLAYER_MEETING("player_meeting", "Player meeting"),
    SCENIC("scenic", "Scenic location"),
    OPENING_SHOT("opening_shot", "Opening shot"),
    ENDING_SHOT("ending_shot", "Ending shot"),
    CUSTOM("custom", "Custom");

    private final String id;
    private final String label;

    MarkerType(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public MarkerType next() {
        MarkerType[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    public static MarkerType fromId(String id) {
        for (MarkerType t : values()) {
            if (t.id.equals(id)) {
                return t;
            }
        }
        return CUSTOM;
    }
}
