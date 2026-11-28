package dev.reverie.core.scene;

/** What makes a scene cinematically interesting. */
public enum SceneType {
    PEAK("Peak"), CLIFF("Cliff"), VALLEY("Valley"), WATER("Open water"), SHORE("Shoreline"), FOREST("Forest"),
    OPEN_LAND("Open land"), PLAYER("Player"), GROUP("Group"), MARKER("Marker");

    private final String label;

    SceneType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isPlayerScene() {
        return this == PLAYER || this == GROUP;
    }
}
