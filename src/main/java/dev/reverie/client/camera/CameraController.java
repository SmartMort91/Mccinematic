package dev.reverie.client.camera;

import dev.reverie.client.ReverieRuntime;
import dev.reverie.client.compat.FovBridge;
import dev.reverie.client.world.PlayerLookup;
import dev.reverie.core.camera.CameraPath;
import dev.reverie.core.camera.CameraSample;
import dev.reverie.core.camera.PathPlayer;
import dev.reverie.core.camera.SubjectTracker;
import dev.reverie.core.settings.ReverieSettings;
import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.world.phys.Vec3;

/**
 * Owns the detached camera: smooth freecam and camera-path playback. The camera mixin calls
 * {@link #update()} once per rendered frame; all motion is integrated with real frame time, so it is smooth
 * at any frame rate and independent of the 20 TPS game tick.
 *
 * <p>While active, the real player is frozen (movement cancelled by mixins, velocity zeroed each tick) so the
 * character stays where it was. Everything here runs on the game/render thread.
 */
public final class CameraController {

    public enum Mode { OFF, FREECAM, PLAYBACK }

    private static final double BASE_SPEED = 10.0; // blocks/second at 1.0x
    private static final double SPRINT_FACTOR = 2.5;
    private static final double MOUSE_SENSITIVITY = 0.15; // matches vanilla Entity#turn

    private static volatile Mode mode = Mode.OFF;

    private static Vec3d pos = Vec3d.ZERO;
    private static Vec3d velocity = Vec3d.ZERO;
    private static double yaw;
    private static double pitch;
    private static double targetYaw;
    private static double targetPitch;
    private static double fov = 70.0;
    private static long lastNanos;

    private static CameraType previousPerspective = CameraType.FIRST_PERSON;
    private static boolean previousSmartCull;
    private static boolean startedFromOff;

    private static PathPlayer player;
    private static SubjectTracker tracker;

    private CameraController() {
    }

    // ------------------------------------------------------------------ state queries

    public static Mode mode() {
        return mode;
    }

    public static boolean isActive() {
        return mode != Mode.OFF;
    }

    public static PathPlayer player() {
        return player;
    }

    /** Pose the camera currently has: the detached pose if active, otherwise the player's own view. */
    public static CameraSample currentPose(Minecraft mc) {
        if (isActive()) {
            return new CameraSample(pos, yaw, pitch, fov);
        }
        if (mc.player == null) {
            return null;
        }
        Vec3 eye = mc.player.getEyePosition(1.0F);
        return new CameraSample(new Vec3d(eye.x, eye.y, eye.z), mc.player.getYRot(), mc.player.getXRot(),
                FovBridge.current(mc));
    }

    // ------------------------------------------------------------------ mode changes

    public static void toggleFreecam(Minecraft mc) {
        if (mode == Mode.FREECAM) {
            exit(mc);
        } else {
            enterFreecam(mc);
        }
    }

    public static boolean enterFreecam(Minecraft mc) {
        if (mode == Mode.FREECAM) {
            return true;
        }
        if (mode == Mode.PLAYBACK) {
            // keep the pose the playback reached and take manual control from there
            player = null;
            tracker = null;
            mode = Mode.FREECAM;
            velocity = Vec3d.ZERO;
            targetYaw = yaw;
            targetPitch = pitch;
            return true;
        }
        if (!begin(mc)) {
            return false;
        }
        mode = Mode.FREECAM;
        startedFromOff = true;
        return true;
    }

    /** Starts previewing a camera path. Returns false (with no state change) if it cannot play. */
    public static boolean startPlayback(Minecraft mc, CameraPath path) {
        PathPlayer candidate = new PathPlayer(path);
        if (!candidate.canPlay()) {
            return false;
        }
        boolean wasOff = mode == Mode.OFF;
        if (wasOff && !begin(mc)) {
            return false;
        }
        player = candidate;
        tracker = new SubjectTracker(6.0);
        velocity = Vec3d.ZERO;
        mode = Mode.PLAYBACK;
        if (wasOff) {
            startedFromOff = true;
        }
        lastNanos = System.nanoTime();
        player.play();
        CameraSample first = player.sample();
        if (first != null) {
            setPose(first);
        }
        return true;
    }

    public static void stopPlayback(Minecraft mc) {
        if (mode != Mode.PLAYBACK) {
            return;
        }
        player = null;
        tracker = null;
        if (startedFromOff) {
            exit(mc);
        } else {
            mode = Mode.FREECAM;
            targetYaw = yaw;
            targetPitch = pitch;
        }
    }

    /** Leaves any detached mode and restores the player's normal view and settings. */
    public static void exit(Minecraft mc) {
        if (mode == Mode.OFF) {
            return;
        }
        mode = Mode.OFF;
        player = null;
        tracker = null;
        velocity = Vec3d.ZERO;
        if (mc != null && mc.options != null) {
            mc.options.setCameraType(previousPerspective);
            mc.smartCull = previousSmartCull;
            FovBridge.restore(mc);
        }
    }

