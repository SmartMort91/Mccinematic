package dev.reverie.core.director;

/** How a single shot should be regenerated. Every mode keeps the shot's slot, duration and role. */
public enum RegenMode {
    CAMERA_ONLY("Camera only"),
    COMPOSITION("Composition"),
    ENTIRE_SHOT("Entire shot"),
    ANOTHER_STYLE("Another shot type"),
    MORE_CINEMATIC("More cinematic"),
    SLOWER("Slower movement"),
    MORE_DYNAMIC("More dynamic"),
    IMPROVE_COMPOSITION("Improve composition"),
    DIFFERENT_ANGLE("Same scene, new angle");

    private final String label;

    RegenMode(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public RegenMode next() {
        RegenMode[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    public RegenMode previous() {
        RegenMode[] v = values();
        return v[(ordinal() + v.length - 1) % v.length];
    }
}
