package dev.reverie.core.scene;

import dev.reverie.core.project.PlayerRole;
import dev.reverie.core.util.Vec3d;

/** A loaded player that may be filmed, with the role the user gave them. */
public record SubjectInfo(String uuid, String name, Vec3d pos, PlayerRole role) {
}
