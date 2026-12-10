/*
 * FDPClient Hacked Client
 * Forge runtime attachment by opZywl | https://lucas-lima.xyz
 */
package net.ccbluex.liquidbounce.injection.bootstrap;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;

/** Defines synthetic late-attach helpers on Forge's LaunchClassLoader. */
public final class ForgeLaunchClassLoader {
    private ForgeLaunchClassLoader() { }

    public static void registerBytes(ClassLoader loader, String binaryName, byte[] bytes) {
        if (!Boolean.getBoolean("fdpclient.forge.late")) return;
        define(loader, binaryName, bytes);
    }

    /** findClass never reads resourceCache; a missing class NPEs inside LaunchClassLoader. */
    public static Class<?> define(ClassLoader loader, String binaryName, byte[] bytes) {
        if (loader == null || binaryName == null || bytes == null || bytes.length == 0) {
            throw new IllegalStateException("Missing Forge helper bytes for " + binaryName);
        }
        try {
            Class<?> launchType = Class.forName("net.minecraft.launchwrapper.LaunchClassLoader", false, loader.getClass().getClassLoader());
            if (!launchType.isInstance(loader)) return defineReflect(loader, binaryName, bytes);
            forget(launchType, loader, "invalidClasses", binaryName);
            forget(launchType, loader, "negativeResourceCache", binaryName);
            Field resourceCache = launchType.getDeclaredField("resourceCache");
            resourceCache.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, byte[]> cache = (Map<String, byte[]>) resourceCache.get(loader);
            cache.put(binaryName, bytes.clone());
            Class<?> defined = defineReflect(loader, binaryName, bytes);
            Field cachedClasses = launchType.getDeclaredField("cachedClasses");
            cachedClasses.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Class<?>> classes = (Map<String, Class<?>>) cachedClasses.get(loader);
            classes.put(binaryName, defined);
            forget(launchType, loader, "invalidClasses", binaryName);
            return defined;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot register Forge helper class " + binaryName, failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static void forget(Class<?> launchType, ClassLoader loader, String fieldName, String binaryName) throws ReflectiveOperationException {
        Field field = launchType.getDeclaredField(fieldName);
        field.setAccessible(true);
        ((Set<String>) field.get(loader)).remove(binaryName);
    }

    private static Class<?> defineReflect(ClassLoader loader, String binaryName, byte[] bytes) throws ReflectiveOperationException {
        Method define = ClassLoader.class.getDeclaredMethod("defineClass", String.class, byte[].class, int.class, int.class);
        define.setAccessible(true);
        try {
            return (Class<?>) define.invoke(loader, binaryName, bytes, 0, bytes.length);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof LinkageError) {
                try {
                    return Class.forName(binaryName, false, loader);
                } catch (ClassNotFoundException missing) {
                    if (cause instanceof Error) throw (Error) cause;
                }
            }
            if (cause instanceof Error) throw (Error) cause;
            throw failure;
        }
    }
}
