package ac.grim.grimac.replay;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.AbstractCheck;
import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.impl.badpackets.BadPacketsF;
import ac.grim.grimac.checks.impl.prediction.OffsetHandler;
import ac.grim.grimac.checks.impl.verbose.VerboseCodecs;
import ac.grim.grimac.manager.config.BaseConfigManager;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PositionUpdate;
import ac.grim.grimac.utils.anticheat.update.RotationUpdate;
import ac.grim.grimac.utils.chunks.Column;
import ac.grim.grimac.utils.data.SprintingState;
import ac.grim.grimac.utils.latency.CompensatedWorld;
import ac.grim.grimac.utils.math.VectorUtils;
import ac.grim.grimac.utils.nmsutil.Collisions;
import ac.grim.grimac.utils.nmsutil.GetBoundingBox;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.manager.server.ServerManager;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.buffer.ByteBufHelper;
import com.github.retrooper.packetevents.protocol.ConnectionState;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.User;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.protocol.world.chunk.BaseChunk;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionTypes;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;

import java.io.BufferedReader;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Offline replay of a client runtime trace against Grim's real prediction
 * engine (MovementCheckRunner / PredictionEngineNormal). Every case output
 * includes checkViolations, a zero-cost snapshot of the nonzero violations
 * accumulated by the actual CheckManager.checks instances that this replay's
 * event path triggered (simulationViolations/badPacketsFViolations remain as
 * dedicated compatibility fields). --expect-clean fails on any such nonzero
 * entry. This does NOT feed every Grim event: no complete flying-packet
 * pipeline, queued C08/block-place events, transactions, break/use/combat/
 * chat/vehicle packets, or entity/team state are synthesized, so checks
 * depending only on those inputs can remain zero without being exercised.

 * No detection logic is reimplemented here. The only glue replicated is the
 * packet-listener plumbing Grim itself performs in
 * CheckManagerListener.handleFlying / PacketEntityAction, fed with the
 * trace's actual C03-derived moves and C0B sprint actions.
 *
 * Exit codes: 0 = replayed (flags may exist), 2 = --expect-clean but flags
 * were raised, 3 = a case had zero checked frames (other than an explicitly
 * unchecked case such as freecam-suppress) or its end record had ok=false
 * (or a missing end), 4 = malformed input (bad JSON, missing/wrong-typed
 * required field, record outside a case, case-name mismatch),
 * 5 = --case <name> was not present in the trace.
 */
public final class GrimTraceReplay {

    static final class StubApi extends com.github.retrooper.packetevents.PacketEventsAPI<Object> {
        private final ServerManager serverManager;
        StubApi() { this.serverManager = () -> ServerVersion.V_1_8_8; }
        @Override public boolean isLoaded() { return true; }
        @Override public void init() { }
        @Override public boolean isInitialized() { return true; }
        @Override public boolean isTerminated() { return false; }
        @Override public Object getPlugin() { return null; }
        @Override public ServerManager getServerManager() { return serverManager; }
        @Override public com.github.retrooper.packetevents.manager.protocol.ProtocolManager getProtocolManager() { return null; }
        @Override public com.github.retrooper.packetevents.manager.player.PlayerManager getPlayerManager() { return null; }
        @Override public com.github.retrooper.packetevents.netty.NettyManager getNettyManager() {
            return new io.github.retrooper.packetevents.impl.netty.NettyManagerImpl();
        }
        @Override public com.github.retrooper.packetevents.injector.ChannelInjector getInjector() { return null; }
    }

    static EmbeddedChannel embeddedChannel() {
        return new EmbeddedChannel();
    }

    static final class ReplayUser extends User {
        ReplayUser(io.netty.channel.Channel channel) {
            super(channel, ConnectionState.PLAY, ClientVersion.V_1_8,
                    new UserProfile(UUID.randomUUID(), "Replay"));
        }
        @Override public void sendPacket(Object buffer) { }
        @Override public void sendPacket(PacketWrapper<?> wrapper) { }
        @Override public void sendPacketSilently(Object buffer) { }
        @Override public void sendPacketSilently(PacketWrapper<?> wrapper) { }
        @Override public void receivePacket(Object buffer) { }
        @Override public void receivePacket(PacketWrapper<?> wrapper) { }
        @Override public void receivePacketSilently(Object buffer) { }
        @Override public void receivePacketSilently(PacketWrapper<?> wrapper) { }
        @Override public void writePacket(PacketWrapper<?> wrapper) { }
        @Override public void writePacket(Object buffer) { }
        @Override public void writePacketSilently(PacketWrapper<?> wrapper) { }
        @Override public void writePacketSilently(Object buffer) { }
    }

