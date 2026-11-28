package dev.reverie.core.world;

/** Client-side weather appearance. REAL leaves the server/world weather untouched. */
public enum WeatherMode {
    REAL("real", "Real weather"),
    CLEAR("clear", "Clear"),
    RAIN("rain", "Rain"),
    THUNDER("thunder", "Thunder");

    private final String id;
    private final String label;

    WeatherMode(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public static WeatherMode fromId(String id, WeatherMode def) {
        for (WeatherMode m : values()) {
            if (m.id.equals(id)) {
                return m;
            }
        }
        return def;
    }
}
