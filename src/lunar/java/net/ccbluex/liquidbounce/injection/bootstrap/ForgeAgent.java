/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft.
 * https://github.com/SkidderMC/FDPClient/
 * Forge runtime attachment by opZywl
 * Reference: https://lucas-lima.xyz
 */
package net.ccbluex.liquidbounce.injection.bootstrap;

import java.io.*;
import java.lang.instrument.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.jar.*;

/**
 * Attaches FDP to an already running Forge 1.8.9 game.
 * Lunar Client keeps {@link LunarAgent}; this class is never its agent entry.
 */
public final class ForgeAgent implements ClassFileTransformer {
    private static final String GET_MINECRAFT = "func_71410_x";
    private static final String SCHEDULE = "func_152344_a";
    private static final String RESOURCE_PACKS = "field_110449_ao";
    private static final String CURRENT_SCREEN = "field_71462_r";
    private static final String DISPLAY_SCREEN = "func_147108_a";
    private static volatile ForgeAgent active;
    private static volatile String nativeFailure;
    private final Instrumentation instrumentation;
    private final File payload;
    private volatile ClassLoader game;
    private volatile Throwable failure;
    private volatile boolean lateCancelled;
    private Method lateMinecraft;
    private Method latePayload;

    private ForgeAgent(Instrumentation instrumentation, File payload) {
        this.instrumentation = instrumentation;
        this.payload = payload;
    }

    public static void premain(String argument, Instrumentation instrumentation) throws Exception {
        agentmain(argument, instrumentation);
    }

    public static void agentmain(String argument, Instrumentation instrumentation) throws Exception {
        try {
            boolean lunar = false;
            ClassLoader loadedGame = null;
            for (Class<?> loaded : instrumentation.getAllLoadedClasses()) {
                String name = loaded.getName();
                if (name.startsWith("com.moonsworth.lunar.genesis.")) lunar = true;
                if (name.equals("net.minecraft.client.Minecraft")) loadedGame = loaded.getClassLoader();
            }
            if (lunar) throw new IllegalStateException("The Forge loader does not attach to Lunar Client. Use FDPClient Inject.");
            if (loadedGame == null) throw new IllegalStateException("Open Forge to the main menu, then inject again.");
            try {
                Class.forName("net.minecraft.client.Minecraft", false, loadedGame).getDeclaredMethod(GET_MINECRAFT);
            } catch (NoSuchMethodException notch) {
                throw new IllegalStateException("This game is not Forge 1.8.9. Vanilla uses different names and needs its own loader.");
            }
            install(argument, instrumentation, loadedGame);
        } catch (Throwable failure) {
            Throwable cause = unwrap(failure);
            nativeFailure = cause.toString();
            if (cause instanceof Exception) throw (Exception) cause;
            throw new IllegalStateException("FDPClient Forge attachment failed", cause);
        }
    }

    public static String nativeStatus() {
        if (nativeFailure != null) return "error: " + nativeFailure;
        ForgeAgent agent = active;
        if (agent == null) return "error: FDP's Forge agent was not registered";
        if (agent.failure != null) return "error: " + agent.failure;
        if (LateRuntime.active() && (Boolean.getBoolean("fdpclient.ready") || Boolean.getBoolean("fdpclient.forge.ready"))) return "ok";
        return "waiting";
    }

