package dev.reverie.client.compat;

import net.minecraft.client.Minecraft;

/**
 * Applies a camera field of view by temporarily setting the player's FOV option (restored when the camera
 * mode ends). ASSUMED API: {@code Options.fov()} returning an {@code OptionInstance<Integer>} - accessed by
 * reflection, so a wrong guess disables FOV animation instead of breaking the build. Vanilla FOV is an
 * integer, so animated FOV moves in 1 degree steps (a render-level hook that allows smooth FOV is planned
 * once its target is verified).
 */
public final class FovBridge {

    private static final System.Logger LOG = System.getLogger("reverie.fov");
    private static boolean failed;
    private static Integer original;
    private static int lastApplied = Integer.MIN_VALUE;

    private FovBridge() {
    }

    public static boolean isAvailable() {
        return !failed;
    }

    /** Remembers the user's FOV so it can be restored. Call when a camera mode begins. */
    public static void capture(Minecraft mc) {
        original = null;
        lastApplied = Integer.MIN_VALUE;
        Object v = read(mc);
        if (v instanceof Integer i) {
            original = i;
        }
    }

    public static double current(Minecraft mc) {
        return original != null ? original : (read(mc) instanceof Integer i ? i : 70);
    }

    public static void apply(Minecraft mc, double fov) {
        if (failed || original == null) {
            return;
        }
        int value = (int) Math.round(Math.max(30.0, Math.min(110.0, fov)));
        if (value == lastApplied) {
            return;
        }
        try {
            Object option = Reflect.invoke(mc.options, "fov");
            Reflect.invoke(option, "set", value);
            lastApplied = value;
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
        }
    }

    /** Puts the user's own FOV back. Call when a camera mode ends. */
    public static void restore(Minecraft mc) {
        if (original != null && !failed && lastApplied != Integer.MIN_VALUE) {
            try {
                Object option = Reflect.invoke(mc.options, "fov");
                Reflect.invoke(option, "set", original);
            } catch (ReflectiveOperationException | RuntimeException e) {
                fail(e);
            }
        }
        original = null;
        lastApplied = Integer.MIN_VALUE;
    }

    private static Object read(Minecraft mc) {
        if (failed) {
            return null;
        }
        try {
            Object option = Reflect.invoke(mc.options, "fov");
            return Reflect.invoke(option, "get");
        } catch (ReflectiveOperationException | RuntimeException e) {
            fail(e);
            return null;
        }
    }

    private static void fail(Exception e) {
        failed = true;
        LOG.log(System.Logger.Level.WARNING, "FOV control unavailable on this Minecraft build: " + e);
    }
}
