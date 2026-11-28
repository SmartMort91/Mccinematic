package dev.reverie.core.camera;

/**
 * Every cinematic shot style from the REVERIE design. {@link #generatable()} marks the styles that have a
 * working path generator in the current phase; the rest are listed so project files and later phases share
 * one vocabulary, but the GUI only offers generatable ones.
 */
public enum ShotStyle {
    AERIAL_REVEAL("aerial_reveal", "Aerial reveal", true),
    LANDSCAPE_ESTABLISHING("landscape_establishing", "Landscape establishing", false),
    FLYOVER("flyover", "Flyover", true),
    DOLLY("dolly", "Dolly", true),
    ORBIT("orbit", "Orbit", true),
    PLAYER_TRACKING("player_tracking", "Player tracking", false),
    FOLLOW("follow", "Follow shot", false),
    GROUP("group", "Group shot", false),
    SILHOUETTE("silhouette", "Silhouette", false),
    FOREGROUND_PARALLAX("foreground_parallax", "Foreground parallax", false),
    CRANE("crane", "Crane movement", true),
    SLOW_ZOOM("slow_zoom", "Slow zoom", true),
    CINEMATIC_PAN("cinematic_pan", "Cinematic pan", true),
    WALKTHROUGH("walkthrough", "Walkthrough", false),
    BUILDING_SHOWCASE("building_showcase", "Building showcase", false),
    DETAIL("detail", "Detail shot", false),
    DRAMATIC_REVEAL("dramatic_reveal", "Dramatic reveal", false),
    SUNRISE_SUNSET("sunrise_sunset", "Sunrise / sunset", false),
    LONG_WIDE("long_wide", "Long-distance wide", false),
    CLOSE("close", "Close cinematic", false),
    OVERHEAD("overhead", "Overhead", true),
    ENVIRONMENTAL_TRANSITION("environmental_transition", "Environmental transition", false);

    private final String id;
    private final String label;
    private final boolean generatable;

    ShotStyle(String id, String label, boolean generatable) {
        this.id = id;
        this.label = label;
        this.generatable = generatable;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public boolean generatable() {
        return generatable;
    }

    public static ShotStyle fromId(String id) {
        for (ShotStyle s : values()) {
            if (s.id.equals(id)) {
                return s;
            }
        }
        return null;
    }

    /** The styles that currently have a generator, in declaration order. */
    public static ShotStyle[] generatableStyles() {
        return java.util.Arrays.stream(values()).filter(ShotStyle::generatable).toArray(ShotStyle[]::new);
    }
}
