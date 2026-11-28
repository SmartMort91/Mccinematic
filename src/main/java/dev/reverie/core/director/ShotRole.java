package dev.reverie.core.director;

/** The part a shot plays in the edit's arc. */
public enum ShotRole {
    INTRO, BUILD, CLIMAX, OUTRO;

    public static ShotRole fromName(String s) {
        for (ShotRole r : values()) {
            if (r.name().equalsIgnoreCase(s)) {
                return r;
            }
        }
        return BUILD;
    }
}
