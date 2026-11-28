package dev.reverie.core.camera;

/** Time-remapping curves applied to a whole camera path (progress 0..1 in, 0..1 out). */
public enum Easing {
    LINEAR("linear", "Linear"),
    EASE_IN("ease_in", "Ease in"),
    EASE_OUT("ease_out", "Ease out"),
    EASE_IN_OUT("ease_in_out", "Ease in-out"),
    SINE_IN_OUT("sine_in_out", "Sine in-out");

    private final String id;
    private final String label;

    Easing(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public double apply(double t) {
        double x = t <= 0.0 ? 0.0 : Math.min(t, 1.0);
        return switch (this) {
            case LINEAR -> x;
            case EASE_IN -> x * x;
            case EASE_OUT -> 1.0 - (1.0 - x) * (1.0 - x);
            case EASE_IN_OUT -> x * x * x * (x * (x * 6.0 - 15.0) + 10.0); // smootherstep
            case SINE_IN_OUT -> 0.5 - 0.5 * Math.cos(Math.PI * x);
        };
    }

    public Easing next() {
        Easing[] v = values();
        return v[(ordinal() + 1) % v.length];
    }

    public Easing previous() {
        Easing[] v = values();
        return v[(ordinal() + v.length - 1) % v.length];
    }

    public static Easing fromId(String id, Easing def) {
        for (Easing e : values()) {
            if (e.id.equals(id)) {
                return e;
            }
        }
        return def;
    }
}
