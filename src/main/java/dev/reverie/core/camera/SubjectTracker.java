package dev.reverie.core.camera;

import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;

/**
 * Applies live-subject tracking on top of a baked path sample: optionally moves the whole shot with the
 * subject ("follow") and/or smoothly re-aims the camera at them. Stateful (aim smoothing); create one
 * per playback.
 */
public final class SubjectTracker {

    private final double aimRate;
    private boolean initialised;
    private double yaw;
    private double pitch;

    /** @param aimRate smoothing rate in 1/seconds; higher = tighter. 0 snaps. */
    public SubjectTracker(double aimRate) {
        this.aimRate = aimRate;
    }

    /**
     * @param liveSubject the subject's current position, or null when it is not currently available
     *                    (not loaded / left the world) - the baked sample is returned unchanged
     */
    public CameraSample apply(CameraPath.Subject subject, CameraSample base, Vec3d liveSubject, double dtSeconds) {
        if (subject == null || liveSubject == null || !liveSubject.isFinite()) {
            initialised = false;
            return base;
        }
        Vec3d pos = base.pos();
        if (subject.follow()) {
            pos = pos.add(liveSubject.sub(subject.origin()));
        }
        double targetYaw = base.yaw();
        double targetPitch = base.pitch();
        if (subject.aim()) {
            Vec3d focus = liveSubject.add(0.0, subject.lookHeight(), 0.0);
            targetYaw = MathUtil.yawTo(pos, focus);
            targetPitch = MathUtil.pitchTo(pos, focus);
        }
        if (!initialised) {
            yaw = targetYaw;
            pitch = targetPitch;
            initialised = true;
        } else {
            yaw += MathUtil.approachExp(0.0, MathUtil.angleDelta(yaw, targetYaw), aimRate, dtSeconds);
            pitch = MathUtil.approachExp(pitch, targetPitch, aimRate, dtSeconds);
        }
        return new CameraSample(pos, yaw, MathUtil.clamp(pitch, -90.0, 90.0), base.fov());
    }
}