    @SuppressWarnings("unchecked")
    private static synchronized void install(String argument, Instrumentation instrumentation, ClassLoader loader) throws Exception {
        if (active != null || System.getProperties().containsKey("fdpclient.forge.agentRegistered")
            || System.getProperties().containsKey("fdpclient.lunar.agentRegistered")) {
            throw new IllegalStateException("FDPClient is already loaded in this game process.");
        }
        if (!instrumentation.isRedefineClassesSupported() || !instrumentation.isRetransformClassesSupported())
            throw new IllegalStateException("This Java runtime cannot redefine loaded Forge classes.");
        ForgeAgent agent = new ForgeAgent(instrumentation, resolvePayload(argument));
        agent.game = loader;
        active = agent;
        System.setProperty("fdpclient.forge.agentRegistered", "true");
        System.setProperty("fdpclient.lunar.agentRegistered", "true");
        List<ClassDefinition> restore = new ArrayList<ClassDefinition>();
        boolean registered = false;
        boolean redefined = false;
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(4);
        System.getProperties().put("fdpclient.lunar.late.deadline", Long.valueOf(deadline));
        LunarRuntimeDiagnostics diagnostics = LunarRuntimeDiagnostics.start();
        String stage = "capturing loaded Minecraft classes";
        try {
            Map<String, byte[]> originals = agent.captureLoaded(loader);
            if (originals.isEmpty()) throw new IllegalStateException("Forge has no loaded Minecraft classes to patch.");
            stage = "preparing the Forge runtime JAR";
            File runtime = agent.runtimeJar();
            System.setProperty("fdpclient.lunar.runtimeJar", runtime.getAbsolutePath());
            System.setProperty("fdpclient.forge.late", "true");
            System.getProperties().put("fdpclient.lunar.gameLoader", loader);
            Map<String, byte[]> metadata = new ConcurrentHashMap<String, byte[]>();
            for (Map.Entry<String, byte[]> entry : originals.entrySet())
                metadata.put(entry.getKey().replace('/', '.'), entry.getValue());
            System.getProperties().put("fdpclient.lunar.bakedClasses", metadata);
            Class<?> engine = agent.initializeEngine(loader, runtime);
            stage = "preparing runtime mixins";
            Map<String, byte[]> definitions = (Map<String, byte[]>) engine.getMethod("prepareLate", Map.class).invoke(null, originals);
            agent.lateMinecraft = engine.getMethod("transformLate", String.class, byte[].class);
            agent.latePayload = engine.getMethod("adaptLatePayload", byte[].class);
            remaining(deadline);
            instrumentation.addTransformer(agent, true);
            registered = true;
            List<ClassDefinition> replacements = new ArrayList<ClassDefinition>();
            for (Class<?> type : instrumentation.getAllLoadedClasses()) {
                if (type.getClassLoader() != loader) continue;
                String name = type.getName().replace('.', '/');
                byte[] changed = definitions.get(name);
                if (changed == null) continue;
                if (!instrumentation.isModifiableClass(type)) throw new IllegalStateException("Forge class cannot be redefined: " + type.getName());
                replacements.add(new ClassDefinition(type, changed));
                restore.add(new ClassDefinition(type, originals.get(name)));
            }
            stage = "replacing loaded Minecraft classes";
            if (!replacements.isEmpty()) {
                instrumentation.redefineClasses(replacements.toArray(new ClassDefinition[replacements.size()]));
                redefined = true;
            }
            stage = "starting FDPClient on the game thread";
            agent.start(runtime, deadline);
        } catch (Throwable failure) {
            agent.lateCancelled = true;
            agent.failure = unwrap(failure);
            LateRuntime.activate(false);
            if (registered) instrumentation.removeTransformer(agent);
            boolean rolledBack = true;
            if (redefined && !restore.isEmpty()) {
                try { instrumentation.redefineClasses(restore.toArray(new ClassDefinition[restore.size()])); }
                catch (Throwable rollback) {
                    rolledBack = false;
                    agent.failure.addSuppressed(rollback);
                }
            }
            if (rolledBack) {
                active = null;
                System.clearProperty("fdpclient.forge.agentRegistered");
                System.clearProperty("fdpclient.lunar.agentRegistered");
            }
            System.err.println("[FDPCLIENT] Forge attachment failed while " + stage);
            agent.failure.printStackTrace();
            throw new IllegalStateException("FDPClient Forge attachment failed while " + stage + ": " + agent.failure + diagnostics.location(), agent.failure);
        } finally {
            diagnostics.close();
        }
    }

