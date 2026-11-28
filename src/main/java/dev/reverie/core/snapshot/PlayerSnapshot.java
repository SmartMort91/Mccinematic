package dev.reverie.core.snapshot;

import dev.reverie.core.util.Vec3d;

/**
 * Immutable copy of a player's state, captured on the game thread. Worker threads must only ever see
 * snapshots like this, never live Minecraft entities.
 */
public record PlayerSnapshot(String uuid, String name, Vec3d pos, double yaw, double pitch) {
}