    private static boolean begin(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            return false;
        }
        Vec3 eye = mc.player.getEyePosition(1.0F);
        pos = new Vec3d(eye.x, eye.y, eye.z);
        yaw = mc.player.getYRot();
        pitch = mc.player.getXRot();
        targetYaw = yaw;
        targetPitch = pitch;
        velocity = Vec3d.ZERO;
        previousPerspective = mc.options.getCameraType();
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        previousSmartCull = mc.smartCull;
        mc.smartCull = false; // the camera can leave the player's chunk; culling would hide terrain
        FovBridge.capture(mc);
        fov = FovBridge.current(mc);
        lastNanos = System.nanoTime();
        startedFromOff = false;
        return true;
    }

    private static void setPose(CameraSample s) {
        pos = s.pos();
        yaw = s.yaw();
        pitch = s.pitch();
        fov = s.fov();
    }

    // ------------------------------------------------------------------ input

    /** Mouse look while detached (called from the Entity#turn mixin with raw cursor deltas). */
    public static void applyMouseDelta(double dx, double dy) {
        if (mode != Mode.FREECAM) {
            return; // playback ignores the mouse
        }
        targetYaw += dx * MOUSE_SENSITIVITY;
        targetPitch = MathUtil.clamp(targetPitch + dy * MOUSE_SENSITIVITY, -90.0, 90.0);
    }

    /** Mouse wheel speed control while in freecam. */
    public static void adjustSpeed(double wheel) {
        ReverieSettings s = ReverieRuntime.get().settings();
        s.freecamSpeed = MathUtil.clamp(s.freecamSpeed * Math.pow(1.12, wheel), 0.1, 8.0);
        ReverieRuntime.get().settingsChanged();
    }

    // ------------------------------------------------------------------ per-frame + per-tick

    /**
     * Advances the camera by real elapsed time and returns the pose to render, or null when inactive.
     * Called from the camera mixin once per frame.
     */
    public static CameraSample update() {
        if (mode == Mode.OFF) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        long now = System.nanoTime();
        double dt = MathUtil.clamp((now - lastNanos) / 1.0e9, 0.0, 0.1);
        lastNanos = now;

        if (mode == Mode.FREECAM) {
            updateFreecam(mc, dt);
        } else {
            updatePlayback(mc, dt);
        }
        if (mode != Mode.OFF) {
            FovBridge.apply(mc, fov);
            return new CameraSample(pos, yaw, pitch, fov);
        }
        return null;
    }

    private static void updateFreecam(Minecraft mc, double dt) {
        ReverieSettings s = ReverieRuntime.get().settings();
        double forward = 0;
        double strafe = 0;
        double vertical = 0;
        boolean sprint = false;
        if (mc.gui.screen() == null) { // GUI open -> keys do not fly the camera
            Options o = mc.options;
            forward = (o.keyUp.isDown() ? 1 : 0) - (o.keyDown.isDown() ? 1 : 0);
            strafe = (o.keyLeft.isDown() ? 1 : 0) - (o.keyRight.isDown() ? 1 : 0);
            vertical = (o.keyJump.isDown() ? 1 : 0) - (o.keyShift.isDown() ? 1 : 0);
            sprint = o.keySprint.isDown();
        }

        double smoothing = s.freecamSmoothing;
        // exponential approach rates (1/s): snappy (40) ... floaty (4)
        double accelRate = smoothing <= 0.001 ? 0.0 : MathUtil.lerp(40.0, 4.0, smoothing);
        double lookRate = smoothing <= 0.001 ? 0.0 : MathUtil.lerp(60.0, 7.0, smoothing);

        Vec3d look = Vec3d.fromRotation(yaw, pitch);
        double yawRad = Math.toRadians(yaw);
        Vec3d left = new Vec3d(Math.cos(yawRad), 0.0, Math.sin(yawRad));
        Vec3d move = look.scale(forward).add(left.scale(strafe)).add(0.0, vertical, 0.0);
        if (move.length() > 1.0) {
            move = move.normalize();
        }
        double speed = BASE_SPEED * s.freecamSpeed * (sprint ? SPRINT_FACTOR : 1.0);
        Vec3d targetVelocity = move.scale(speed);
        velocity = new Vec3d(
                MathUtil.approachExp(velocity.x(), targetVelocity.x(), accelRate, dt),
                MathUtil.approachExp(velocity.y(), targetVelocity.y(), accelRate, dt),
                MathUtil.approachExp(velocity.z(), targetVelocity.z(), accelRate, dt));
        pos = pos.add(velocity.scale(dt));

        yaw += MathUtil.approachExp(0.0, targetYaw - yaw, lookRate, dt);
        pitch = MathUtil.clamp(MathUtil.approachExp(pitch, targetPitch, lookRate, dt), -90.0, 90.0);
    }

    private static void updatePlayback(Minecraft mc, double dt) {
        if (player == null) {
            exit(mc);
            return;
        }
        player.advance(dt);
        CameraSample base = player.sample();
        if (base != null) {
            CameraPath.Subject subject = player.path().subject();
            Vec3d live = subject == null ? null : PlayerLookup.positionOf(mc, subject.playerUuid());
            setPose(tracker.apply(subject, base, live, dt));
        }
        if (!player.isPlaying()) {
            ReverieRuntime.get().toast("Preview finished");
            stopPlayback(mc);
        }
    }

    /** Per game tick: freeze the real player and bail out cleanly if the world went away. */
    public static void tick(Minecraft mc) {
        if (mode == Mode.OFF) {
            return;
        }
        if (mc.player == null || mc.level == null) {
            // disconnected: drop state; options belong to a world that no longer exists
            mode = Mode.OFF;
            player = null;
            tracker = null;
            velocity = Vec3d.ZERO;
            if (mc.options != null) {
                mc.options.setCameraType(previousPerspective);
                mc.smartCull = previousSmartCull;
            }
            FovBridge.restore(mc);
            return;
        }
        mc.player.setDeltaMovement(Vec3.ZERO);
    }
}
