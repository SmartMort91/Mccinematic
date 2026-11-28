package dev.reverie.core.camera;

import dev.reverie.core.util.Vec3d;

/**
 * Immutable inputs for shot generation, captured on the game thread.
 *
 * @param subjectOrigin base position of the subject (a player's feet, or the framed point)
 * @param lookHeight    height above {@code subjectOrigin} that is framed
 * @param viewerPos     the camera/viewer position when generation was requested
 * @param viewerYaw     viewer yaw in degrees; shots start looking in this direction
 * @param viewerPitch   viewer pitch in degrees
 * @param playerUuid    UUID of the subject player, or null when the subject is just a point
 * @param playerName    display name of the subject player, or null
 */
public record ShotContext(Vec3d subjectOrigin, double lookHeight, Vec3d viewerPos, double viewerYaw,
                          double viewerPitch, String playerUuid, String playerName) {

    public Vec3d focus() {
        return subjectOrigin.add(0.0, lookHeight, 0.0);
    }

    public boolean hasPlayer() {
        return playerUuid != null;
    }
}