    private Map<String, byte[]> captureLoaded(ClassLoader loader) throws Exception {
        final Map<String, byte[]> captured = new ConcurrentHashMap<String, byte[]>();
        List<Class<?>> classes = new ArrayList<Class<?>>();
        for (Class<?> type : instrumentation.getAllLoadedClasses()) {
            String name = type.getName();
            if (type.getClassLoader() == loader && !type.isArray() && name.indexOf('/') < 0 &&
                name.startsWith("net.minecraft.") && !name.startsWith("net.minecraft.launchwrapper.") &&
                instrumentation.isModifiableClass(type)) classes.add(type);
        }
        ClassFileTransformer capture = new ClassFileTransformer() {
            public byte[] transform(ClassLoader current, String name, Class<?> redefining, ProtectionDomain domain, byte[] bytes) {
                if (current == loader && redefining != null && name != null) captured.put(name, bytes.clone());
                return null;
            }
        };
        instrumentation.addTransformer(capture, true);
        try {
            if (!classes.isEmpty()) instrumentation.retransformClasses(classes.toArray(new Class<?>[classes.size()]));
        } finally {
            instrumentation.removeTransformer(capture);
        }
        return captured;
    }

    @SuppressWarnings("unchecked")
    private void start(final File runtime, long deadline) throws Exception {
        // Java 8 can return null frames from getAllStackTraces right after redefineClasses.
        final Class<?> minecraft = Class.forName("net.minecraft.client.Minecraft", false, game);
        final Method getter = minecraft.getDeclaredMethod(GET_MINECRAFT);
        Object found = getter.invoke(null);
        while (found == null) {
            remaining(deadline);
            Thread.sleep(25);
            found = getter.invoke(null);
        }
        final Object instance = found;
        Method schedule = minecraft.getMethod(SCHEDULE, Runnable.class);
        final CompletableFuture<Future<?>> preloaded = new CompletableFuture<Future<?>>();
        schedule.invoke(instance, (Runnable) new Runnable() {
            public void run() {
                if (lateCancelled) return;
                try {
                    Class<?> client = Class.forName("net.ccbluex.liquidbounce.FDPClient", true, game);
                    preloaded.complete((Future<?>) client.getMethod("preload").invoke(client.getField("INSTANCE").get(null)));
                } catch (Throwable problem) { preloaded.completeExceptionally(unwrap(problem)); }
            }
        });
        Future<?> preload = preloaded.get(remaining(deadline), TimeUnit.NANOSECONDS);
        preload.get(remaining(deadline), TimeUnit.NANOSECONDS);
        final CompletableFuture<Void> started = new CompletableFuture<Void>();
        schedule.invoke(instance, (Runnable) new Runnable() {
            public void run() {
                if (lateCancelled) return;
                try {
                    Field packs = minecraft.getDeclaredField(RESOURCE_PACKS);
                    packs.setAccessible(true);
                    Object packList = packs.get(instance);
                    if (!(packList instanceof List)) throw new IllegalStateException("Forge resource pack list is missing");
                    Class<?> packType = Class.forName("net.minecraft.client.resources.FileResourcePack", true, game);
                    ((List<Object>) packList).add(packType.getConstructor(File.class).newInstance(runtime));
                    Class<?> runtimeType = Class.forName("net.ccbluex.liquidbounce.injection.lunar.LunarRuntime", true, game);
                    runtimeType.getMethod("startLate").invoke(null);
                    if (lateCancelled) throw new IllegalStateException("Forge attachment was cancelled before activation");
                    LateRuntime.activate(true);
                    runtimeType.getMethod("finishLate").invoke(null);
                    reopenMainMenu(minecraft, instance);
                    System.setProperty("fdpclient.ready", "true");
                    System.setProperty("fdpclient.forge.ready", "true");
                    started.complete(null);
                } catch (Throwable problem) { started.completeExceptionally(unwrap(problem)); }
            }
        });
        started.get(remaining(deadline), TimeUnit.NANOSECONDS);
        System.out.println("[FDPCLIENT] Forge runtime attachment completed on the Minecraft client thread");
    }

