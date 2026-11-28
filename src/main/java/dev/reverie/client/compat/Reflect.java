package dev.reverie.client.compat;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Tiny reflection helper for the few Minecraft calls whose 26.2 signatures could not be verified against the
 * real jar. Calling these by name keeps the mod compiling even if a name is wrong; the feature then reports
 * itself unavailable instead of breaking the build. Minecraft 26.x is unobfuscated, so names are stable at
 * runtime.
 */
final class Reflect {

    private Reflect() {
    }

    /** Invokes a public method by name and argument count/types. Throws if nothing matches. */
    static Object invoke(Object target, String name, Object... args) throws ReflectiveOperationException {
        Class<?> type = target.getClass();
        for (Method m : type.getMethods()) {
            if (m.getName().equals(name) && !Modifier.isStatic(m.getModifiers()) && matches(m.getParameterTypes(), args)) {
                return m.invoke(target, args);
            }
        }
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name) && !Modifier.isStatic(m.getModifiers()) && matches(m.getParameterTypes(), args)) {
                    m.setAccessible(true);
                    return m.invoke(target, args);
                }
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + name + "/" + args.length);
    }

    private static boolean matches(Class<?>[] params, Object[] args) {
        if (params.length != args.length) {
            return false;
        }
        for (int i = 0; i < params.length; i++) {
            if (args[i] == null) {
                if (params[i].isPrimitive()) {
                    return false;
                }
                continue;
            }
            if (!box(params[i]).isInstance(args[i])) {
                return false;
            }
        }
        return true;
    }

    private static Class<?> box(Class<?> c) {
        if (!c.isPrimitive()) {
            return c;
        }
        if (c == int.class) {
            return Integer.class;
        }
        if (c == long.class) {
            return Long.class;
        }
        if (c == float.class) {
            return Float.class;
        }
        if (c == double.class) {
            return Double.class;
        }
        if (c == boolean.class) {
            return Boolean.class;
        }
        if (c == short.class) {
            return Short.class;
        }
        if (c == byte.class) {
            return Byte.class;
        }
        return Character.class;
    }
}
