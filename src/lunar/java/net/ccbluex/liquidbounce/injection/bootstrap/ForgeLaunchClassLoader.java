/*
 * FDPClient Hacked Client
 * Forge runtime attachment by opZywl | https://lucas-lima.xyz
 */
package net.ccbluex.liquidbounce.injection.bootstrap;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;

/** Registers synthetic late-attach helpers where LaunchClassLoader can load them. */
public final class ForgeLaunchClassLoader {
    private ForgeLaunchClassLoader() { }

    public static void registerBytes(ClassLoader loader, String binaryName, byte[] bytes) {
        if (!Boolean.getBoolean("fdpclient.forge.late") || loader == null || bytes == null || bytes.length == 0) return;
        try {
            Class<?> launchType = Class.forName("net.minecraft.launchwrapper.LaunchClassLoader", false, loader.getClass().getClassLoader());
            if (!launchType.isInstance(loader)) {
                defineReflect(loader, binaryName, bytes);
                return;
            }
            Field resourceCache = launchType.getDeclaredField("resourceCache");
            resourceCache.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, byte[]> cache = (Map<String, byte[]>) resourceCache.get(loader);
            cache.put(binaryName, bytes.clone());
            Field negative = launchType.getDeclaredField("negativeResourceCache");
            negative.setAccessible(true);
            @SuppressWarnings("unchecked")
            Set<String> negativeCache = (Set<String>) negative.get(loader);
            negativeCache.remove(binaryName);
            Field invalid = launchType.getDeclaredField("invalidClasses");
            invalid.setAccessible(true);
            @SuppressWarnings("unchecked")
            Set<String> invalidClasses = (Set<String>) invalid.get(loader);
            invalidClasses.remove(binaryName);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot register Forge helper class " + binaryName, failure);
        }
    }

    private static void defineReflect(ClassLoader loader, String binaryName, byte[] bytes) throws ReflectiveOperationException {
        Method define = ClassLoader.class.getDeclaredMethod("defineClass", String.class, byte[].class, int.class, int.class);
        define.setAccessible(true);
        define.invoke(loader, binaryName, bytes, 0, bytes.length);
    }
}