    static final class DefaultConfig implements ConfigManager {
        @Override public String getStringElse(String key, String otherwise) { return otherwise; }
        @Override public String getString(String key) { return null; }
        @Override public List<String> getStringList(String key) { return null; }
        @Override public List<String> getStringListElse(String key, List<String> otherwise) { return otherwise; }
        @Override public int getIntElse(String key, int otherwise) { return otherwise; }
        @Override public long getLongElse(String key, long otherwise) { return otherwise; }
        @Override public double getDoubleElse(String key, double otherwise) { return otherwise; }
        @Override public boolean getBooleanElse(String key, boolean otherwise) { return otherwise; }
        @Override public <T> T get(String key) { return null; }
        @Override public <T> T getElse(String key, T otherwise) { return otherwise; }
        @Override public <K, V> Map<K, V> getMap(String key) { return null; }
        @Override public <K, V> Map<K, V> getMapElse(String key, Map<K, V> otherwise) { return otherwise; }
        @Override public <T> List<T> getList(String key) { return null; }
        @Override public <T> List<T> getListElse(String key, List<T> otherwise) { return otherwise; }
        @Override public boolean hasLoaded() { return true; }
        @Override public void reload() { }
    }

    static final class ReplayEvent extends PacketReceiveEvent {
        ReplayEvent(User user, ByteBuf buf) {
            super(PacketType.Play.Client.ENTITY_ACTION.getId(ClientVersion.V_1_8),
                    PacketType.Play.Client.ENTITY_ACTION, ServerVersion.V_1_8_8,
                    null, user, null, buf);
        }
    }

    static Object allocate(Class<?> c) throws Exception {
        Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        uf.setAccessible(true);
        sun.misc.Unsafe u = (sun.misc.Unsafe) uf.get(null);
        return u.allocateInstance(c);
    }

    static PacketReceiveEvent sprintEvent(User user, boolean start) {
        ByteBuf buf = Unpooled.buffer();
        ByteBufHelper.writeVarInt(buf, 0);
        int actionId = start
                ? WrapperPlayClientEntityAction.Action.START_SPRINTING.getId(ServerVersion.V_1_8_8)
                : WrapperPlayClientEntityAction.Action.STOP_SPRINTING.getId(ServerVersion.V_1_8_8);
        ByteBufHelper.writeVarInt(buf, actionId);
        ByteBufHelper.writeVarInt(buf, 0);
        return new ReplayEvent(user, buf);
    }

    // ---------- Gson fail-closed accessors ----------

    static final class Malformed extends IllegalArgumentException {
        Malformed(String msg) { super(msg); }
    }

    static JsonObject parseObject(String line, long lineNo) {
        JsonElement el;
        try {
            el = JsonParser.parseString(line);
        } catch (RuntimeException e) {
            throw new Malformed("line " + lineNo + ": invalid JSON: " + e.getMessage());
        }
        if (el == null || !el.isJsonObject()) {
            throw new Malformed("line " + lineNo + ": record is not a JSON object");
        }
        return el.getAsJsonObject();
    }

    static JsonElement req(JsonObject o, String key, long lineNo) {
        JsonElement v = o.get(key);
        if (v == null || v.isJsonNull()) throw new Malformed("line " + lineNo + ": missing field '" + key + "'");
        return v;
    }

