package dev.reverie.core.camera;

import dev.reverie.core.util.Json;
import dev.reverie.core.util.MathUtil;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Per-style generator parameters. Movement speed is expressed through {@link #duration} (a longer shot
 * covers the same move more slowly); framing is expressed through distance/height/lookHeight.
 */
public final class ShotSettings {

    public static final double MIN_DISTANCE = 2.0;
    public static final double MAX_DISTANCE = 120.0;
    public static final double MIN_HEIGHT = -10.0;
    public static final double MAX_HEIGHT = 120.0;
    public static final double MIN_FOV = 20.0;
    public static final double MAX_FOV = 110.0;
    public static final double MIN_DURATION = 1.0;
    public static final double MAX_DURATION = 60.0;
    public static final double MIN_SWEEP = -360.0;
    public static final double MAX_SWEEP = 360.0;

    /** Horizontal camera-to-subject distance in blocks. */
    public double distance = 8.0;
    /** Camera height above the focus point in blocks. */
    public double height = 2.0;
    public double fov = 70.0;
    /** Shot length in seconds. */
    public double duration = 8.0;
    public Easing easing = Easing.EASE_IN_OUT;
    /** Rotation amount in degrees (orbit arc, pan sweep, overhead spin). Negative reverses direction. */
    public double sweepDegrees = 0.0;
    /** Height above a tracked player's position that the camera frames. */
    public double lookHeight = 1.0;
    /** If the subject is a player: keep tracking them live during playback instead of baking a static shot. */
    public boolean trackLive = true;

    public ShotSettings copy() {
        ShotSettings s = new ShotSettings();
        s.distance = distance;
        s.height = height;
        s.fov = fov;
        s.duration = duration;
        s.easing = easing;
        s.sweepDegrees = sweepDegrees;
        s.lookHeight = lookHeight;
        s.trackLive = trackLive;
        return s;
    }

    public ShotSettings clamped() {
        distance = MathUtil.clamp(distance, MIN_DISTANCE, MAX_DISTANCE);
        height = MathUtil.clamp(height, MIN_HEIGHT, MAX_HEIGHT);
        fov = MathUtil.clamp(fov, MIN_FOV, MAX_FOV);
        duration = MathUtil.clamp(duration, MIN_DURATION, MAX_DURATION);
        sweepDegrees = MathUtil.clamp(sweepDegrees, MIN_SWEEP, MAX_SWEEP);
        lookHeight = MathUtil.clamp(lookHeight, 0.0, 4.0);
        return this;
    }

    public static ShotSettings defaultsFor(ShotStyle style) {
        ShotSettings s = new ShotSettings();
        switch (style) {
            case ORBIT -> {
                s.distance = 8.0;
                s.height = 2.0;
                s.duration = 12.0;
                s.sweepDegrees = 180.0;
                s.easing = Easing.SINE_IN_OUT;
            }
            case DOLLY -> {
                s.distance = 12.0;
                s.height = 1.5;
                s.duration = 7.0;
                s.easing = Easing.EASE_IN_OUT;
            }
            case CRANE -> {
                s.distance = 10.0;
                s.height = 14.0;
                s.duration = 9.0;
                s.sweepDegrees = 25.0;
                s.easing = Easing.EASE_IN_OUT;
            }
            case SLOW_ZOOM -> {
                s.distance = 14.0;
                s.height = 1.5;
                s.fov = 70.0;
                s.duration = 10.0;
                s.easing = Easing.LINEAR;
            }
            case CINEMATIC_PAN -> {
                s.duration = 10.0;
                s.sweepDegrees = 70.0;
                s.easing = Easing.SINE_IN_OUT;
            }
            case FLYOVER -> {
                s.distance = 40.0;
                s.height = 22.0;
                s.duration = 9.0;
                s.easing = Easing.EASE_IN_OUT;
            }
            case OVERHEAD -> {
                s.distance = 6.0;
                s.height = 26.0;
                s.duration = 10.0;
                s.sweepDegrees = 60.0;
                s.easing = Easing.SINE_IN_OUT;
            }
            case AERIAL_REVEAL -> {
                s.distance = 14.0;
                s.height = 10.0;
                s.duration = 9.0;
                s.sweepDegrees = 40.0;
                s.easing = Easing.EASE_OUT;
            }
            case LANDSCAPE_ESTABLISHING -> {
                s.distance = 38.0;
                s.height = 20.0;
                s.fov = 75.0;
                s.duration = 9.0;
                s.sweepDegrees = 20.0;
                s.easing = Easing.EASE_IN_OUT;
            }
            case PLAYER_TRACKING -> {
                s.distance = 5.0;
                s.height = 1.6;
                s.duration = 8.0;
                s.easing = Easing.LINEAR;
            }
            case FOREGROUND_PARALLAX -> {
                s.distance = 14.0;
                s.height = 2.5;
                s.fov = 62.0;
                s.duration = 8.0;
                s.easing = Easing.SINE_IN_OUT;
            }
            case SILHOUETTE -> {
                s.distance = 16.0;
                s.height = -0.5;
                s.fov = 55.0;
                s.duration = 8.0;
                s.easing = Easing.EASE_IN_OUT;
            }
            case CLOSE -> {
                s.distance = 4.0;
                s.height = 1.4;
                s.fov = 60.0;
                s.duration = 7.0;
                s.sweepDegrees = 50.0;
                s.easing = Easing.SINE_IN_OUT;
            }
            case GROUP -> {
                s.distance = 18.0;
                s.height = 5.0;
                s.duration = 10.0;
                s.sweepDegrees = 90.0;
                s.easing = Easing.SINE_IN_OUT;
            }
            case BUILDING_SHOWCASE -> {
                s.distance = 28.0;
                s.height = 12.0;
                s.duration = 12.0;
                s.sweepDegrees = 140.0;
                s.easing = Easing.SINE_IN_OUT;
            }
            default -> {
                // styles without a generator keep the neutral defaults
            }
        }
        return s.clamped();
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("distance", distance);
        m.put("height", height);
        m.put("fov", fov);
        m.put("duration", duration);
        m.put("easing", easing.id());
        m.put("sweepDegrees", sweepDegrees);
        m.put("lookHeight", lookHeight);
        m.put("trackLive", trackLive);
        return m;
    }

    public static ShotSettings fromJson(Map<String, Object> m, ShotStyle style) {
        ShotSettings d = defaultsFor(style);
        if (m == null) {
            return d;
        }
        d.distance = Json.num(m, "distance", d.distance);
        d.height = Json.num(m, "height", d.height);
        d.fov = Json.num(m, "fov", d.fov);
        d.duration = Json.num(m, "duration", d.duration);
        d.easing = Easing.fromId(Json.str(m, "easing", null), d.easing);
        d.sweepDegrees = Json.num(m, "sweepDegrees", d.sweepDegrees);
        d.lookHeight = Json.num(m, "lookHeight", d.lookHeight);
        d.trackLive = Json.bool(m, "trackLive", d.trackLive);
        return d.clamped();
    }
}
