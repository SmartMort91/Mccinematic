package dev.reverie.core.camera;

import dev.reverie.core.util.MathUtil;
import dev.reverie.core.util.Vec3d;

/**
 * Generators that turn a shot style + settings + scene context into a smooth {@link CameraPath}.
 *
 * <p>Geometry convention: a camera at bearing {@code b} faces yaw {@code b} (Minecraft: 0 = +Z) and sits
 * on the opposite side of the focus point, i.e. at {@code focus + (sin b * R, h, -cos b * R)}.
 * These are pure functions of their inputs (no world access); obstacle avoidance arrives with Phase 2's
 * world analysis.
 */
public final class ShotPresets {

    private ShotPresets() {
    }

    public static boolean supports(ShotStyle style) {
        return style.generatable();
    }

    /** @throws IllegalArgumentException if the style has no generator in this phase */
    public static CameraPath generate(ShotStyle style, ShotSettings settings, ShotContext ctx, String pathName) {
        if (!style.generatable()) {
            throw new IllegalArgumentException("No generator for " + style.label() + " yet");
        }
        ShotSettings s = settings.copy().clamped();
        Vec3d focus = ctx.focus();
        double b0 = ctx.viewerYaw();
        CameraPath path = new CameraPath(pathName);
        path.setStyle(style.id());
        path.setEasing(s.easing);
        boolean aimsAtSubject = true;

        switch (style) {
            case ORBIT -> {
                int n = Math.max(8, (int) Math.ceil(Math.abs(s.sweepDegrees) / 30.0) + 1);
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    double b = b0 + s.sweepDegrees * u;
                    addAimed(path, s.duration * u, orbitPos(focus, b, s.distance, s.height), focus, s.fov);
                }
            }
            case DOLLY -> {
                int n = 5;
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    double r = MathUtil.lerp(s.distance, s.distance * 0.4, u);
                    double b = b0 + s.sweepDegrees * u;
                    addAimed(path, s.duration * u, orbitPos(focus, b, r, s.height), focus, s.fov);
                }
            }
            case SLOW_ZOOM -> {
                int n = 4;
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    double r = MathUtil.lerp(s.distance, s.distance * 0.9, u);
                    double fov = MathUtil.lerp(s.fov, s.fov * 0.55, u);
                    addAimed(path, s.duration * u, orbitPos(focus, b0, r, s.height), focus, fov);
                }
            }
            case CRANE -> {
                int n = 8;
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    double h = MathUtil.lerp(0.5, s.height, u);
                    double b = b0 + s.sweepDegrees * u;
                    addAimed(path, s.duration * u, orbitPos(focus, b, s.distance, h), focus, s.fov);
                }
            }
            case AERIAL_REVEAL -> {
                int n = 8;
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    double r = MathUtil.lerp(s.distance * 2.4, s.distance * 0.85, u);
                    double h = MathUtil.lerp(s.height * 2.5, s.height * 0.7, u);
                    double b = b0 + s.sweepDegrees * u;
                    addAimed(path, s.duration * u, orbitPos(focus, b, r, h), focus, s.fov);
                }
            }
            case CINEMATIC_PAN -> {
                aimsAtSubject = false;
                double pitch = Math.abs(ctx.viewerPitch()) > 30.0 ? 5.0 : ctx.viewerPitch();
                int n = 5;
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    double yaw = b0 - s.sweepDegrees / 2.0 + s.sweepDegrees * u;
                    path.addKeyframe(new Keyframe(s.duration * u, ctx.viewerPos(), yaw, pitch, s.fov));
                }
            }
            case FLYOVER -> {
                aimsAtSubject = false;
                Vec3d dir = Vec3d.fromRotation(b0, 0.0);
                Vec3d start = focus.sub(dir.scale(s.distance)).add(0.0, s.height, 0.0);
                Vec3d end = focus.add(dir.scale(s.distance)).add(0.0, s.height * 0.8, 0.0);
                int n = 6;
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    path.addKeyframe(new Keyframe(s.duration * u, start.lerp(end, u), b0,
                            MathUtil.lerp(35.0, 15.0, u), s.fov));
                }
            }
            case OVERHEAD -> {
                aimsAtSubject = false;
                double h0 = Math.max(8.0, s.height);
                int n = 5;
                for (int i = 0; i <= n; i++) {
                    double u = (double) i / n;
                    Vec3d p = focus.add(0.0, MathUtil.lerp(h0, h0 * 0.7, u), 0.0)
                            .add(Vec3d.fromRotation(b0, 0.0).scale(-s.distance * 0.2));
                    path.addKeyframe(new Keyframe(s.duration * u, p, b0 + s.sweepDegrees * u, 85.0, s.fov));
                }
            }
            default -> throw new IllegalStateException("Unhandled generatable style " + style);
        }

        if (ctx.hasPlayer()) {
            path.setSubject(new CameraPath.Subject(ctx.playerUuid(), ctx.playerName(), ctx.subjectOrigin(),
                    ctx.lookHeight(), s.trackLive, s.trackLive && aimsAtSubject));
        }
        return path;
    }

    private static Vec3d orbitPos(Vec3d focus, double bearingDeg, double radius, double height) {
        double b = Math.toRadians(bearingDeg);
        return focus.add(Math.sin(b) * radius, height, -Math.cos(b) * radius);
    }

    private static void addAimed(CameraPath path, double time, Vec3d pos, Vec3d target, double fov) {
        path.addKeyframe(new Keyframe(time, pos, MathUtil.yawTo(pos, target), MathUtil.pitchTo(pos, target), fov));
    }
}