    static String reqString(JsonObject o, String key, long lineNo) {
        JsonElement v = req(o, key, lineNo);
        if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isString()) {
            throw new Malformed("line " + lineNo + ": field '" + key + "' is not a string");
        }
        return v.getAsString();
    }

    static boolean reqBool(JsonObject o, String key, long lineNo) {
        JsonElement v = req(o, key, lineNo);
        if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isBoolean()) {
            throw new Malformed("line " + lineNo + ": field '" + key + "' is not a boolean");
        }
        return v.getAsBoolean();
    }

    static double reqDouble(JsonObject o, String key, long lineNo) {
        JsonElement v = req(o, key, lineNo);
        if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) {
            throw new Malformed("line " + lineNo + ": field '" + key + "' is not a number");
        }
        return v.getAsDouble();
    }

    static long reqLong(JsonObject o, String key, long lineNo) {
        JsonElement v = req(o, key, lineNo);
        if (!v.isJsonPrimitive() || !v.getAsJsonPrimitive().isNumber()) {
            throw new Malformed("line " + lineNo + ": field '" + key + "' is not a number");
        }
        return v.getAsLong();
    }

    static double optDouble(JsonObject o, String key, double dflt) {
        JsonElement v = o.get(key);
        return (v != null && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber())
                ? v.getAsDouble() : dflt;
    }

    static void checkCase(JsonObject rec, CaseResult cur, long lineNo) {
        if (!rec.has("case")) return;
        JsonElement c = rec.get("case");
        if (!c.isJsonPrimitive() || !c.getAsJsonPrimitive().isString()) {
            throw new Malformed("line " + lineNo + ": field 'case' is not a string");
        }
        if (cur != null && !c.getAsString().equals(cur.caseName)) {
            throw new Malformed("line " + lineNo + ": case '" + c.getAsString()
                    + "' does not match open case '" + cur.caseName + "'");
        }
    }

    static void requireOpenCase(CaseResult cur, String type, long lineNo) {
        if (cur == null) throw new Malformed("line " + lineNo + ": '" + type + "' record outside a case");
    }

    static void snapshotCheckViolations(CaseResult c, GrimPlayer p) {
        c.checkViolations.clear();
        for (AbstractCheck check : p.checkManager.checks) {
            double v = check.getViolations();
            if (v > 0) {
                String name = check.getCheckName();
                if (name == null || name.isBlank()) name = check.getClass().getSimpleName();
                c.checkViolations.merge(name, v, Double::sum);
            }
        }
        c.simViolations = p.checkManager.get(OffsetHandler.class).violations;
        c.badPacketsFViolations = p.checkManager.get(BadPacketsF.class).violations;
    }

    static final class CaseResult {
        String caseName;
        int frames, checkedFrames, positionMoves, lookOnly, actions, blocksApplied, places;
        final Map<String, Double> checkViolations = new TreeMap<>();
        double simViolations, badPacketsFViolations;
        double maxOffset = 0;
        boolean ended, endOk;
        long endTicks = -1;
    }

    static final class CasePlayer implements AutoCloseable {
        final GrimPlayer player;
        final EmbeddedChannel channel;
        CasePlayer(GrimPlayer player, EmbeddedChannel channel) {
            this.player = player;
            this.channel = channel;
        }
        @Override public void close() {
            try { channel.close(); } catch (Throwable ignored) { }
        }
    }

    static boolean uncheckedAllowed(String caseName) {
        return "freecam-suppress".equals(caseName);
    }

    public static void main(String[] args) throws Exception {
        Path trace = null;
        String grimRevision = "unknown";
        boolean expectClean = false;
        boolean diagnostics = false;
        String onlyCase = null;
        int maxFrames = Integer.MAX_VALUE;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--trace" -> trace = Path.of(args[++i]);
                case "--grim-revision" -> grimRevision = args[++i];
                case "--expect-clean" -> expectClean = true;
                case "--diagnostics" -> diagnostics = true;
                case "--case" -> onlyCase = args[++i];
                case "--max-frames" -> maxFrames = Integer.parseInt(args[++i]);
                default -> throw new IllegalArgumentException("unknown arg: " + args[i]);
            }
        }
        if (trace == null) throw new IllegalArgumentException("--trace <path> required");

        installStubs();
        int stoneId = WrappedBlockState.getDefaultState(ClientVersion.V_1_8, StateTypes.STONE).getGlobalId();

        List<CaseResult> results = new ArrayList<>();
        CaseResult cur = null;
        CasePlayer holder = null;
        boolean skipping = false;
        boolean anyFlag = false, anyChecked = false, anyBadEnd = false, anyUnchecked = false;

        try {
            try (BufferedReader r = Files.newBufferedReader(trace)) {
                String line;
                long lineNo = 0;
                while ((line = r.readLine()) != null) {
                    lineNo++;
                    if (line.isBlank()) continue;
                    JsonObject rec = parseObject(line, lineNo);
                    String type = reqString(rec, "type", lineNo);
                    switch (type) {
                        // Records before a case's begin are client warm-up/preamble packets before the
                        // fixture exists; inside an open case every record is strictly validated.
                        // Pre-begin preamble moves (client warm-up before fixture reset) are skipped.
                        case "begin" -> {
                            if (cur != null) {
                                throw new Malformed("line " + lineNo + ": nested begin for '" + cur.caseName + "'");
                            }
                            String caseName = reqString(rec, "case", lineNo);
                            if (onlyCase != null && !onlyCase.equals(caseName)) { skipping = true; break; }
                            reqDouble(rec, "x", lineNo); reqDouble(rec, "y", lineNo); reqDouble(rec, "z", lineNo);
                            reqDouble(rec, "yaw", lineNo); reqDouble(rec, "pitch", lineNo);
                            reqBool(rec, "ground", lineNo); reqBool(rec, "sprint", lineNo);
                            holder = newCasePlayer(rec, lineNo);
                            seedWorld(holder.player, rec, lineNo);
                            cur = new CaseResult();
                            cur.caseName = caseName;
                            results.add(cur);
                        }
                        case "action" -> {
                            if (skipping) break;
                            if (cur != null) {
                                checkCase(rec, cur, lineNo);
                                boolean sprint = reqBool(rec, "sprint", lineNo);
                                if (cur.frames >= maxFrames) break;
                                applySprintAction(holder.player, sprint);
                                cur.actions++;
                                cur.badPacketsFViolations = holder.player.checkManager.get(BadPacketsF.class).violations;
                            }
                        }
                        case "block" -> {
                            if (skipping) break;
                            if (cur == null) break;
                            checkCase(rec, cur, lineNo);
                            int bx = (int) reqLong(rec, "x", lineNo);
                            int by = (int) reqLong(rec, "y", lineNo);
                            int bz = (int) reqLong(rec, "z", lineNo);
                            String block = reqString(rec, "block", lineNo);
                            if (!"stone".equals(block)) {
                                throw new Malformed("line " + lineNo + ": unsupported block '" + block + "'");
                            }
                            if (cur.frames >= maxFrames) break;
                            ensureChunk(holder.player, bx, bz);
                            holder.player.compensatedWorld.updateBlock(new Vector3i(bx, by, bz), stoneId);
                            cur.blocksApplied++;
                        }
                        case "place" -> {
                            if (skipping) break;
                            if (cur == null) break;
                            checkCase(rec, cur, lineNo);
                            reqLong(rec, "x", lineNo); reqLong(rec, "y", lineNo); reqLong(rec, "z", lineNo);
                            if (cur.frames >= maxFrames) break;
                            cur.places++;
                        }
                        case "move" -> {
                            if (skipping) break;
                            if (cur != null) {
                                checkCase(rec, cur, lineNo);
                                replayMove(holder.player, rec, cur, lineNo, maxFrames, diagnostics);
                            }
                        }
                        case "end" -> {
                            if (skipping) { skipping = false; break; }
                            requireOpenCase(cur, type, lineNo);
                            checkCase(rec, cur, lineNo);
                            cur.ended = true;
                            cur.endOk = rec.has("ok") && rec.get("ok").isJsonPrimitive()
                                    && rec.get("ok").getAsJsonPrimitive().isBoolean()
                                    && rec.get("ok").getAsBoolean();
                            cur.endTicks = rec.has("ticks") && rec.get("ticks").isJsonPrimitive()
                                    && rec.get("ticks").getAsJsonPrimitive().isNumber()
                                    ? rec.get("ticks").getAsLong() : -1;
                            GrimPlayer p = holder.player;
                            snapshotCheckViolations(cur, p);
                            holder.close();
                            holder = null;
                            cur = null;
                        }
                        default -> {
                            // Informational records (assert etc.) are ignored, but still validated as objects above.
                        }
                    }
                }
            }
        } catch (Malformed e) {
            System.err.println("FAIL: malformed trace: " + e.getMessage());
            if (holder != null) holder.close();
            System.exit(4);
        }

        if (cur != null) {
            // Unterminated case: its end record never arrived.
            GrimPlayer p = holder.player;
            snapshotCheckViolations(cur, p);
            holder.close();
        }

        int selectedCases = 0;
        for (CaseResult c : results) {
            selectedCases++;
            printCase(c, grimRevision);
            if (c.simViolations > 0 || c.badPacketsFViolations > 0 || !c.checkViolations.isEmpty()) anyFlag = true;
            if (c.checkedFrames > 0) anyChecked = true;
            if (!c.ended || !c.endOk) anyBadEnd = true;
            if (c.checkedFrames == 0 && !uncheckedAllowed(c.caseName)) anyUnchecked = true;
        }
        System.out.println("{\"type\":\"summary\",\"grimRevision\":\"" + esc(grimRevision)
                + "\",\"cases\":" + selectedCases
                + ",\"anyChecked\":" + anyChecked + ",\"anyFlag\":" + anyFlag
                + ",\"anyBadEnd\":" + anyBadEnd + ",\"anyUnchecked\":" + anyUnchecked + "}");
        if (onlyCase != null && selectedCases == 0) {
            System.err.println("FAIL: --case '" + onlyCase + "' not present in trace");
            System.exit(5);
        }
        if (expectClean && anyFlag) {
            System.err.println("FAIL: violations flagged under --expect-clean");
            System.exit(2);
        }
        if (results.isEmpty() || anyBadEnd || anyUnchecked) {
            System.err.println("FAIL: bad end, empty selection or unchecked case");
            System.exit(3);
        }
    }

    private static String checkViolationsJson(CaseResult c) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Double> e : c.checkViolations.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(esc(e.getKey())).append("\":").append(fmt(e.getValue()));
        }
        return sb.append('}').toString();
    }

    private static void printCase(CaseResult c, String rev) {
        System.out.printf(
            "{\"type\":\"case\",\"case\":\"%s\",\"grimRevision\":\"%s\",\"frames\":%d,\"checkedFrames\":%d,"
            + "\"positionMoves\":%d,\"lookOnly\":%d,\"actions\":%d,\"blocksApplied\":%d,\"places\":%d,"
            + "\"simulationViolations\":%s,\"badPacketsFViolations\":%s,\"checkViolations\":%s,\"maxOffset\":%s,"
            + "\"ended\":%s,\"endOk\":%s,\"endTicks\":%d}%n",
            esc(c.caseName == null ? "?" : c.caseName), esc(rev), c.frames, c.checkedFrames,
            c.positionMoves, c.lookOnly, c.actions, c.blocksApplied, c.places,
            fmt(c.simViolations), fmt(c.badPacketsFViolations), checkViolationsJson(c), fmt(c.maxOffset),
            c.ended, c.endOk, c.endTicks);
    }

    static String fmt(double d) {
        if (d == Math.rint(d) && Double.isFinite(d)) return Long.toString((long) d);
        return Double.toString(d);
    }
    static String esc(String s) { return s.replace("\\", "\\\\").replace("\"", "\\\""); }

    static void installStubs() throws Exception {
        PacketEvents.setAPI(new StubApi());
        DefaultConfig cfg = new DefaultConfig();
        Field f = BaseConfigManager.class.getDeclaredField("config");
        f.setAccessible(true);
        f.set(GrimAPI.INSTANCE.getConfigManager(), cfg);
        try {
            Class<?> loaderCls = Class.forName("ac.grim.grimac.platform.api.PlatformLoader");
            Object loader = java.lang.reflect.Proxy.newProxyInstance(
                    GrimTraceReplay.class.getClassLoader(), new Class<?>[]{loaderCls},
                    (proxy, method, margs) -> {
                        if (method.getName().equals("getPermissionManager")) {
                            return java.lang.reflect.Proxy.newProxyInstance(
                                    GrimTraceReplay.class.getClassLoader(),
                                    new Class<?>[]{Class.forName("ac.grim.grimac.platform.api.manager.PermissionRegistrationManager")},
                                    (p2, m2, a2) -> null);
                        }
                        if (method.getName().equals("getPacketEvents")) {
                            return PacketEvents.getAPI();
                        }
                        if (method.getReturnType() == boolean.class) return false;
                        if (method.getReturnType().isPrimitive()) return 0;
                        return null;
                    });
            Field lf = GrimAPI.class.getDeclaredField("loader");
            lf.setAccessible(true);
            lf.set(GrimAPI.INSTANCE, loader);
        } catch (Throwable ignored) { }
        try {
            Class<?> dsl = Class.forName("ac.grim.grimac.manager.datastore.DataStoreLifecycle");
            Object lifecycle = allocate(dsl);
            Field df = GrimAPI.class.getDeclaredField("dataStoreLifecycle");
            df.setAccessible(true);
            df.set(GrimAPI.INSTANCE, lifecycle);
            Class<?> hooksCls = Class.forName("ac.grim.grimac.manager.datastore.LiveWriteHooks");
            Field noop = hooksCls.getField("NOOP");
            Field hf = dsl.getDeclaredField("liveWriteHooks");
            hf.setAccessible(true);
            hf.set(lifecycle, noop.get(null));
        } catch (Throwable ignored) { }
        try {
            VerboseCodecs.ensureRegistered();
        } catch (Throwable ignored) { }
        try { WrappedBlockState.ensureLoad(); } catch (Throwable ignored) { }
    }

    // Fresh GrimPlayer per case: construction is the isolation boundary (no shared-player field reset).
    static CasePlayer newCasePlayer(JsonObject begin, long lineNo) {
        EmbeddedChannel channel = embeddedChannel();
        GrimPlayer player = new GrimPlayer(new ReplayUser(channel));
        player.checkManager.get(OffsetHandler.class).setEnabled(true);
        player.checkManager.get(BadPacketsF.class).setEnabled(true);
        initPlayerState(player, begin, lineNo);
        return new CasePlayer(player, channel);
    }

    // Login-state mirror (PacketPlayerRespawn JOIN_GAME + respawn-tick assignments):
    // gamemode from join, dimension, velocity from begin motion, sprint triple, boundingBox at begin pos.
    static void initPlayerState(GrimPlayer player, JsonObject begin, long lineNo) {
        double x = reqDouble(begin, "x", lineNo), y = reqDouble(begin, "y", lineNo), z = reqDouble(begin, "z", lineNo);
        float yaw = (float) reqDouble(begin, "yaw", lineNo), pitch = (float) reqDouble(begin, "pitch", lineNo);
        boolean ground = reqBool(begin, "ground", lineNo);
        boolean sprint = reqBool(begin, "sprint", lineNo);

        player.x = player.lastX = x;
        player.y = player.lastY = y;
        player.z = player.lastZ = z;
        player.yaw = player.lastYaw = yaw;
        player.pitch = player.lastPitch = pitch;
        player.onGround = player.lastOnGround = ground;
        player.clientClaimsLastOnGround = ground;
        player.isSprinting = sprint;
        player.lastSprinting = sprint;
        player.lastSprintingForSpeed = sprint;
        player.isSneaking = false;
        player.isFlying = false;
        player.gamemode = GameMode.SURVIVAL;
        player.dimensionType = DimensionTypes.OVERWORLD_PRE_1_18;
        player.clientVelocity.set(optDouble(begin, "motionX", 0), optDouble(begin, "motionY", 0), optDouble(begin, "motionZ", 0));
        player.boundingBox = GetBoundingBox.getCollisionBoxForPlayer(player, x, y, z);
        player.packetStateData.lastClaimedPosition = new Vector3d(x, y, z);
        player.packetStateData.packetPlayerOnGround = ground;
        player.packetStateData.lastPacketWasTeleport = false;
        player.packetStateData.lastPacketWasOnePointSeventeenDuplicate = false;
        player.packetStateData.didLastMovementIncludePosition = true;
        player.packetStateData.didLastLastMovementIncludePosition = true;
        player.getSetbackTeleportUtil().hasAcceptedSpawnTeleport = true;
        BadPacketsF f = player.checkManager.get(BadPacketsF.class);
        f.lastSprinting = sprint;
        f.exemptNext = true;
    }

    static void seedWorld(GrimPlayer player, JsonObject begin, long lineNo) {
        CompensatedWorld world = player.compensatedWorld;
        int stoneId = WrappedBlockState.getDefaultState(ClientVersion.V_1_8, StateTypes.STONE).getGlobalId();
        List<int[]> blocks = new ArrayList<>();
        JsonElement bl = begin.get("blocks");
        if (bl != null && bl.isJsonArray()) {
            for (JsonElement e : bl.getAsJsonArray()) {
                if (e.isJsonArray() && e.getAsJsonArray().size() >= 3) {
                    JsonArray a = e.getAsJsonArray();
                    blocks.add(new int[]{a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()});
                } else {
                    throw new Malformed("line " + lineNo + ": malformed begin.blocks entry");
                }
            }
        }
        int bx = (int) Math.floor(reqDouble(begin, "x", lineNo));
        int bz = (int) Math.floor(reqDouble(begin, "z", lineNo));
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            ensureChunk(player, bx + dx * 16, bz + dz * 16);
        for (int[] b : blocks) {
            ensureChunk(player, b[0], b[2]);
            world.updateBlock(new Vector3i(b[0], b[1], b[2]), stoneId);
        }
    }

    static void ensureChunk(GrimPlayer player, int blockX, int blockZ) {
        int cx = blockX >> 4, cz = blockZ >> 4;
        long key = CompensatedWorld.chunkPositionToLong(cx, cz);
        if (!player.compensatedWorld.chunks.containsKey(key)) {
            player.compensatedWorld.chunks.put(key,
                    new Column(cx, cz, new BaseChunk[16], new long[16], 0));
        }
    }

    static void applySprintAction(GrimPlayer player, boolean sprint) {
        PacketReceiveEvent ev = sprintEvent(player.user, sprint);
        player.checkManager.onPreViaPacketReceive(ev);
        if (sprint) {
            player.isSprinting = true;
            player.vehicleData.camelSprintingState = SprintingState.STARTED;
        } else {
            player.isSprinting = false;
            player.vehicleData.camelSprintingState = SprintingState.STOPPED;
        }
        // lastSprinting / lastSprintingForSpeed left unchanged: MovementCheckRunner updates them at tick end.
    }

    // Faithful port of CheckManagerListener.handleFlying sequencing for the
    // non-teleport, non-vehicle, empty-queue case. Queued places/breaks are
    // empty in replay (block records are applied synchronously at trace position).
    static void replayMove(GrimPlayer player, JsonObject rec, CaseResult cur, long lineNo,
                           int maxFrames, boolean diagnostics) {
        boolean moving = reqBool(rec, "moving", lineNo);
        boolean rotating = reqBool(rec, "rotating", lineNo);
        boolean ground = reqBool(rec, "ground", lineNo);
        String subtype = rec.has("subtype") && rec.get("subtype").isJsonPrimitive()
                && rec.get("subtype").getAsJsonPrimitive().isString()
                ? rec.get("subtype").getAsString() : "";
        OffsetHandler oh = player.checkManager.get(OffsetHandler.class);
        BadPacketsF f = player.checkManager.get(BadPacketsF.class);
        double simBefore = oh.violations, fBefore = f.violations;

        double nx = moving ? reqDouble(rec, "x", lineNo) : player.x;
        double ny = moving ? reqDouble(rec, "y", lineNo) : player.y;
        double nz = moving ? reqDouble(rec, "z", lineNo) : player.z;
        float nyaw = rotating ? (float) reqDouble(rec, "yaw", lineNo) : player.yaw;
        float npitch = rotating ? (float) reqDouble(rec, "pitch", lineNo) : player.pitch;
        if (cur.frames >= maxFrames) return;

        // Pre-tick snapshot for diagnostics (before any onPositionUpdate this packet).
        double preSpeed = player.speed, preGravity = player.gravity;
        float preFriction = player.friction;
        boolean preLastOnGround = player.lastOnGround;
        boolean preIsSprinting = player.isSprinting, preLastSprintingForSpeed = player.lastSprintingForSpeed;
        double preCvX = player.clientVelocity.getX(), preCvY = player.clientVelocity.getY(), preCvZ = player.clientVelocity.getZ();
        double preX = player.x, preY = player.y, preZ = player.z;

        boolean hasPosition = moving;
        boolean hasLook = rotating;

        if (!hasPosition) {
            player.uncertaintyHandler.lastPointThree.reset();
            if (!player.packetStateData.lastPacketWasTeleport
                    && ground != player.packetStateData.packetPlayerOnGround && !player.inVehicle()) {
                boolean canFeasiblyPointThree = Collisions.slowCouldPointThreeHitGround(player, player.x, player.y, player.z);
                if ((!canFeasiblyPointThree && !player.compensatedWorld.isNearHardEntity(player.boundingBox.copy().expand(4)))
                        || (player.clientVelocity.getY() > 0.06 && !player.uncertaintyHandler.wasAffectedByStuckSpeed())) {
                    player.getSetbackTeleportUtil().executeForceResync();
                } else {
                    player.lastOnGround = ground;
                    player.clientClaimsLastOnGround = ground;
                    player.uncertaintyHandler.onGroundUncertain = true;
                }
            }
        }

        if (hasLook && (!player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.yaw != nyaw || player.pitch != npitch)) {
            player.lastYaw = player.yaw;
            player.lastPitch = player.pitch;
        }

        if (hasPosition) {
            player.packetStateData.lastClaimedPosition = new Vector3d(nx, ny, nz);
        }

        if (!player.packetStateData.lastPacketWasTeleport) {
            player.packetStateData.packetPlayerOnGround = ground;
        }

        if (hasLook) {
            player.yaw = nyaw;
            player.pitch = npitch;
            player.vehicleData.playerYaw = nyaw;
            player.vehicleData.playerPitch = npitch;
            player.checkManager.onRotationUpdate(
                    new RotationUpdate(player.lastYaw, player.lastPitch, player.yaw, player.pitch));
        }

        if (hasPosition) {
            Vector3d position = new Vector3d(nx, ny, nz);
            Vector3d clamp = VectorUtils.clampVector(position);
            PositionUpdate update = new PositionUpdate(
                    new Vector3d(player.x, player.y, player.z), position, ground, null, null, false);
            if (!player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) {
                player.filterMojangStupidityOnMojangStupidity.copy(clamp);
            }
            if (!player.inVehicle() && !player.packetStateData.lastPacketWasOnePointSeventeenDuplicate) {
                player.lastX = player.x;
                player.lastY = player.y;
                player.lastZ = player.z;
                player.x = clamp.getX();
                player.y = clamp.getY();
                player.z = clamp.getZ();
                player.checkManager.onPositionUpdate(update);
            }
            cur.positionMoves++;
            if (player.wasLastPredictionCompleteChecked) cur.checkedFrames++;
            double dx = player.predictedVelocity.vector.getX() - player.actualMovement.getX();
            double dy = player.predictedVelocity.vector.getY() - player.actualMovement.getY();
            double dz = player.predictedVelocity.vector.getZ() - player.actualMovement.getZ();
            double off = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (off > cur.maxOffset) cur.maxOffset = off;
            if (diagnostics) {
                emitFrame(cur, subtype, moving, rotating, ground, preSpeed, preGravity, preFriction,
                        preLastOnGround, preIsSprinting, preLastSprintingForSpeed,
                        preCvX, preCvY, preCvZ, preX, preY, preZ, player, oh, f, simBefore, fBefore, off);
            }
        } else {
            cur.lookOnly++;
        }

        player.packetStateData.didLastLastMovementIncludePosition = player.packetStateData.didLastMovementIncludePosition;
        player.packetStateData.didLastMovementIncludePosition = hasPosition;
        if (!player.packetStateData.lastPacketWasTeleport) {
            player.packetStateData.didSendMovementBeforeTickEnd = true;
        }
        player.packetStateData.horseInteractCausedForcedRotation = false;

        cur.frames++;
        cur.simViolations = oh.violations;
        cur.badPacketsFViolations = f.violations;
    }

    static void emitFrame(CaseResult cur, String subtype, boolean moving, boolean rotating, boolean ground,
                          double preSpeed, double preGravity, float preFriction, boolean preLastOnGround,
                          boolean preIsSprinting, boolean preLastSprintingForSpeed,
                          double preCvX, double preCvY, double preCvZ,
                          double preX, double preY, double preZ,
                          GrimPlayer player, OffsetHandler oh, BadPacketsF f,
                          double simBefore, double fBefore, double off) {
        StringBuilder sb = new StringBuilder(512);
        sb.append("{\"type\":\"frame\",\"case\":\"").append(esc(cur.caseName)).append("\"");
        sb.append(",\"frame\":").append(cur.positionMoves - 1);
        sb.append(",\"subtype\":\"").append(esc(subtype)).append("\"");
        sb.append(",\"moving\":").append(moving).append(",\"rotating\":").append(rotating)
          .append(",\"ground\":").append(ground);
        sb.append(",\"checked\":").append(player.wasLastPredictionCompleteChecked);
        sb.append(",\"preSpeed\":").append(fmt(preSpeed));
        sb.append(",\"preGravity\":").append(fmt(preGravity));
        sb.append(",\"preFriction\":").append(fmt(preFriction));
        sb.append(",\"preLastOnGround\":").append(preLastOnGround);
        sb.append(",\"preIsSprinting\":").append(preIsSprinting);
        sb.append(",\"preLastSprintingForSpeed\":").append(preLastSprintingForSpeed);
        sb.append(",\"preClientVelocity\":[").append(fmt(preCvX)).append(",").append(fmt(preCvY)).append(",").append(fmt(preCvZ)).append("]");
        sb.append(",\"prePos\":[").append(fmt(preX)).append(",").append(fmt(preY)).append(",").append(fmt(preZ)).append("]");
        sb.append(",\"actual\":[").append(fmt(player.actualMovement.getX())).append(",")
          .append(fmt(player.actualMovement.getY())).append(",").append(fmt(player.actualMovement.getZ())).append("]");
        sb.append(",\"predicted\":[").append(fmt(player.predictedVelocity.vector.getX())).append(",")
          .append(fmt(player.predictedVelocity.vector.getY())).append(",").append(fmt(player.predictedVelocity.vector.getZ())).append("]");
        sb.append(",\"vectorType\":\"").append(esc(String.valueOf(player.predictedVelocity.vectorType))).append("\"");
        sb.append(",\"rawOffset\":").append(fmt(off));
        sb.append(",\"simViolations\":").append(fmt(oh.violations));
        sb.append(",\"badPacketsFViolations\":").append(fmt(f.violations));
        sb.append(",\"simDelta\":").append(fmt(oh.violations - simBefore));
        sb.append(",\"badPacketsFDelta\":").append(fmt(f.violations - fBefore));
        sb.append(",\"postIsSprinting\":").append(player.isSprinting);
        sb.append(",\"postLastSprintingForSpeed\":").append(player.lastSprintingForSpeed);
        sb.append(",\"postLastSprinting\":").append(player.lastSprinting);
        sb.append(",\"postOnGround\":").append(player.onGround);
        sb.append(",\"postLastOnGround\":").append(player.lastOnGround);
        sb.append(",\"postYaw\":").append(fmt(player.yaw));
        sb.append(",\"postLastYaw\":").append(fmt(player.lastYaw));
        sb.append(",\"postPitch\":").append(fmt(player.pitch));
        sb.append(",\"postLastPitch\":").append(fmt(player.lastPitch));
        sb.append("}");
        System.out.println(sb);
    }
}