    private void reopenMainMenu(Class<?> minecraft, Object instance) {
        try {
            Field current = minecraft.getDeclaredField(CURRENT_SCREEN);
            current.setAccessible(true);
            Object screen = current.get(instance);
            if (!Class.forName("net.minecraft.client.gui.GuiMainMenu", false, game).isInstance(screen)) return;
            Class<?> screenType = Class.forName("net.minecraft.client.gui.GuiScreen", false, game);
            minecraft.getMethod(DISPLAY_SCREEN, screenType).invoke(instance, screen);
        } catch (Throwable problem) {
            System.err.println("[FDPCLIENT] Could not reopen the main menu after Forge attachment");
            unwrap(problem).printStackTrace();
        }
    }

    private Class<?> initializeEngine(ClassLoader loader, File runtime) throws Exception {
        addURL(loader, runtime.toURI().toURL());
        addURL(loader, ForgeAgent.class.getProtectionDomain().getCodeSource().getLocation());
        Path generated = runtime.toPath().getParent().resolve(runtime.getName() + "-classes-" + Long.toHexString(System.nanoTime()));
        Files.createDirectories(generated);
        System.setProperty("fdpclient.lunar.generatedClasses", generated.toString());
        addURL(loader, generated.toUri().toURL());
        Class<?> engine = Class.forName("net.ccbluex.liquidbounce.injection.lunar.engine.EngineBootstrap", true, ForgeAgent.class.getClassLoader());
        engine.getMethod("initialize").invoke(null);
        return engine;
    }

    private void addURL(ClassLoader loader, URL url) throws Exception {
        Method add = null;
        for (Class<?> type = loader.getClass(); type != null && add == null; type = type.getSuperclass()) {
            try { add = type.getDeclaredMethod("addURL", URL.class); }
            catch (NoSuchMethodException next) { }
        }
        if (add == null) throw new IllegalStateException("Unsupported Forge class loader: " + loader.getClass().getName());
        add.setAccessible(true);
        add.invoke(loader, url);
    }

