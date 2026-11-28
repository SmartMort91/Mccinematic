package dev.reverie.core.camera;

import dev.reverie.core.util.Vec3d;

/** One evaluated camera pose. Yaw/pitch in Minecraft degrees (pitch positive = looking down). */
public record CameraSample(Vec3d pos, double yaw, double pitch, double fov) {
}
