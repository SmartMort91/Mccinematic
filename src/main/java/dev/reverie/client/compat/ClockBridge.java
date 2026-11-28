package dev.reverie.client.compat;

import net.minecraft.client.Minecraft;

import java.util.Map;
import java.util.Optional;

/**
 * Reads and overrides the client's world clock (time of day).
 *
 * <p>Minecraft 26.x replaced the old day-time counter with world clocks. The calls below mirror a working,
 * compiled 26.x client time changer (Meteor Client's TimeChanger):
 * {@code level.dimensionType().defaultClock()}, {@code level.clockManager().handleUpdates(gameTime,
 * Map.of(clock, new ClockNetworkState(totalTicks, partialTick, rate)))} then
 * {@code level.environmentAttributes().invalidateTickCache()}. Names were verified against that mod's source
 * but not against the 26.2 jar, so they are invoked by reflection: if any differ, time control reports itself
 * unavailable and the rest of the mod is unaffected.
 *
 * <p>The override is client-side only; the server's clock and other players are untouched.
 */
public final class ClockBridge {

    private static final System.Logger LOG = System.getLogger("reverie.clock");
    private static final String STATE_CLASS = "net.minecraft.world.clock.ClockNetworkState";
    private static boolean failed;
    private static String failure = "";

    private ClockBridge() {
    }

    public static boolean isAvailable() {
        return !failed;
    }

    public static String failureReason() {
        return failure;
    }

    /** Current default-clock ticks of the level, or -1 if unavailable (e.g. a dimension without a clock). */
    public static long readTicks(Minecraft mc) {
        if (failed || mc.level == null) {
            return -1L;
        }
        try {
            Object v = Reflect.invoke(mc.level, "getDefaultClockTime");
            return v instanceof Number n ? n.longValue() : -1L;
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return -1L;
        }
    }

    /**
     * Forces the default clock to {@code totalTicks} running at {@code rate} (0 = frozen, 1 = normal).
     *
     * @return false if this dimension has no default clock or the API is unavailable
     */
    public static boolean set(Minecraft mc, long totalTicks, float rate) {
        if (failed || mc.level == null) {
            return false;
        }
        try {
            Object level = mc.level;
            Object dimension = Reflect.invoke(level, "dimensionType");
            Object clockOpt = Reflect.invoke(dimension, "defaultClock");
            if (!(clockOpt instanceof Optional<?> opt) || opt.isEmpty()) {
                return false; // e.g. the Nether/End have no day-night clock
            }
            Class<?> stateClass = Class.forName(STATE_CLASS, true, level.getClass().getClassLoader());
            Object state = stateClass.getConstructor(long.class, float.class, float.class)
                    .newInstance(totalTicks, 0.0f, rate);
            Object gameTime = Reflect.invoke(level, "getGameTime");
            Object manager = Reflect.invoke(level, "clockManager");
            Reflect.invoke(manager, "handleUpdates", gameTime, Map.of(opt.get(), state));
            Object env = Reflect.invoke(level, "environmentAttributes");
            Reflect.invoke(env, "invalidateTickCache");
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return false;
        }
    }

    public static long gameTime(Minecraft mc) {
        try {
            Object v = Reflect.invoke(mc.level, "getGameTime");
            return v instanceof Number n ? n.longValue() : 0L;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0L;
        }
    }

    private static void fail(Exception e) {
        failed = true;
        failure = e.getClass().getSimpleName() + ": " + e.getMessage();
        LOG.log(System.Logger.Level.WARNING, "Time-of-day control unavailable on this Minecraft build", e);
    }
}
