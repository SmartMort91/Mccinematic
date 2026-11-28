package dev.reverie.core.scene;

import dev.reverie.core.util.Vec3d;

/**
 * A candidate place to film.
 *
 * @param focus      the point the camera frames
 * @param radius     rough size of the subject area in blocks (drives camera distance)
 * @param interest   internal ranking value (never shown to the user)
 * @param markerId   set when the scene comes from a user marker
 * @param playerUuid set for a single-player scene
 * @param bearing    preferred camera bearing in degrees, or NaN for "any"
 */
public record Scene(String id, SceneType type, Vec3d focus, double radius, double interest, String label,
                    String markerId, String playerUuid, double bearing) {

    public boolean hasBearing() {
        return !Double.isNaN(bearing);
    }
}
