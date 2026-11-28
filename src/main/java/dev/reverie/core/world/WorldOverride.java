package dev.reverie.core.world;

import dev.reverie.core.util.Json;
import dev.reverie.core.util.MathUtil;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The cinematographer's client-side time-of-day and weather choice. Purely visual: it changes what this
 * client renders, never the server or other players. Stored per project.
 *
 * <p>Time is in Minecraft day ticks: 0 = 06:00 (sunrise), 6000 = noon, 12000 = 18:00 (sunset),
 * 18000 = midnight.
 */
public final class WorldOverride {

    public static final int TICKS_PER_DAY = 24000;

    /** One-click time presets shown as buttons next to the slider. */
    public enum TimePreset {
        SUNRISE("Sunrise", 0),
        NOON("Noon", 6000),
        SUNSET("Sunset", 12000),
        MIDNIGHT("Midnight", 18000);

        private final String label;
        private final int ticks;

        TimePreset(String label, int ticks) {
            this.label = label;
            this.ticks = ticks;
        }

        public String label() {
            return label;
        }

        public int ticks() {
            return ticks;
        }
    }

    private boolean timeEnabled;
    private int timeTicks = 6000;
    private WeatherMode weather = WeatherMode.REAL;

    public boolean timeEnabled() {
        return timeEnabled;
    }

    public void setTimeEnabled(boolean enabled) {
        this.timeEnabled = enabled;
    }

    /** Time of day in ticks, always within [0, 24000). */
    public int timeTicks() {
        return timeTicks;
    }

    public void setTimeTicks(int ticks) {
        this.timeTicks = Math.floorMod(ticks, TICKS_PER_DAY);
    }

    public WeatherMode weather() {
        return weather;
    }

    public void setWeather(WeatherMode weather) {
        this.weather = weather == null ? WeatherMode.REAL : weather;
    }

    public WorldOverride copy() {
        WorldOverride c = new WorldOverride();
        c.timeEnabled = timeEnabled;
        c.timeTicks = timeTicks;
        c.weather = weather;
        return c;
    }

    /** Wall-clock style label for a day tick, e.g. 0 -> "06:00", 6000 -> "12:00", 18000 -> "00:00". */
    public static String clockText(int ticks) {
        int t = Math.floorMod(ticks, TICKS_PER_DAY);
        int hour = (t / 1000 + 6) % 24;
        int minute = (int) ((t % 1000) * 60L / 1000L);
        return String.format("%02d:%02d", hour, minute);
    }

    /** Human description of the lighting at a day tick. */
    public static String phaseName(int ticks) {
        int t = Math.floorMod(ticks, TICKS_PER_DAY);
        if (t >= 23000 || t < 1000) {
            return "Sunrise";
        }
        if (t < 5000) {
            return "Morning";
        }
        if (t < 7000) {
            return "Noon";
        }
        if (t < 11000) {
            return "Afternoon";
        }
        if (t < 13000) {
            return "Sunset";
        }
        if (t < 17000) {
            return "Night";
        }
        if (t < 19000) {
            return "Midnight";
        }
        if (t < 22000) {
            return "Night";
        }
        return "Pre-dawn";
    }

    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("timeEnabled", timeEnabled);
        m.put("timeTicks", timeTicks);
        m.put("weather", weather.id());
        return m;
    }

    public static WorldOverride fromJson(Map<String, Object> m) {
        WorldOverride w = new WorldOverride();
        if (m == null) {
            return w;
        }
        w.timeEnabled = Json.bool(m, "timeEnabled", false);
        w.setTimeTicks(MathUtil.clamp(Json.integer(m, "timeTicks", 6000), 0, TICKS_PER_DAY * 1000));
        w.weather = WeatherMode.fromId(Json.str(m, "weather", null), WeatherMode.REAL);
        return w;
    }
}