    private File runtimeJar() throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        digest.update("forge-srg-1.8.9-private-mixin\n".getBytes("UTF-8"));
        InputStream hashed = new FileInputStream(payload);
        try {
            byte[] buffer = new byte[65536];
            int n;
            while ((n = hashed.read(buffer)) != -1) digest.update(buffer, 0, n);
        } finally { hashed.close(); }
        StringBuilder hash = new StringBuilder();
        for (byte value : digest.digest()) hash.append(String.format(Locale.ROOT, "%02x", value & 255));
        Path directory = Paths.get(System.getProperty("user.home"), ".zywl", "fdpclient", "forge-cache");
        Files.createDirectories(directory);
        Path runtime = directory.resolve(hash.toString() + ".jar");
        if (Files.isRegularFile(runtime)) return runtime.toFile();
        Path temporary = Files.createTempFile(directory, "fdp-forge-", ".jar");
        JarFile input = new JarFile(payload);
        try {
            Manifest manifest = new Manifest();
            manifest.getMainAttributes().putValue("Manifest-Version", "1.0");
            manifest.getMainAttributes().putValue("FDP-Forge-Runtime", hash.toString());
            JarOutputStream out = new JarOutputStream(new BufferedOutputStream(Files.newOutputStream(temporary), 65536), manifest);
            try {
                Enumeration<JarEntry> entries = input.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (name.equals("META-INF/MANIFEST.MF") || name.startsWith("org/spongepowered/") ||
                        (name.startsWith("net/ccbluex/liquidbounce/injection/bootstrap/") && !name.equals("net/ccbluex/liquidbounce/injection/bootstrap/ClassInventory.class")) ||
                        name.startsWith("jdk/nashorn/") || name.startsWith("jdk/internal/dynalink/") ||
                        name.startsWith("META-INF/services/org.spongepowered.") || name.endsWith(".SF") || name.endsWith(".RSA") || name.endsWith(".DSA")) continue;
                    if (name.startsWith("org/objectweb/asm/")) continue;
                    InputStream stream = input.getInputStream(entry);
                    byte[] data;
                    try { data = read(stream); }
                    finally { stream.close(); }
                    if (name.endsWith(".class") && !name.startsWith("net/ccbluex/liquidbounce/injection/bootstrap/"))
                        data = ClassFileNames.remap(data, Collections.<String, String>emptyMap(), true, false);
                    out.putNextEntry(new JarEntry(name));
                    out.write(data);
                    out.closeEntry();
                }
            } finally { out.close(); }
        } finally { input.close(); }
        try { Files.move(temporary, runtime); }
        catch (FileAlreadyExistsException simultaneousLaunch) { Files.delete(temporary); }
        return runtime.toFile();
    }

    private static File resolvePayload(String argument) throws Exception {
        File self = new File(ForgeAgent.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        File payload;
        if (argument != null && argument.trim().length() > 0) payload = new File(argument).getCanonicalFile();
        else {
            JarFile jar = new JarFile(self);
            try {
                String embedded = jar.getManifest().getMainAttributes().getValue("FDP-Payload-Resource");
                if (embedded != null) payload = extractPayload(jar, embedded);
                else {
                    String name = jar.getManifest().getMainAttributes().getValue("FDP-Payload-File");
                    if (name == null) throw new IOException("Missing FDP-Payload-File in the Forge agent manifest");
                    payload = new File(self.getParentFile(), name).getCanonicalFile();
                }
            } finally { jar.close(); }
        }
        if (!payload.isFile()) throw new FileNotFoundException("Keep the FDPClient JAR beside its Forge agent: " + payload);
        return payload;
    }

    private static File extractPayload(JarFile bundle, String name) throws Exception {
        JarEntry entry = bundle.getJarEntry(name);
        if (entry == null) throw new IOException("The Forge bundle has no embedded FDP payload");
        Path directory = Paths.get(System.getProperty("user.home"), ".zywl", "fdpclient", "payloads");
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "fdp-payload-", ".jar");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            InputStream in = bundle.getInputStream(entry);
            try {
                OutputStream out = Files.newOutputStream(temporary);
                try {
                    byte[] buffer = new byte[65536];
                    int length;
                    while ((length = in.read(buffer)) != -1) { digest.update(buffer, 0, length); out.write(buffer, 0, length); }
                } finally { out.close(); }
            } finally { in.close(); }
            StringBuilder hash = new StringBuilder();
            for (byte value : digest.digest()) hash.append(String.format(Locale.ROOT, "%02x", value & 255));
            Path destination = directory.resolve(hash.toString() + ".jar");
            if (!Files.isRegularFile(destination)) Files.move(temporary, destination);
            return destination.toFile();
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public byte[] transform(ClassLoader loader, String name, Class<?> redefining, ProtectionDomain domain, byte[] bytes) {
        if (loader == null || name == null || lateMinecraft == null) return null;
        try {
            if (loader == game && name.startsWith("net/minecraft/") && !name.startsWith("net/minecraft/launchwrapper/"))
                return (byte[]) lateMinecraft.invoke(null, name.replace('/', '.'), bytes);
            if (loader == game && name.startsWith("net/ccbluex/liquidbounce/") &&
                !name.startsWith("net/ccbluex/liquidbounce/injection/bootstrap/") &&
                !name.startsWith("net/ccbluex/liquidbounce/libraries/"))
                return (byte[]) latePayload.invoke(null, bytes);
        } catch (Throwable problem) {
            if (failure == null) failure = problem;
            System.err.println("[FDPCLIENT] Forge agent error while loading " + name);
            problem.printStackTrace();
        }
        return null;
    }

    private static long remaining(long deadline) throws TimeoutException {
        long remaining = deadline - System.nanoTime();
        if (remaining <= 0) throw new TimeoutException("FDPClient did not initialize within the Forge attachment deadline");
        return remaining;
    }

    private static Throwable unwrap(Throwable failure) {
        while ((failure instanceof InvocationTargetException || failure instanceof ExecutionException) && failure.getCause() != null)
            failure = failure.getCause();
        return failure;
    }

    private static byte[] read(InputStream in) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) bytes.write(buffer, 0, n);
        return bytes.toByteArray();
    }
}
