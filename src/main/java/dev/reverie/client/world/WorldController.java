package dev.reverie.client.world;

import dev.reverie.client.compat.ClockBridge;
import dev.reverie.core.world.WeatherMode;
import dev.reverie.core.world.WorldOverride;
import net.minecraft.client.Minecraft;

/**
 * Applies the cinematographer's client-side time-of-day and weather choice.
 *
 * <ul>
 *   <li><b>Time</b>: every client tick the level's default clock is forced to the chosen time of day (same
 *       day number, so the moon phase is kept). Server time packets are simply overwritten again before the
 *       next frame. Switching the override off resumes the clock at where natural time would be now.</li>
 *   <li><b>Weather</b>: {@code LevelMixin} makes rain/thunder strength read as the chosen mode on the client
 *       only. Real weather and gameplay checks are not touched.</li>
 * </ul>
 */
public final class WorldController {

    private static volatile WeatherMode weather = WeatherMode.REAL;
    private static volatile boolean weatherHookFired;

    private static WorldOverride desired = new WorldOverride();
    private static boolean timeActive;
    private static Object lastLevel;
    private static long baseDay;
    private static long clockAtStart;
    private static long gameTimeAtStart;

    private WorldController() {
    }

    /** Current weather mode; read from the render thread by {@code LevelMixin}. */
    public static WeatherMode weather() {
        return weather;
    }

    /** Called by the weather mixin so the GUI can warn if the hook never ran. */
    public static void noteWeatherHookFired() {
        weatherHookFired = true;
    }

    public static boolean weatherHookWorking() {
        return weather == WeatherMode.REAL || weatherHookFired;
    }

    public static boolean timeAvailable() {
        return ClockBridge.isAvailable();
    }

    public static String timeProblem() {
        return ClockBridge.failureReason();
    }

    /** Sets what should be shown. Takes effect on the next tick (weather: immediately). */
    public static void apply(WorldOverride w) {
        desired = w.copy();
        weather = desired.weather();
    }

    public static boolean isTimeOverrideActive() {
        return timeActive;
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null) {
            timeActive = false;
            lastLevel = null;
            return;
        }
        if (mc.level != lastLevel) {
            lastLevel = mc.level;
            timeActive = false; // new world/dimension: capture its clock afresh
        }

        if (desired.timeEnabled()) {
            if (!timeActive) {
                clockAtStart = ClockBridge.readTicks(mc);
                if (clockAtStart < 0) {
                    return; // no usable clock in this dimension (or API unavailable)
                }
                baseDay = Math.floorDiv(clockAtStart, (long) WorldOverride.TICKS_PER_DAY);
                gameTimeAtStart = ClockBridge.gameTime(mc);
                timeActive = true;
            }
            long target = baseDay * WorldOverride.TICKS_PER_DAY + desired.timeTicks();
            if (!ClockBridge.set(mc, target, 0.0f)) {
                timeActive = false;
            }
        } else if (timeActive) {
            long elapsed = Math.max(0L, ClockBridge.gameTime(mc) - gameTimeAtStart);
            ClockBridge.set(mc, clockAtStart + elapsed, 1.0f);
            timeActive = false;
        }
    }

    /** Hands the clock back and clears weather (used on shutdown / disconnect). */
    public static void release(Minecraft mc) {
        WorldOverride off = desired.copy();
        off.setTimeEnabled(false);
        off.setWeather(WeatherMode.REAL);
        apply(off);
        if (mc.level != null) {
            tick(mc);
        }
    }
}
