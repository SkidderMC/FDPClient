package net.ccbluex.liquidbounce.verification;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.ccbluex.liquidbounce.event.*;
import net.ccbluex.liquidbounce.features.module.Module;
import net.ccbluex.liquidbounce.features.module.modules.movement.Sprint;
import net.ccbluex.liquidbounce.features.module.modules.player.scaffolds.Scaffold;
import net.ccbluex.liquidbounce.features.module.modules.exploit.AntiHunger;
import net.ccbluex.liquidbounce.features.module.modules.visual.FreeCam;
import net.ccbluex.liquidbounce.utils.rotation.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C0BPacketEntityAction;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.BlockPos;
import net.minecraft.world.WorldServer;
import kotlin.Unit;
import kotlin.jvm.functions.Function1;
/** Runtime probe: real Sprint/Scaffold ticks, Netty-boundary C0B/C03 capture, JSONL trace. Parent calls run() from smoke worker thread after world loaded. */
public final class ScaffoldSprintProbe {
    private static final String[] MODES={"Normal","MotionSprint","OnlyOnGround","OnlyInAir"};
    private static volatile String caseName="none";
    private static volatile boolean cancelJumpArmed=false;
    private static volatile int cancelPreHits=0,cancelPostHits=0;
    private static volatile double cancelPreMx,cancelPreMz,cancelPreMy;
    // Telly research recording (fdp.smoke.probe=telly only; inert for default 15 cases).
    private static volatile boolean recordJumps=false;
    private static volatile boolean pendPreSprint,pendPreGround;
    private static volatile double pendPreMx,pendPreMy,pendPreMz;
    private static final List<double[]> jumps=Collections.synchronizedList(new ArrayList<double[]>());
    private static volatile com.google.gson.JsonObject beginExtra=null;
    private static volatile int caseScanAhead=30;
    private static volatile int caseXScan=6;
    private static volatile boolean awaitingReleaseMove=false,wireSprinting=false;
    private static volatile Boolean releaseMoveSprinting=null;
    private static PrintWriter out;
    private static final Object WRITE_LOCK=new Object();
    private static final List<Packet<?>> LOG=Collections.synchronizedList(new ArrayList<>());
    private static volatile Set<String> baselineBlocks=null;
    private static volatile double caseCx,caseCz;
    private static volatile int confirmedPlaced=0;
    private static volatile Exception captureFailure;
    private static Minecraft mc;
    private static ChannelDuplexHandler handler;
    private static NetworkManager netMgr;
    private static EventHook<JumpEvent> jumpHook;
    private static final Listenable JUMP_OWNER=new Listenable(){
        public boolean handleEvents(){return true;}
        public Listenable[] getSubListeners(){return new Listenable[0];}
        public Listenable getParent(){return null;}
    };
    private static void check(boolean c,String m){ if(!c) throw new AssertionError(caseName+": "+m); }
    private static void emit(JsonObject o){ String s=o.toString(); synchronized(WRITE_LOCK){ out.println(s); out.flush(); } }
    private static JsonObject base(String type){ JsonObject o=new JsonObject(); o.addProperty("type",type); o.addProperty("case",caseName); return o; }
    private static Throwable unwrap(Throwable t){ while(t instanceof java.util.concurrent.ExecutionException&&t.getCause()!=null) t=t.getCause(); return t; }
    private static void onClient(Runnable r) throws Exception{
        if(mc.isCallingFromMinecraftThread()){ r.run(); return; }
        try{ mc.addScheduledTask(r).get(15,TimeUnit.SECONDS); }catch(java.util.concurrent.ExecutionException e){ Throwable c=unwrap(e); if(c instanceof Error) throw (Error)c; if(c instanceof RuntimeException) throw (RuntimeException)c; throw new RuntimeException(c); }
    }
    private static void onServer(Runnable r) throws Exception{
        IntegratedServer srv=mc.getIntegratedServer(); if(srv==null) throw new IllegalStateException("no integrated server");
        try{ srv.addScheduledTask(r).get(15,TimeUnit.SECONDS); }catch(java.util.concurrent.ExecutionException e){ Throwable c=unwrap(e); if(c instanceof Error) throw (Error)c; if(c instanceof RuntimeException) throw (RuntimeException)c; throw new RuntimeException(c); }
    }
    private static int ticks() throws Exception{
        final int[] v=new int[1]; onClient(()->v[0]=mc.thePlayer.ticksExisted); return v[0];
    }
    private static void awaitTicks(int n) throws Exception{
        int target=ticks()+n; long deadline=System.currentTimeMillis()+20000;
        while(ticks()<target){ if(System.currentTimeMillis()>deadline) throw new AssertionError(caseName+": timeout awaiting "+n+" ticks"); Thread.sleep(20); }
    }
    // All config mutation on client thread; accept set()==false (unchanged) but require get() to read back the requested value.
    private static void setVal(Module m,String name,Object v) throws Exception{
        onClient(()->{
            Object val=m.getValue(name); check(val!=null,"module "+m.getName(false)+" missing value "+name);
            @SuppressWarnings({"unchecked","rawtypes"}) net.ccbluex.liquidbounce.config.Value raw=(net.ccbluex.liquidbounce.config.Value)val;
            if(raw.getExcluded()) raw.setValue(v); else raw.set(v,false);
            Object got=raw.getValue();
            check(Objects.equals(got,v),"set "+name+": wanted "+v+" got "+got);
        });
    }
    // Direct supported Scaffold.options API (RotationSettingsWithRotationModes): no optional catching.
    private static void setRotVal(String valueName,Object v) throws Exception{
        onClient(()->{
            RotationSettingsWithRotationModes o;
            try{
                java.lang.reflect.Method m=Scaffold.class.getMethod("access$getOptions$p");
                o=(RotationSettingsWithRotationModes)m.invoke(null);
            }catch(Exception e){ throw new AssertionError("Scaffold options accessor missing",e); }
            check(o!=null,"Scaffold options null");
            net.ccbluex.liquidbounce.config.Value<?> val=null;
            if("Rotations".equals(valueName)) val=o.getRotationsValue();
            else if("MovementCorrection".equals(valueName)) val=o.getModernMovementCorrectionValue();
            else if("ApplyServerSide".equals(valueName)) val=o.getApplyServerSideValue();
            check(val!=null,"options missing "+valueName);
            @SuppressWarnings({"unchecked","rawtypes"}) net.ccbluex.liquidbounce.config.Value raw=val; if(raw.getExcluded()) raw.setValue(v); else raw.set(v,false);
            check(Objects.equals(raw.getValue(),v),"options set "+valueName+": wanted "+v+" got "+raw.getValue());
        });
    }
    private static void sprintGuardsOff() throws Exception{
        Module sp=(Module)(Object)Sprint.INSTANCE;
        setVal(sp,"Mode","Vanilla"); setVal(sp,"NoPackets",false); setVal(sp,"OnlyOnSprintPress",false);
        setVal(sp,"AllDirections",true); setVal(sp,"AntiCheatSprint",false); setVal(sp,"Blindness",false); setVal(sp,"Food",false); setVal(sp,"UsingItem",false); setVal(sp,"Inventory",false); setVal(sp,"CheckServerSide",false);
        setVal((Module)(Object)Scaffold.INSTANCE,"Eagle","Off");
    }
    // Telly research config: explicit per-case, read back verified. Parent finding: AntiCheatSprint must
    // default true (Grim PredictionEngine forces forward=1 while sprinting; silent turn-backs make
    // VelocityInput side/back, so sprint must drop at turn-back, not be forced through it).
    private static boolean sysBool(String name,boolean dflt){ String v=System.getProperty(name); return v==null?dflt:Boolean.parseBoolean(v.trim()); }
    private static String sysStr(String name,String dflt){ String v=System.getProperty(name); return (v==null||v.trim().isEmpty())?dflt:v.trim(); }
    private static int sysInt(String name,int dflt){ try{ return Integer.parseInt(System.getProperty(name,String.valueOf(dflt)).trim()); }catch(Exception e){ throw new AssertionError("bad int property "+name+"="+System.getProperty(name)); } }
    private static float sysFloat(String name,float dflt){ try{ return Float.parseFloat(System.getProperty(name,String.valueOf(dflt)).trim()); }catch(Exception e){ throw new AssertionError("bad float property "+name+"="+System.getProperty(name)); } }
    private static String rangeStr(int lo,int hi){ return lo+".."+hi; }
    private static net.ccbluex.liquidbounce.config.Value<?> rawVal(Module m,String name){
        Object val=m.getValue(name); check(val!=null,"module "+m.getName(false)+" missing value "+name);
        return (net.ccbluex.liquidbounce.config.Value<?>)val;
    }
    private static void setIntRange(Module m,String name,int lo,int hi) throws Exception{
        onClient(()->{
            net.ccbluex.liquidbounce.config.Value<?> val=rawVal(m,name);
            @SuppressWarnings({"unchecked","rawtypes"}) net.ccbluex.liquidbounce.config.Value raw=val;
            Object range;
            try{
                Class<?> rc=Class.forName("kotlin.ranges.IntRange");
                java.lang.reflect.Constructor<?> c=rc.getConstructor(int.class,int.class); range=c.newInstance(lo,hi);
            }catch(Exception e){ throw new AssertionError("IntRange ctor missing for "+name,e); }
            if(raw.getExcluded()) raw.setValue(range); else raw.set(range,false);
            Object got=raw.getValue();
            check(rangeStr(lo,hi).equals(String.valueOf(got)),"setRange "+name+": wanted "+rangeStr(lo,hi)+" got "+got);
        });
    }
    private static void tellyResearchGuards() throws Exception{
        Module sp=(Module)(Object)Sprint.INSTANCE; Module sc=(Module)(Object)Scaffold.INSTANCE;
        setVal(sp,"Mode",sysStr("fdp.smoke.telly.sprintModeKind","Vanilla")); setVal(sp,"NoPackets",false); setVal(sp,"OnlyOnSprintPress",false);
        setVal(sp,"AllDirections",sysBool("fdp.smoke.telly.allDirections",false)); setVal(sp,"JumpDirections",sysBool("fdp.smoke.telly.jumpDirections",false));
        setVal(sp,"AntiCheatSprint",sysBool("fdp.smoke.telly.anticheatSprint",true)); setVal(sp,"Blindness",false); setVal(sp,"Food",false); setVal(sp,"UsingItem",false); setVal(sp,"Inventory",false); setVal(sp,"CheckServerSide",false);
        setVal(sc,"Eagle","Off");
        setVal(sc,"SprintMode",sysStr("fdp.smoke.telly.scaffoldSprintMode","Normal")); setVal(sc,"Sprint",true);
        setVal(sc,"AlignJumpImpulseToPacketYaw",sysBool("fdp.smoke.telly.alignJumpImpulseToPacketYaw",true));
        setRotVal("MovementCorrection",sysStr("fdp.smoke.telly.movementCorrection","Silent"));
        setRotVal("Rotations",true);
        setIntRange(sc,"TicksUntilRotation",sysInt("fdp.smoke.telly.ticksUntilRotation",3),sysInt("fdp.smoke.telly.ticksUntilRotation",3));
        setIntRange(sc,"JumpTicksRange",sysInt("fdp.smoke.telly.jumpTicks",0),sysInt("fdp.smoke.telly.jumpTicks",0));
        setVal(sc,"RotationTiming",sysStr("fdp.smoke.telly.rotationTiming","Normal"));
        setRotVal("ApplyServerSide",sysBool("fdp.smoke.telly.applyServerSide",true));
    }
    private static JsonObject snapshotTellyConfig() throws Exception{
        final JsonObject o=new JsonObject();
        onClient(()->{
            Module sp=(Module)(Object)Sprint.INSTANCE; Module sc=(Module)(Object)Scaffold.INSTANCE;
            o.addProperty("sprintModeKind",String.valueOf(rawVal(sp,"Mode").getValue()));
            o.addProperty("noPackets",Boolean.TRUE.equals(rawVal(sp,"NoPackets").getValue()));
            o.addProperty("onlyOnSprintPress",Boolean.TRUE.equals(rawVal(sp,"OnlyOnSprintPress").getValue()));
            o.addProperty("allDirections",Boolean.TRUE.equals(rawVal(sp,"AllDirections").getValue()));
            o.addProperty("jumpDirections",Boolean.TRUE.equals(rawVal(sp,"JumpDirections").getValue()));
            o.addProperty("anticheatSprint",Boolean.TRUE.equals(rawVal(sp,"AntiCheatSprint").getValue()));
            o.addProperty("scaffoldSprintMode",String.valueOf(rawVal(sc,"SprintMode").getValue()));
            o.addProperty("sprint",Boolean.TRUE.equals(rawVal(sc,"Sprint").getValue()));
            o.addProperty("alignJumpImpulseToPacketYaw",Boolean.TRUE.equals(rawVal(sc,"AlignJumpImpulseToPacketYaw").getValue()));
            o.addProperty("scaffoldMode",String.valueOf(rawVal(sc,"ScaffoldMode").getValue()));
            o.addProperty("eagle",String.valueOf(rawVal(sc,"Eagle").getValue()));
            o.addProperty("ticksUntilRotation",String.valueOf(rawVal(sc,"TicksUntilRotation").getValue()));
            o.addProperty("rotationTiming",String.valueOf(rawVal(sc,"RotationTiming").getValue()));
            o.addProperty("jumpTicksRange",String.valueOf(rawVal(sc,"JumpTicksRange").getValue()));
            o.addProperty("safeWalk",Boolean.TRUE.equals(rawVal(sc,"SafeWalk").getValue()));
            o.addProperty("airSafe",Boolean.TRUE.equals(rawVal(sc,"AirSafe").getValue()));
            Object mcVal=null;
            try{ java.lang.reflect.Method m=Scaffold.class.getMethod("access$getOptions$p"); RotationSettingsWithRotationModes oo=(RotationSettingsWithRotationModes)m.invoke(null); mcVal=oo.getModernMovementCorrectionValue().getValue(); o.addProperty("rotations",Boolean.TRUE.equals(oo.getRotationsValue().getValue())); }catch(Exception e){ throw new RuntimeException(e); }
            o.addProperty("movementCorrection",String.valueOf(mcVal));
            try{ java.lang.reflect.Method m=Scaffold.class.getMethod("access$getOptions$p"); RotationSettingsWithRotationModes oo=(RotationSettingsWithRotationModes)m.invoke(null); o.addProperty("applyServerSide",Boolean.TRUE.equals(oo.getApplyServerSideValue().getValue())); }catch(Exception e){ throw new RuntimeException(e); }
            o.addProperty("timerSpeed",mc.timer.timerSpeed);
        });
        return o;
    }
    private static void setKey(KeyBinding k,boolean down){ KeyBinding.setKeyBindState(k.getKeyCode(),down); k.pressed=down; }
    private static void releaseKeys() throws Exception{ onClient(()->{ KeyBinding.unPressAllKeys(); setKey(mc.gameSettings.keyBindForward,false); setKey(mc.gameSettings.keyBindJump,false); setKey(mc.gameSettings.keyBindSprint,false); setKey(mc.gameSettings.keyBindSneak,false); }); }
    // Pending C08 candidates awaiting client-world verification at next-move boundary (see recordPacket). C08 alone never fabricates a block record.
    private static final java.util.List<JsonObject> pendingBlocks=new java.util.ArrayList<>();
    private static void flushPendingBlocksBeforeMove(){
        if(pendingBlocks.isEmpty()) return;
        java.util.List<JsonObject> snap;
        synchronized(pendingBlocks){ snap=new java.util.ArrayList<>(pendingBlocks); pendingBlocks.clear(); }
        try{
            net.minecraft.world.World w=mc.theWorld; if(w==null){ for(JsonObject q:snap){ q.addProperty("clientPredicted",false); } return; }
            for(JsonObject q:snap){
                int tx=q.get("x").getAsInt(), ty=q.get("y").getAsInt(), tz=q.get("z").getAsInt();
                boolean stone=w.getBlockState(new net.minecraft.util.BlockPos(tx,ty,tz)).getBlock()==net.minecraft.init.Blocks.stone;
                q.addProperty("clientPredicted",stone);
                if(stone) emit(q);
            }
        }catch(Exception e){ captureFailure=e; }
    }
    private static Packet<?>[] drainLog(){
        check(captureFailure==null,"pending-block capture failed: "+captureFailure);
        synchronized(LOG){ Packet<?>[] a=LOG.toArray(new Packet<?>[0]); LOG.clear(); return a; }
    }
    private static void recordPacket(Packet<?> p){
        synchronized(LOG){ LOG.add(p); }
        if(p instanceof C0BPacketEntityAction){
            C0BPacketEntityAction.Action a=((C0BPacketEntityAction)p).getAction();
            if(a==C0BPacketEntityAction.Action.START_SPRINTING||a==C0BPacketEntityAction.Action.STOP_SPRINTING){
                wireSprinting=a==C0BPacketEntityAction.Action.START_SPRINTING;
                JsonObject o=base("action"); o.addProperty("sprint",a==C0BPacketEntityAction.Action.START_SPRINTING); emit(o);
            }
        } else if(p instanceof C03PacketPlayer){
            if(awaitingReleaseMove){ releaseMoveSprinting=wireSprinting; awaitingReleaseMove=false; }
            flushPendingBlocksBeforeMove();
            C03PacketPlayer c=(C03PacketPlayer)p; JsonObject o=base("move");
            o.addProperty("x",c.x); o.addProperty("y",c.y); o.addProperty("z",c.z);
            o.addProperty("yaw",(double)c.yaw); o.addProperty("pitch",(double)c.pitch);
            o.addProperty("ground",c.onGround); o.addProperty("moving",c.isMoving()); o.addProperty("rotating",c.getRotating());
            o.addProperty("subtype",p.getClass().getSimpleName()); emit(o);
        } else if(p instanceof C08PacketPlayerBlockPlacement){
            C08PacketPlayerBlockPlacement c=(C08PacketPlayerBlockPlacement)p; JsonObject o=base("place");
            BlockPos bp=c.getPosition(); o.addProperty("x",bp.getX()); o.addProperty("y",bp.getY()); o.addProperty("z",bp.getZ());
            o.addProperty("dir",c.getPlacedBlockDirection()); emit(o);
            // "place" = CANDIDATE only (not accepted). Target derived here; a "block" record is emitted ONLY if the real client world actually contains stone at that target by the next C03 (flushPendingBlocksBeforeMove). Server acceptance remains separate: pollNewBlocks confirm count via assert.placedServerBlocks.
            try{
                net.minecraft.util.EnumFacing f=net.minecraft.util.EnumFacing.values()[c.getPlacedBlockDirection()];
                int tx=bp.getX()+f.getFrontOffsetX(), ty=bp.getY()+f.getFrontOffsetY(), tz=bp.getZ()+f.getFrontOffsetZ();
                o.addProperty("tx",tx); o.addProperty("ty",ty); o.addProperty("tz",tz);
                JsonObject b=base("block"); b.addProperty("x",tx); b.addProperty("y",ty); b.addProperty("z",tz); b.addProperty("block","stone"); b.addProperty("candidateFromC08",true); b.addProperty("viaDir",c.getPlacedBlockDirection());
                synchronized(pendingBlocks){ pendingBlocks.add(b); }
            }catch(Exception ignored2){}
        }
    }
    private static void installCapture() throws Exception{
        onClient(()->{
            try{
                NetHandlerPlayClient nh=mc.getNetHandler(); check(nh!=null,"no NetHandlerPlayClient");
                Field f=NetHandlerPlayClient.class.getDeclaredField("netManager"); f.setAccessible(true);
                netMgr=(NetworkManager)f.get(nh); check(netMgr!=null&&netMgr.channel()!=null,"no client channel");
                handler=new ChannelDuplexHandler(){
                    @Override public void write(ChannelHandlerContext ctx,Object msg,ChannelPromise pr) throws Exception{
                        if(msg instanceof Packet) recordPacket((Packet<?>)msg);
                        super.write(ctx,msg,pr);
                    }
                };
                if(netMgr.channel().pipeline().get("scaffold-probe")==null){
                    if(netMgr.channel().pipeline().get("encoder")!=null) netMgr.channel().pipeline().addAfter("encoder","scaffold-probe",handler);
                    else netMgr.channel().pipeline().addLast("scaffold-probe",handler);
                }
            }catch(AssertionError e){ throw e; }catch(Exception e){ throw new RuntimeException(e); }
        });
        check(handler!=null,"capture handler not installed");
    }
    private static void removeCapture(){
        try{ if(netMgr!=null&&netMgr.channel()!=null&&netMgr.channel().pipeline().get("scaffold-probe")!=null) netMgr.channel().pipeline().remove("scaffold-probe"); }catch(Exception e){ System.err.println("[ScaffoldSprintProbe] cleanup failed: "+e); }
        handler=null; netMgr=null;
    }
    private static void installJumpHook(){
        Function1<JumpEvent,Unit> fn=ev->{
            EntityPlayerSP p=mc.thePlayer;
            if(recordJumps&&p!=null){
                if(ev.getEventState()==EventState.PRE){ pendPreSprint=p.isSprinting(); pendPreGround=p.onGround; pendPreMx=p.motionX; pendPreMy=p.motionY; pendPreMz=p.motionZ; }
                else if(ev.getEventState()==EventState.POST){ synchronized(jumps){ jumps.add(new double[]{pendPreSprint?1:0,pendPreGround?1:0,pendPreMx,pendPreMy,pendPreMz,p.motionX,p.motionY,p.motionZ}); } }
            }
            if(ev.getEventState()==EventState.POST) cancelPostHits++;
            if(!cancelJumpArmed){ return Unit.INSTANCE; }
            if(ev.getEventState()==EventState.PRE){
                if(p!=null&&cancelPreHits==0){ cancelPreMx=p.motionX; cancelPreMz=p.motionZ; cancelPreMy=p.motionY; }
                ev.cancelEvent(); cancelPreHits++;
            }
            return Unit.INSTANCE;
        };
        jumpHook=new EventHook<>(JUMP_OWNER,true,(byte)100,fn);
        EventManager.INSTANCE.registerEventHook(JumpEvent.class,jumpHook);
    }
    private static void removeJumpHook(){ if(jumpHook!=null){ EventManager.INSTANCE.unregisterEventHook(JumpEvent.class,jumpHook); jumpHook=null; } }
    // --- Platform fixture: 7x2 stone slab at y=64 top, air below/around for placement targets.
    private static final int PY=64;
    private static List<BlockPos> fixturePlatform(double cx,double cz){
        List<BlockPos> blocks=new ArrayList<>(40);
        for(int x=(int)Math.floor(cx)-2;x<=(int)Math.floor(cx)+2;x++) for(int z=(int)Math.round(cz)-1;z<=(int)Math.round(cz)+6;z++) blocks.add(new BlockPos(x,PY,z));
        return blocks;
    }
    private static Set<String> platformKeySet(double cx,double cz){
        Set<String> keys=new HashSet<>();
        for(BlockPos p:fixturePlatform(cx,cz)) keys.add(p.getX()+","+p.getY()+","+p.getZ());
        return keys;
    }
    private static void setupPlatform(final double cx,final double cz) throws Exception{
        caseCx=cx; caseCz=cz; confirmedPlaced=0; baselineBlocks=platformKeySet(cx,cz);
        onServer(()->{
            WorldServer ws=mc.getIntegratedServer().worldServerForDimension(0);
            // yaw180 forward = -Z (MC: yaw180 faces -Z... verified by trace yaw0 bug aside, standard: 0=+Z/north? MC yaw: 0 south(+Z),180 north(-Z)). Platform BEHIND/UNDER start only (z cz-1..cz+6 relative to round(cz)); volume AHEAD (-Z, z<cz-1) cleared to air at all y so findBlock's direct target BlockPos(player).down() is replaceable -> search() finds leading-edge seam. No terrain below lane.
            int xScan=Math.max(8,caseXScan);
            Set<BlockPos> fixtureBlocks=new HashSet<>(fixturePlatform(cx,cz));
            for(int x=(int)Math.floor(cx)-xScan;x<=(int)Math.floor(cx)+xScan;x++)
              for(int y=PY-8;y<=PY+2;y++)
                for(int z=(int)Math.floor(cz)-caseScanAhead;z<=(int)Math.floor(cz)+8;z++){
                    BlockPos p=new BlockPos(x,y,z);
                    boolean plat=fixtureBlocks.contains(p);
                    ws.setBlockState(p, plat?Blocks.stone.getDefaultState():Blocks.air.getDefaultState(),2);
                }
            EntityPlayerMP mp=null;
            for(EntityPlayerMP e: mc.getIntegratedServer().getConfigurationManager().playerEntityList) mp=e;
            check(mp!=null,"no server player");
            InventoryPlayer inv=mp.inventory; inv.currentItem=0; inv.inventoryChanged=true;
            for(int i=0;i<9;i++) inv.mainInventory[i]=new ItemStack(Blocks.stone,64);
            mp.sendSlotContents(mp.openContainer,0,inv.mainInventory[0]);
            if(mp.playerNetServerHandler!=null) mp.playerNetServerHandler.setPlayerLocation(cx,PY+1.01,cz,180f,82f); else mp.setPositionAndUpdate(cx,PY+1.01,cz);
            mp.motionX=0; mp.motionY=0; mp.motionZ=0; mp.fallDistance=0;
            mp.capabilities.disableDamage=true; mp.setHealth(mp.getMaxHealth()); if(mp.isDead) mp.respawnPlayer();
        });
        onClient(()->{
            EntityPlayerSP p=mc.thePlayer; check(p!=null,"no client player");
            p.setPosition(cx,PY+1.01,cz); p.motionX=0; p.motionY=0; p.motionZ=0; p.fallDistance=0;
            p.rotationYaw=180f; p.rotationPitch=82f; p.rotationYawHead=180f; p.prevRotationYaw=180f; p.prevRotationPitch=82f;
            p.inventory.currentItem=0;
            for(int i=0;i<9;i++) if(p.inventory.mainInventory[i]==null) p.inventory.mainInventory[i]=new ItemStack(Blocks.stone,64);
            p.inventory.mainInventory[0]=new ItemStack(Blocks.stone,64);
            p.capabilities.disableDamage=true; p.setHealth(p.getMaxHealth()); if(p.isDead) p.respawnPlayer();
            // Close death screen if present (respawn already requested above via respawnPlayer when dead).
            if(mc.currentScreen!=null&&mc.currentScreen.getClass().getSimpleName().contains("Death")) mc.thePlayer.respawnPlayer();
        });
        awaitTicks(3);
        // Chunk settle: wait until client sees platform stone at feet and yaw settled (fresh teleport per case).
        { long dl2=System.currentTimeMillis()+8000; boolean chunk=false;
          while(System.currentTimeMillis()<dl2){ final boolean[] ok=new boolean[1];
            try{ onClient(()->{ ok[0]=mc.theWorld!=null&&mc.theWorld.getBlockState(new BlockPos((int)Math.floor(cx),PY,(int)Math.floor(cz))).getBlock()==Blocks.stone&&mc.thePlayer.onGround; }); }catch(Exception e){ break; }
            if(ok[0]){ chunk=true; break; } Thread.sleep(150); }
          check(chunk,"chunk/platform did not settle at fixture (client stone+onGround)"); }
        // Wait for the server S08 teleport to settle in the client (previous run: local yaw reset to 0 -> moved +Z off-fixture). Poll real client yaw/pitch + server position until stable.
        { long dl=System.currentTimeMillis()+6000; boolean settled=false;
          while(System.currentTimeMillis()<dl){ final float[] yy=new float[2]; try{ onClient(()->{ yy[0]=mc.thePlayer.rotationYaw; yy[1]=mc.thePlayer.rotationPitch; }); }catch(Exception e){ break; }
            if(Math.abs(wrap180(yy[0]-180f))<5f){ settled=true; break; } Thread.sleep(100); }
          check(settled,"fixture teleport did not settle at yaw180 (server S08 not acknowledged)");
        }
    }
    private static JsonArray platformBlocks(double cx,double cz){
        JsonArray a=new JsonArray();
        for(BlockPos p:fixturePlatform(cx,cz)){
            JsonArray b=new JsonArray(); b.add(new com.google.gson.JsonPrimitive(p.getX())); b.add(new com.google.gson.JsonPrimitive(p.getY())); b.add(new com.google.gson.JsonPrimitive(p.getZ())); b.add(new com.google.gson.JsonPrimitive("stone")); a.add(b);
        }
        return a;
    }
    private static void emitBegin(double cx,double cz){
        drainLog(); // exclude fixture/teleport packets from case LOG
        onClientSyncBegin(cx,cz);
    }
    private static double[] clientPosYawPitchGroundSprint(){
        EntityPlayerSP p=mc.thePlayer; check(p!=null,"no player in begin");
        return new double[]{p.posX,p.posY,p.posZ,p.rotationYaw,p.rotationPitch,p.onGround?1:0,p.isSprinting()?1:0,p.motionX,p.motionY,p.motionZ};
    }
    private static void onClientSyncBegin(double cx,double cz){
        try{ onClient(()->{ double[] v=clientPosYawPitchGroundSprint(); JsonObject o=base("begin"); o.addProperty("x",v[0]); o.addProperty("y",v[1]); o.addProperty("z",v[2]); o.addProperty("yaw",v[3]); o.addProperty("pitch",v[4]); o.addProperty("ground",v[5]!=0); o.addProperty("sprint",v[6]!=0); o.addProperty("motionX",v[7]); o.addProperty("motionY",v[8]); o.addProperty("motionZ",v[9]); o.add("blocks",platformBlocks(cx,cz)); if(beginExtra!=null){ for(java.util.Map.Entry<String,com.google.gson.JsonElement> e:beginExtra.entrySet()) o.add(e.getKey(),e.getValue()); } emit(o); }); }catch(Exception e){ throw new RuntimeException(e); }
    }
    // Baseline = fixture platform set; emits one confirmed "block" record per new server stone (polled during case, before end).
    private static synchronized int pollNewBlocks() throws Exception{
        if(baselineBlocks==null) baselineBlocks=platformKeySet(caseCx,caseCz);
        final List<String> fresh=new ArrayList<>();
        onServer(()->{ WorldServer ws=mc.getIntegratedServer().worldServerForDimension(0);
            for(int x=(int)Math.floor(caseCx)-caseXScan;x<=(int)Math.floor(caseCx)+caseXScan;x++) for(int y=PY-2;y<=PY+2;y++) for(int z=(int)Math.round(caseCz)-caseScanAhead;z<=(int)Math.round(caseCz)+8;z++){
                BlockPos p=new BlockPos(x,y,z); if(ws.getBlockState(p).getBlock()==Blocks.stone){ String k=x+","+y+","+z; if(!baselineBlocks.contains(k)) fresh.add(k); }
            }});
        // Confirm-only: trace block records come from client-world-verified pending C08 candidates at next-move boundary; server confirms here never entered the chronological stream (they would stamp up to 5 ticks late).
        for(String k:fresh){ baselineBlocks.add(k); confirmedPlaced++; }
        return confirmedPlaced;
    }
    private static void awaitWithPoll(int total) throws Exception{ int left=total; while(left>0){ int n=Math.min(5,left); awaitTicks(n); left-=n; pollNewBlocks(); } }
    private static void assertScaffoldFixture() throws Exception{
        onClient(()->{
            Module s=(Module)(Object)Scaffold.INSTANCE;
            check(s.getState(),"Scaffold not active (state=false) handleEvents="+s.handleEvents());
            check(s.handleEvents(),"Scaffold handleEvents=false while active");
            EntityPlayerSP p=mc.thePlayer; check(p!=null,"no player for fixture assert");
            net.minecraft.item.ItemStack held=p.getHeldItem();
            check(p.inventory.mainInventory[0]!=null&&p.inventory.mainInventory[0].getItem() instanceof net.minecraft.item.ItemBlock,"slot0 not a block stack");
            check(held!=null&&net.minecraft.item.Item.getIdFromItem(held.getItem())==net.minecraft.item.Item.getIdFromItem(net.minecraft.item.Item.getItemFromBlock(net.minecraft.init.Blocks.stone)),"held item is not stone slot0 (held="+(held==null?"null":held.getItem())+")");
        });
    }
    private static void emitEnd(int ticksRun,boolean ok,String extra){
        JsonObject o=base("end"); o.addProperty("ticks",ticksRun); o.addProperty("ok",ok); if(extra!=null) o.addProperty("note",extra); emit(o);
    }
    private static void disableScaffoldClient() throws Exception{
        onClient(()->{ Module s=(Module)(Object)Scaffold.INSTANCE; if(s.getState()) s.setState(false); });
        awaitTicks(1);
    }
    private static void runSprintCombo(String mode,boolean align,double cx,double cz) throws Exception{
        caseName="sprint-"+mode+"-align"+(align?"On":"Off"); drainLog();
        sprintGuardsOff();
        setVal((Module)(Object)Scaffold.INSTANCE,"SprintMode",mode);
        setVal((Module)(Object)Scaffold.INSTANCE,"AlignJumpImpulseToPacketYaw",align);
        setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Normal");
        setVal((Module)(Object)Scaffold.INSTANCE,"Sprint",true);
        setupPlatform(cx,cz); emitBegin(cx,cz);
        int t0=ticks();
        onClient(()->{ Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
        assertScaffoldFixture();
        try{
            onClient(()->{ setKey(mc.gameSettings.keyBindForward,true); setKey(mc.gameSettings.keyBindJump,true); });
            awaitWithPoll(20);
            onClient(()->{ setKey(mc.gameSettings.keyBindJump,false); });
            awaitWithPoll(10);
            releaseKeys();
            awaitTicks(5); pollNewBlocks();
        } finally { disableScaffoldClient(); }
        int ran=ticks()-t0;
        Packet<?>[] pk=drainLog();
        int moves=0,starts=0,stops=0,c08=0;
        boolean lastGround=false,seenGround=false,seenAir=false,first=true;
        int startOnGround=0,startInAir=0,stopOnGround=0,stopInAir=0;
        boolean groundToAirStop=false;
        for(Packet<?> p:pk){
            if(p instanceof C03PacketPlayer){ moves++; C03PacketPlayer c=(C03PacketPlayer)p; lastGround=c.onGround; if(c.onGround) seenGround=true; else seenAir=true; first=false; }
            else if(p instanceof C0BPacketEntityAction){ C0BPacketEntityAction.Action a=((C0BPacketEntityAction)p).getAction();
                if(first) continue;
                if(a==C0BPacketEntityAction.Action.START_SPRINTING){ starts++; if(lastGround) startOnGround++; else startInAir++; }
                else if(a==C0BPacketEntityAction.Action.STOP_SPRINTING){ stops++; if(lastGround) stopOnGround++; else { stopInAir++; if(startOnGround>0) groundToAirStop=true; } }
            } else if(p instanceof C08PacketPlayerBlockPlacement) c08++;
        }
        check(moves>=20,"only "+moves+" C03 moves");
        check(seenGround&&seenAir,"sprint combo never traversed both ground/air ground="+seenGround+" air="+seenAir);
        // Placement is owned by dedicated telly/seam cases; combos assert sprint/position semantics only (never fabricate blocks to pass here).
        if("Normal".equals(mode)) check(starts>=1,"expected START_SPRINTING for Normal starts="+starts);
        if("MotionSprint".equals(mode)){ check(starts>=1,"expected START_SPRINTING for MotionSprint starts="+starts); if(c08>=1) check(stops>=1,"expected STOP_SPRINTING suppression after placement for MotionSprint stops="+stops+" placed="+confirmedPlaced); }
        if("OnlyOnGround".equals(mode)){ check(startOnGround>=1||startInAir>=1,"OnlyOnGround produced no matched START"); check(startInAir==0,"OnlyOnGround START while airborne startInAir="+startInAir); check(groundToAirStop||stopInAir>=1||stops>=1,"OnlyOnGround never stopped sprint in/air transition stops="+stops+" stopInAir="+stopInAir); }
        if("OnlyInAir".equals(mode)){ check(startInAir>=1||starts>=1,"OnlyInAir produced no START"); check(startInAir>=1,"OnlyInAir no airborne START startOnGround="+startOnGround+" startInAir="+startInAir); }
        JsonObject o=base("assert"); o.addProperty("sprintGuards","disabled-fixture"); o.addProperty("mode",mode); o.addProperty("align",align); o.addProperty("moves",moves); o.addProperty("starts",starts); o.addProperty("stops",stops); o.addProperty("startOnGround",startOnGround); o.addProperty("startInAir",startInAir); o.addProperty("stopOnGround",stopOnGround); o.addProperty("stopInAir",stopInAir); o.addProperty("c08",c08); o.addProperty("placedServerBlocks",confirmedPlaced); emit(o);
        emitEnd(ran,true,"c08="+c08+" placed="+confirmedPlaced+" starts="+starts+" stops="+stops);
    }
    private static void runJumpCancel(double cx,double cz) throws Exception{
        caseName="jump-cancel"; drainLog(); cancelPreHits=0; cancelPostHits=0; cancelPreMx=cancelPreMz=cancelPreMy=Double.NaN;
        sprintGuardsOff();
        setVal((Module)(Object)Scaffold.INSTANCE,"SprintMode","Normal"); setVal((Module)(Object)Scaffold.INSTANCE,"AlignJumpImpulseToPacketYaw",true); setVal((Module)(Object)Scaffold.INSTANCE,"Sprint",true); setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Normal");
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
        onClient(()->{ setKey(mc.gameSettings.keyBindForward,true); });
        awaitTicks(8);
        final double[] before=new double[3]; final double[] after=new double[3]; final int[] postsBefore=new int[1];
        cancelJumpArmed=true;
        onClient(()->{ EntityPlayerSP p=mc.thePlayer; before[0]=p.motionX; before[1]=p.motionY; before[2]=p.motionZ; postsBefore[0]=cancelPostHits; p.jump(); after[0]=p.motionX; after[1]=p.motionY; after[2]=p.motionZ; });
        cancelJumpArmed=false;
        check(cancelPreHits>=1,"real jump() never delivered cancelled JumpEvent PRE hits="+cancelPreHits);
        check(Math.abs(after[0]-before[0])<1e-9&&Math.abs(after[2]-before[2])<1e-9,"cancelled jump changed horizontal motion before=["+before[0]+","+before[2]+"] after=["+after[0]+","+after[2]+"]");
        check(Math.abs(after[1]-before[1])<1e-9,"cancelled jump changed motionY before="+before[1]+" after="+after[1]+" preY="+cancelPreMy);
        check(cancelPostHits==postsBefore[0],"cancelled jump fired POST postsBefore="+postsBefore[0]+" now="+cancelPostHits);
        releaseKeys(); disableScaffoldClient();
        JsonObject o=base("assert"); o.addProperty("cancelPreHits",cancelPreHits); o.addProperty("cancelPostHits",cancelPostHits); o.addProperty("preMx",cancelPreMx); o.addProperty("preMz",cancelPreMz); o.addProperty("beforeMx",before[0]); o.addProperty("afterMx",after[0]); o.addProperty("beforeMz",before[2]); o.addProperty("afterMz",after[2]); emit(o);
        emitEnd(ticks()-t0,true,"cancelPreHits="+cancelPreHits);
    }
    private static float[] rotOf(Rotation r){ return r==null?null:new float[]{r.getYaw(),r.getPitch()}; }
    private static float wrap180(float a){ a%=360f; if(a>=180f) a-=360f; if(a<-180f) a+=360f; return a; }
    private static void runDisableMidairChangeLook(double cx,double cz) throws Exception{
        caseName="disable-midair-changeLook"; drainLog(); sprintGuardsOff();
        setRotVal("MovementCorrection","ChangeLook");
        setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Normal"); setVal((Module)(Object)Scaffold.INSTANCE,"Sprint",true); setVal((Module)(Object)Scaffold.INSTANCE,"SprintMode","Normal");
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
        onClient(()->{ setKey(mc.gameSettings.keyBindForward,true); setKey(mc.gameSettings.keyBindJump,true); });
        long dl=System.currentTimeMillis()+8000; boolean air=false;
        while(System.currentTimeMillis()<dl){ final boolean[] g=new boolean[1]; onClient(()->g[0]=mc.thePlayer.onGround); if(!g[0]){air=true;break;} Thread.sleep(30); }
        check(air,"never airborne for disable test");
        onClient(()->{ setKey(mc.gameSettings.keyBindJump,false); });
        final float[][] snaps=new float[2][]; final float[][] after=new float[2][]; final Object[] rotAfter=new Object[1]; final boolean[] stateAfter=new boolean[1];
        // Snapshot + disable + re-snapshot atomically in ONE client task: awaiting a tick between would let legit rotation packets rewrite actualServerRotation.
        onClient(()->{ RotationUtils u=RotationUtils.INSTANCE; snaps[0]=rotOf(u.getActualServerRotation()); snaps[1]=rotOf(u.getServerRotation());
            Module s=(Module)(Object)Scaffold.INSTANCE; if(s.getState()) s.setState(false);
            stateAfter[0]=s.getState();
            rotAfter[0]=u.getCurrentRotation();
            after[0]=rotOf(u.getActualServerRotation()); after[1]=rotOf(u.getServerRotation()); });
        check(!stateAfter[0],"Scaffold still active after setState(false) in disable snapshot");
        check(rotAfter[0]==null,"currentRotation not released after Scaffold disable midair");
        if(snaps[0]!=null&&after[0]!=null) check(Math.abs(snaps[0][0]-after[0][0])<1e-6&&Math.abs(snaps[0][1]-after[0][1])<1e-6,"actualServerRotation rewritten by disable: before yaw="+snaps[0][0]+" after="+after[0][0]);
        releaseKeys(); awaitTicks(3);
        JsonObject o=base("assert"); o.addProperty("movementCorrection","ChangeLook"); if(snaps[0]!=null){ o.addProperty("actualYawBefore",snaps[0][0]); } if(after[0]!=null) o.addProperty("actualYawAfter",after[0][0]); emit(o);
        emitEnd(ticks()-t0,true,"currentRotationReleased=true");
    }
    private static void runTellyHeld(double cx,double cz,boolean heldJump) throws Exception{
        caseName=heldJump?"telly-heldjump":"telly-auto"; drainLog(); sprintGuardsOff();
        setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Telly"); setVal((Module)(Object)Scaffold.INSTANCE,"Sprint",true); setVal((Module)(Object)Scaffold.INSTANCE,"SprintMode","Normal"); setVal((Module)(Object)Scaffold.INSTANCE,"AlignJumpImpulseToPacketYaw",false);
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
        assertScaffoldFixture();
        onClient(()->{ setKey(mc.gameSettings.keyBindForward,true); if(heldJump) setKey(mc.gameSettings.keyBindJump,true); });
        awaitWithPoll(35);
        releaseKeys(); awaitTicks(3); pollNewBlocks(); disableScaffoldClient();
        Packet<?>[] pk=drainLog(); int moves=0,airMoves=0,c08=0; for(Packet<?> p:pk){ if(p instanceof C03PacketPlayer){moves++; if(!((C03PacketPlayer)p).onGround) airMoves++;} else if(p instanceof C08PacketPlayerBlockPlacement) c08++; }
        check(moves>=20,"telly moves="+moves);
        check(airMoves>0,"telly produced no airborne C03 (auto="+(!heldJump)+")");
        check(confirmedPlaced>=1,"telly no confirmed server placement c08="+c08);
        JsonObject o=base("assert"); o.addProperty("heldJump",heldJump); o.addProperty("moves",moves); o.addProperty("airMoves",airMoves); o.addProperty("c08",c08); o.addProperty("placedServerBlocks",confirmedPlaced); emit(o);
        emitEnd(ticks()-t0,true,"airMoves="+airMoves+" placed="+confirmedPlaced);
    }
    private static int sprintActionCount(Packet<?>[] packets,C0BPacketEntityAction.Action action){
        int count=0;
        for(Packet<?> packet:packets) if(packet instanceof C0BPacketEntityAction&&((C0BPacketEntityAction)packet).getAction()==action) count++;
        return count;
    }
    private static void runSprintSingleWriter(double cx,double cz) throws Exception{
        caseName="sprint-single-writer"; drainLog(); releaseKeys(); disableScaffoldClient();
        Module sprint=(Module)(Object)Sprint.INSTANCE, scaffold=(Module)(Object)Scaffold.INSTANCE, antiHunger=(Module)(Object)AntiHunger.INSTANCE;
        setVal(sprint,"Mode","Vanilla"); setVal(sprint,"NoPackets",false); setVal(sprint,"OnlyOnSprintPress",false);
        setVal(sprint,"AllDirections",true); setVal(sprint,"JumpDirections",false); setVal(sprint,"AntiCheatSprint",false);
        setVal(sprint,"Blindness",false); setVal(sprint,"Food",false); setVal(sprint,"UsingItem",false); setVal(sprint,"Inventory",false);
        setVal(scaffold,"Sprint",false); setVal(scaffold,"Eagle","Off");
        onClient(()->{ if(sprint.getState()) sprint.setState(false); if(scaffold.getState()) scaffold.setState(false); if(antiHunger.getState()) antiHunger.setState(false); });
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ sprint.setState(true); antiHunger.setState(true); setKey(mc.gameSettings.keyBindForward,true); });
        awaitTicks(4);
        Packet<?>[] fakeSprint=drainLog();
        int fakeStarts=sprintActionCount(fakeSprint,C0BPacketEntityAction.Action.START_SPRINTING);
        int fakeStops=sprintActionCount(fakeSprint,C0BPacketEntityAction.Action.STOP_SPRINTING);
        final boolean[] localSprint=new boolean[1]; onClient(()->localSprint[0]=mc.thePlayer.isSprinting());
        check(antiHunger.handleEvents()&&localSprint[0],"fake-sprint fixture inactive or local sprint lost");
        check(fakeStarts==0&&fakeStops==0,"fake-sprint emitted sprint transitions START="+fakeStarts+" STOP="+fakeStops);

        onClient(()->antiHunger.setState(false)); awaitTicks(3);
        Packet<?>[] normalStart=drainLog();
        int starts=sprintActionCount(normalStart,C0BPacketEntityAction.Action.START_SPRINTING);
        int stops=sprintActionCount(normalStart,C0BPacketEntityAction.Action.STOP_SPRINTING);
        check(starts==1&&stops==0,"ordinary start must serialize once START="+starts+" STOP="+stops);

        onClient(()->setKey(mc.gameSettings.keyBindForward,false)); awaitTicks(3);
        Packet<?>[] normalStop=drainLog();
        int finalStops=sprintActionCount(normalStop,C0BPacketEntityAction.Action.STOP_SPRINTING);
        check(sprintActionCount(normalStop,C0BPacketEntityAction.Action.START_SPRINTING)==0&&finalStops==1,"ordinary stop must serialize once STOP="+finalStops);
        setVal(sprint,"NoPackets",true);
        onClient(()->setKey(mc.gameSettings.keyBindForward,true)); awaitTicks(3);
        Packet<?>[] noPackets=drainLog();
        final boolean[] cachedSprint=new boolean[1]; onClient(()->cachedSprint[0]=mc.thePlayer.serverSprintState);
        check(sprintActionCount(noPackets,C0BPacketEntityAction.Action.START_SPRINTING)==0&&sprintActionCount(noPackets,C0BPacketEntityAction.Action.STOP_SPRINTING)==0,"NoPackets emitted sprint transitions");
        check(!cachedSprint[0],"NoPackets advanced the server sprint mirror without a packet");

        setVal(sprint,"NoPackets",false); awaitTicks(3);
        Packet<?>[] recovered=drainLog();
        int recoveredStarts=sprintActionCount(recovered,C0BPacketEntityAction.Action.START_SPRINTING);
        check(recoveredStarts==1&&sprintActionCount(recovered,C0BPacketEntityAction.Action.STOP_SPRINTING)==0,"NoPackets recovery must serialize one START="+recoveredStarts);

        setVal(sprint,"NoPackets",true);
        onClient(()->setKey(mc.gameSettings.keyBindForward,false)); awaitTicks(3);
        Packet<?>[] suppressedStop=drainLog();
        onClient(()->cachedSprint[0]=mc.thePlayer.serverSprintState);
        check(sprintActionCount(suppressedStop,C0BPacketEntityAction.Action.START_SPRINTING)==0&&sprintActionCount(suppressedStop,C0BPacketEntityAction.Action.STOP_SPRINTING)==0,"NoPackets emitted a suppressed STOP");
        check(cachedSprint[0],"NoPackets cleared the server sprint mirror without a packet");

        setVal(sprint,"NoPackets",false); awaitTicks(3);
        Packet<?>[] recoveredStop=drainLog();
        int recoveredStops=sprintActionCount(recoveredStop,C0BPacketEntityAction.Action.STOP_SPRINTING);
        check(recoveredStops==1&&sprintActionCount(recoveredStop,C0BPacketEntityAction.Action.START_SPRINTING)==0,"NoPackets recovery STOP must serialize once="+recoveredStops);
        JsonObject a=base("assert"); a.addProperty("fakeSprintStarts",fakeStarts); a.addProperty("fakeSprintStops",fakeStops); a.addProperty("normalStarts",starts); a.addProperty("normalStops",finalStops); a.addProperty("noPacketsStopMirror",cachedSprint[0]); a.addProperty("recoveredStarts",recoveredStarts); a.addProperty("recoveredStops",recoveredStops); emit(a);
        emitEnd(ticks()-t0,true,"fake=0/0 normal="+starts+"/"+finalStops+" recovery="+recoveredStarts+"/"+recoveredStops);
        onClient(()->{ if(sprint.getState()) sprint.setState(false); });
    }
    private static void runDisabledSprintMotion(double cx,double cz) throws Exception{
        caseName="motion-sprint-module-off"; drainLog(); releaseKeys(); disableScaffoldClient(); sprintGuardsOff();
        Module sprint=(Module)(Object)Sprint.INSTANCE, scaffold=(Module)(Object)Scaffold.INSTANCE;
        setVal(sprint,"NoPackets",true);
        setVal(scaffold,"ScaffoldMode","Normal"); setVal(scaffold,"Sprint",true); setVal(scaffold,"SprintMode","MotionSprint");
        setRotVal("Rotations",false);
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ if(sprint.getState()) sprint.setState(false); scaffold.setState(true); setKey(mc.gameSettings.keyBindForward,true); });
        awaitTicks(2); drainLog();
        onClient(()->{
            EntityPlayerSP p=mc.thePlayer;
            check(!sprint.getState()&&p.isSprinting()&&p.serverSprintState,"disabled Sprint fixture not sprinting");
            BlockPos support=new BlockPos(p.posX,PY,p.posZ);
            check(mc.theWorld.getBlockState(support).getBlock()==Blocks.stone&&mc.theWorld.isAirBlock(support.north()),"MotionSprint support fixture not ready");
            try{
                java.lang.reflect.Method place=Scaffold.class.getDeclaredMethod("tryToPlaceBlock",ItemStack.class,BlockPos.class,net.minecraft.util.EnumFacing.class,net.minecraft.util.Vec3.class,boolean.class,kotlin.jvm.functions.Function0.class);
                place.setAccessible(true);
                boolean clicked=(Boolean)place.invoke(Scaffold.INSTANCE,p.getHeldItem(),support,net.minecraft.util.EnumFacing.NORTH,new net.minecraft.util.Vec3(support.getX()+0.5,PY+0.5,support.getZ()),false,(kotlin.jvm.functions.Function0<Unit>)()->Unit.INSTANCE);
                check(clicked,"real Scaffold placement failed");
            }catch(ReflectiveOperationException e){ throw new AssertionError(e); }
        });
        awaitTicks(3); pollNewBlocks();
        Packet<?>[] active=drainLog();
        int starts=sprintActionCount(active,C0BPacketEntityAction.Action.START_SPRINTING);
        int stops=sprintActionCount(active,C0BPacketEntityAction.Action.STOP_SPRINTING);
        check(confirmedPlaced>0,"real Scaffold placement was not confirmed by server");
        check(stops>0,"disabled Sprint with saved NoPackets lost MotionSprint STOP="+stops);
        releaseKeys(); awaitTicks(3); disableScaffoldClient(); setRotVal("Rotations",true);
        JsonObject a=base("assert"); a.addProperty("starts",starts); a.addProperty("stops",stops); a.addProperty("placedServerBlocks",confirmedPlaced); emit(a);
        emitEnd(ticks()-t0,true,"starts="+starts+" stops="+stops+" placed="+confirmedPlaced);
        setVal(sprint,"NoPackets",false);
    }

    // Telly-only research scenarios (fdp.smoke.probe=telly). Repeatable sustained sprint-jump bridge:
    // --- Telly-only research scenarios (fdp.smoke.probe=telly). Repeatable sustained sprint-jump bridge:
    // real Tick/JumpEvent/C03/C08, never mocked motion. Trajectory timer reported in begin (must be 1.0;
    // scheduling timer is restored to 1.0 before each case's jump recording starts).
    private static void setTimerSpeed(final float v) throws Exception{ onClient(()->{ mc.timer.timerSpeed=v; }); }
    private static double[] clientPositionYaw() throws Exception{
        final double[][] v=new double[1][];
        onClient(()->{ EntityPlayerSP p=mc.thePlayer; v[0]=new double[]{p.posX,p.posZ,p.rotationYaw}; });
        return v[0];
    }
    private static double pathTurnDegrees(double[] a,double[] b,double[] c,double endX,double endZ){
        double ax=b[0]-a[0],az=b[1]-a[1],bx=endX-c[0],bz=endZ-c[1];
        double al=Math.hypot(ax,az),bl=Math.hypot(bx,bz);
        if(al<1||bl<1) return 0;
        double cosine=(ax*bx+az*bz)/(al*bl);
        return Math.toDegrees(Math.acos(Math.max(-1,Math.min(1,cosine))));
    }
    private static void awaitGroundAndReleaseKeys() throws Exception{
        long dl=System.currentTimeMillis()+8000;
        while(System.currentTimeMillis()<dl){
            final boolean[] released=new boolean[1];
            onClient(()->{ if(mc.thePlayer.onGround){ releaseMoveSprinting=null; awaitingReleaseMove=true; setKey(mc.gameSettings.keyBindForward,false); setKey(mc.gameSettings.keyBindLeft,false); setKey(mc.gameSettings.keyBindRight,false); setKey(mc.gameSettings.keyBindJump,false); released[0]=true; } });
            if(released[0]) return;
            Thread.sleep(20);
        }
        throw new AssertionError(caseName+": never landed for safe key release");
    }
    private static void runTellyResearch(double cx,double cz,int ticksWanted,boolean disableTail) throws Exception{
        String directionMode=sysStr("fdp.smoke.telly.direction","straight");
        check(directionMode.equals("straight")||directionMode.equals("diagonal")||directionMode.equals("turn"),"unknown Telly direction "+directionMode);
        caseName="telly-research"+(directionMode.equals("straight")?"":"-"+directionMode)+(disableTail?"-disable":"");
        caseScanAhead=Math.max(60,ticksWanted+30); caseXScan=directionMode.equals("straight")?6:Math.max(16,ticksWanted/3);
        beginExtra=null; synchronized(jumps){ jumps.clear(); }
        drainLog(); releaseKeys(); disableScaffoldClient();
        tellyResearchGuards();
        setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Telly");
        setVal((Module)(Object)Scaffold.INSTANCE,"SafeWalk",false); setVal((Module)(Object)Scaffold.INSTANCE,"AirSafe",false);
        float schedTimer=sysFloat("fdp.smoke.telly.timerSpeed",1.0f);
        float trajTimer=sysFloat("fdp.smoke.telly.trajectoryTimer",1.0f);
        check(Math.abs(trajTimer-1.0f)<1e-6,"telly trajectoryTimer must be 1.0 (real motion), got "+trajTimer);
        check(schedTimer>=0.25f&&schedTimer<=4f,"telly timerSpeed out of range "+schedTimer);
        setTimerSpeed(schedTimer);
        try{
            setupPlatform(cx,cz);
            onClient(()->{ Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
            // onEnable must have reset residual sprint state; verify before begin so stray state cannot leak in.
            onClient(()->{ EntityPlayerSP p=mc.thePlayer; check(p!=null&&p.onGround,"telly research start not onGround (residual state?)"); });
            setTimerSpeed(trajTimer);
            recordJumps=true;
            JsonObject cfg=snapshotTellyConfig(); cfg.addProperty("ticksWanted",ticksWanted); cfg.addProperty("schedTimer",schedTimer); cfg.addProperty("disableTail",disableTail);
            cfg.addProperty("direction",directionMode);
            JsonObject bx=new JsonObject(); bx.add("config",cfg); bx.addProperty("scanAhead",caseScanAhead); beginExtra=bx;
            emitBegin(cx,cz); beginExtra=null;
            int t0=ticks(); final double[] startPos=new double[3];
            final double[] directionStart=clientPositionYaw();
            onClient(()->{ EntityPlayerSP p=mc.thePlayer; startPos[0]=p.posX; startPos[1]=p.posY; startPos[2]=p.posZ; setKey(mc.gameSettings.keyBindForward,true); setKey(mc.gameSettings.keyBindLeft,directionMode.equals("diagonal")); });
            assertScaffoldFixture();
            double[] turnStart=null,turnEnd=null;
            if(directionMode.equals("turn")){
                int leadTicks=ticksWanted/3,turnTicks=12;
                awaitWithPoll(leadTicks); turnStart=clientPositionYaw();
                float startYaw=(float)turnStart[2];
                for(int step=1;step<=turnTicks;step++){
                    final float yaw=startYaw+60f*step/turnTicks;
                    onClient(()->{ EntityPlayerSP p=mc.thePlayer; p.rotationYaw=yaw; p.rotationYawHead=yaw; });
                    awaitWithPoll(1);
                }
                turnEnd=clientPositionYaw();
                awaitWithPoll(ticksWanted-leadTicks-turnTicks);
            } else {
                awaitWithPoll(ticksWanted);
            }
            int disMoves=-1; boolean disAir=false;
            List<Packet<?>> allPk=new ArrayList<>();
            if(disableTail){
                // Wait until airborne, then disable Scaffold mid-air WITH forward still held: packets must
                // reflect real input again (no silent rotation forcing) for the next 5 frames.
                long dl=System.currentTimeMillis()+8000; boolean air=false;
                while(System.currentTimeMillis()<dl){ final boolean[] g=new boolean[1]; onClient(()->g[0]=mc.thePlayer.onGround); if(!g[0]){ air=true; break; } Thread.sleep(20); }
                check(air,"telly research-disable never airborne before disable");
                Collections.addAll(allPk,drainLog());
                onClient(()->{ Module s=(Module)(Object)Scaffold.INSTANCE; if(s.getState()) s.setState(false); });
                awaitTicks(5); pollNewBlocks();
                Packet<?>[] dpk=drainLog(); disMoves=0; for(Packet<?> p:dpk){ if(p instanceof C03PacketPlayer){ disMoves++; if(!((C03PacketPlayer)p).onGround) disAir=true; } }
                Collections.addAll(allPk,dpk);
                check(disMoves>=5,"telly research-disable: <5 real moves after mid-air disable moves="+disMoves);
                check(disAir,"telly research-disable: no airborne move after disable");
            }
            if(!disableTail){
                // Release regression: the first real move after keys up must already be non-sprinting.
                Collections.addAll(allPk,drainLog());
                awaitGroundAndReleaseKeys();
                awaitTicks(3); pollNewBlocks(); disableScaffoldClient(); recordJumps=false;
                Packet<?>[] relPk=drainLog(); Collections.addAll(allPk,relPk);
                check(Boolean.FALSE.equals(releaseMoveSprinting),"telly research release: first real C03 retained sprint="+releaseMoveSprinting);
            } else {
                releaseKeys(); recordJumps=false;
            }
            int ran=ticks()-t0;
            int moves=0,airMoves=0,c08=0,starts=0,stops=0; double minY=Double.MAX_VALUE; double lastX=Double.NaN,lastY=Double.NaN,lastZ=Double.NaN;
            for(Packet<?> p:allPk){
                if(p instanceof C03PacketPlayer){ C03PacketPlayer c=(C03PacketPlayer)p; if(!c.isMoving()) continue; moves++; if(!c.onGround) airMoves++; if(c.y<minY) minY=c.y; lastX=c.x; lastY=c.y; lastZ=c.z; }
                else if(p instanceof C08PacketPlayerBlockPlacement) c08++;
                else if(p instanceof C0BPacketEntityAction){ C0BPacketEntityAction.Action a=((C0BPacketEntityAction)p).getAction(); if(a==C0BPacketEntityAction.Action.START_SPRINTING) starts++; else if(a==C0BPacketEntityAction.Action.STOP_SPRINTING) stops++; }
            }
            check(moves>=ticksWanted-10,"telly research moves="+moves+" wanted~"+ticksWanted);
            check(airMoves>0,"telly research no airborne moves");
            check(minY>=PY-0.5,"telly research fell below fixture minY="+minY);
            double disp=Math.sqrt((lastX-startPos[0])*(lastX-startPos[0])+(lastZ-startPos[2])*(lastZ-startPos[2]));
            check(!Double.isNaN(lastX)&&disp>=40.0,"telly research displacement="+disp+" (<40, scenario cannot sustain)");
            double deltaX=lastX-startPos[0],deltaZ=lastZ-startPos[2];
            double turnYawDelta=turnStart==null?0:Math.abs(wrap180((float)(turnEnd[2]-turnStart[2])));
            double turnPath=turnStart==null?0:pathTurnDegrees(directionStart,turnStart,turnEnd,lastX,lastZ);
            if(directionMode.equals("diagonal")){
                check(Math.abs(deltaX)>10&&Math.abs(deltaZ)>10,"diagonal path did not move on both axes dx="+deltaX+" dz="+deltaZ);
                check(Math.min(Math.abs(deltaX),Math.abs(deltaZ))/Math.max(Math.abs(deltaX),Math.abs(deltaZ))>0.3,"diagonal path collapsed toward one axis dx="+deltaX+" dz="+deltaZ);
            }
            if(directionMode.equals("turn")){
                check(turnYawDelta>=50,"camera yaw did not turn: "+turnYawDelta);
                check(turnPath>=20,"actual path did not turn: "+turnPath);
            }
            check(confirmedPlaced>=12,"telly research confirmed server blocks="+confirmedPlaced+" (<12) c08="+c08);
            List<double[]> js; synchronized(jumps){ js=new ArrayList<>(jumps); }
            int jumpCount=js.size(), sprintJumps=0, groundJumps=0;
            double sumPreSpeed=0,sumPostSpeed=0;
            for(double[] j:js){ if(j[0]!=0) sprintJumps++; if(j[1]!=0) groundJumps++; sumPreSpeed+=Math.sqrt(j[2]*j[2]+j[4]*j[4]); sumPostSpeed+=Math.sqrt(j[5]*j[5]+j[7]*j[7]); }
            check(jumpCount>=10,"telly research real jumps="+jumpCount+" (<10, cannot sustain)");
            check(sprintJumps*2>=jumpCount,"telly research sprint jumps="+sprintJumps+"/"+jumpCount+" (majority must be sprint takeoff)");
            check(starts>=1,"telly research no real START_SPRINTING packet starts="+starts);
            JsonObject o=base("assert"); o.addProperty("kind","telly-research"); o.addProperty("ticksWanted",ticksWanted); o.addProperty("ticksRun",ran); o.addProperty("moves",moves); o.addProperty("airMoves",airMoves); o.addProperty("c08",c08); o.addProperty("placedServerBlocks",confirmedPlaced); o.addProperty("starts",starts); o.addProperty("stops",stops); o.addProperty("jumpCount",jumpCount); o.addProperty("sprintJumpCount",sprintJumps); o.addProperty("groundJumpCount",groundJumps); o.addProperty("avgPreSpeed",jumpCount>0?sumPreSpeed/jumpCount:0); o.addProperty("avgPostSpeed",jumpCount>0?sumPostSpeed/jumpCount:0); o.addProperty("displacement",disp); o.addProperty("minY",minY); o.addProperty("timerSpeed",trajTimer); o.addProperty("schedTimer",schedTimer); o.add("config",cfg); if(disableTail){ o.addProperty("disableTailMoves",disMoves); o.addProperty("disableTailAir",disAir); }
            o.addProperty("direction",directionMode); o.addProperty("deltaX",deltaX); o.addProperty("deltaZ",deltaZ); o.addProperty("turnYawDelta",turnYawDelta); o.addProperty("turnPathDegrees",turnPath);
            emit(o);
            emitEnd(ran,true,"jumps="+jumpCount+" sprintJumps="+sprintJumps+" placed="+confirmedPlaced+" disp="+disp+" moves="+moves);
        } finally { recordJumps=false; setTimerSpeed(1.0f); }
    }
    private static void runNoRotationPath(double cx,double cz) throws Exception{
        caseName="no-active-rotation"; drainLog(); sprintGuardsOff();
        setRotVal("Rotations",false);
        setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Normal"); setVal((Module)(Object)Scaffold.INSTANCE,"Sprint",true); setVal((Module)(Object)Scaffold.INSTANCE,"SprintMode","Normal");
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
        onClient(()->{ setKey(mc.gameSettings.keyBindForward,true); setKey(mc.gameSettings.keyBindJump,true); });
        awaitWithPoll(25); releaseKeys(); awaitTicks(3); pollNewBlocks(); disableScaffoldClient();
        Packet<?>[] pk=drainLog(); int moves=0; for(Packet<?> p:pk) if(p instanceof C03PacketPlayer) moves++;
        check(moves>=15,"no-rotation path moves="+moves);
        setRotVal("Rotations",true);
        JsonObject o=base("assert"); o.addProperty("rotationsMode","Off"); emit(o);
        emitEnd(ticks()-t0,true,"moves="+moves);
    }
    private static void runCrossWrap(double cx,double cz) throws Exception{
        caseName="crosswrap-yaw"; drainLog(); sprintGuardsOff();
        setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Normal"); setVal((Module)(Object)Scaffold.INSTANCE,"Sprint",true); setVal((Module)(Object)Scaffold.INSTANCE,"SprintMode","Normal");
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ mc.thePlayer.rotationYaw=179f; Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
        onClient(()->{ setKey(mc.gameSettings.keyBindForward,true); setKey(mc.gameSettings.keyBindJump,true); });
        awaitWithPoll(12);
        onClient(()->{ mc.thePlayer.rotationYaw=-179f; });
        awaitWithPoll(28);
        releaseKeys(); awaitTicks(3); pollNewBlocks(); disableScaffoldClient();
        Packet<?>[] pk=drainLog(); float prev=Float.NaN; float maxStep=0; int rotMoves=0,moves=0; boolean crossed=false;
        // Only rotating packets; RAW delta (wrapped is <=180 by construction, cannot detect 360 seam). C04 yaw is retained 0.0, excluded.
        for(Packet<?> p:pk){ if(p instanceof C03PacketPlayer){ moves++; C03PacketPlayer c=(C03PacketPlayer)p; if(!c.getRotating()) continue; rotMoves++; if(!Float.isNaN(prev)) { float d=Math.abs(c.yaw-prev); if(maxStep<d) maxStep=d; } if(!Float.isNaN(prev)&&((prev>170f&&c.yaw<-170f)||(prev<-170f&&c.yaw>170f))) crossed=true; prev=c.yaw; } }
        check(moves>=15,"crosswrap moves="+moves);
        check(rotMoves>=1,"crosswrap no rotating C03");
        // Seam invariant (no arbitrary 45deg cap): consecutive ROTATING packets must never jump by ~180+deg in raw yaw (that is a true wrap seam / stale-yaw flip). Observed legit smoothing can step ~100deg/packet.
        check(maxStep<=180f,"crosswrap seam: consecutive rotating yaw raw delta >180deg maxRawYawStep="+maxStep);
        JsonObject o=base("assert"); o.addProperty("moves",moves); o.addProperty("rotMoves",rotMoves); o.addProperty("maxRawYawStep",maxStep); o.addProperty("crossed",crossed); emit(o);
        emitEnd(ticks()-t0,true,"moves="+moves+" maxStep="+maxStep+" crossed="+crossed);
    }
    private static void runFreeCamSuppression(double cx,double cz) throws Exception{
        caseName="freecam-suppress"; drainLog(); sprintGuardsOff();
        setVal((Module)(Object)Scaffold.INSTANCE,"ScaffoldMode","Normal"); setVal((Module)(Object)Scaffold.INSTANCE,"Sprint",true); setVal((Module)(Object)Scaffold.INSTANCE,"SprintMode","Normal");
        setVal((Module)(Object)FreeCam.INSTANCE,"AllowRotationChange",false);
        setupPlatform(cx,cz); emitBegin(cx,cz); int t0=ticks();
        onClient(()->{ Module sp=(Module)(Object)Sprint.INSTANCE; if(!sp.getState()) sp.setState(true); Module s=(Module)(Object)Scaffold.INSTANCE; if(!s.getState()) s.setState(true); });
        onClient(()->{ setKey(mc.gameSettings.keyBindForward,true); });
        awaitTicks(8); drainLog();
        onClient(()->{ Module fc=(Module)(Object)FreeCam.INSTANCE; if(!fc.getState()) fc.setState(true); mc.thePlayer.rotationYaw+=45f; });
        awaitTicks(1); drainLog();
        awaitTicks(15);
        Packet<?>[] during=drainLog(); int duringMoves=0,duringRotations=0;
        for(Packet<?> p:during) if(p instanceof C03PacketPlayer){ duringMoves++; if(((C03PacketPlayer)p).getRotating()) duringRotations++; }
        onClient(()->{ Module fc=(Module)(Object)FreeCam.INSTANCE; if(fc.getState()) fc.setState(false); mc.thePlayer.rotationYaw+=60f; });
        awaitTicks(12);
        Packet<?>[] after=drainLog(); int afterMoves=0,afterRotations=0;
        for(Packet<?> p:after) if(p instanceof C03PacketPlayer){ afterMoves++; if(((C03PacketPlayer)p).getRotating()) afterRotations++; }
        releaseKeys(); disableScaffoldClient();
        check(duringMoves>=5&&duringRotations==0,"freecam: rotations were not suppressed moves="+duringMoves+" rotations="+duringRotations);
        check(afterMoves>=5&&afterRotations>0,"freecam: rotations did not resume after disable moves="+afterMoves+" rotations="+afterRotations);
        JsonObject o=base("assert"); o.addProperty("duringFreeCamMoves",duringMoves); o.addProperty("duringFreeCamRotations",duringRotations); o.addProperty("afterMoves",afterMoves); o.addProperty("afterRotations",afterRotations); emit(o);
        emitEnd(ticks()-t0,true,"duringFreeCamMoves="+duringMoves+" rotations="+duringRotations+" afterMoves="+afterMoves+" afterRotations="+afterRotations);
    }
    private static String reportPath, tracePath;
    private static void report(String line){
        System.out.println("[ScaffoldSprintProbe] "+line);
        if(reportPath==null||reportPath.isEmpty()) return;
        try{ Path p=Paths.get(reportPath); if(p.getParent()!=null) Files.createDirectories(p.getParent()); Files.write(p,(line+"\n").getBytes(StandardCharsets.UTF_8),StandardOpenOption.CREATE,StandardOpenOption.APPEND); }catch(Exception e){ System.err.println("report write failed: "+e); }
    }
    public static void run() throws Exception{
        mc=Minecraft.getMinecraft(); check(mc!=null,"no Minecraft instance");
        // Parent contract: trace=fdp.smoke.trace (fallback fdp.scaffold.trace), summaries=fdp.smoke.report (+stdout mirror).
        tracePath=System.getProperty("fdp.smoke.trace"); if(tracePath==null||tracePath.isEmpty()) tracePath=System.getProperty("fdp.scaffold.trace");
        if(tracePath==null||tracePath.isEmpty()) tracePath=new File(mc.mcDataDir,"scaffold-trace.jsonl").getAbsolutePath();
        reportPath=System.getProperty("fdp.smoke.report"); if(reportPath==null) reportPath="";
        Path parent=Paths.get(tracePath).getParent(); if(parent!=null) Files.createDirectories(parent);
        Files.write(Paths.get(tracePath),new byte[0],StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);
        // report APPEND only (preserve startup evidence)
        out=new PrintWriter(new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tracePath,false),StandardCharsets.UTF_8)));
        int totalTicks=Integer.getInteger("fdp.smoke.scenarioTicks",0);
        report("START trace="+tracePath+" report="+reportPath+" budgetTicks="+totalTicks);
        report("CONFIG probe="+System.getProperty("fdp.smoke.probe")+" telly(mc="+System.getProperty("fdp.smoke.telly.movementCorrection")+" align="+System.getProperty("fdp.smoke.telly.alignJumpImpulseToPacketYaw")+" anticheatSprint="+System.getProperty("fdp.smoke.telly.anticheatSprint")+" ticks="+System.getProperty("fdp.smoke.telly.ticks")+" timer="+System.getProperty("fdp.smoke.telly.timerSpeed")+" allDir="+System.getProperty("fdp.smoke.telly.allDirections")+" sprintMode="+System.getProperty("fdp.smoke.telly.scaffoldSprintMode")+")");
        AssertionError failure=null;
        try{
            long w0=System.currentTimeMillis(); while(mc.thePlayer==null||mc.theWorld==null){ if(System.currentTimeMillis()-w0>30000) throw new AssertionError("world not loaded"); Thread.sleep(100); }
            onClient(()->{ mc.gameSettings.pauseOnLostFocus=false; mc.displayGuiScreen(null); });
            awaitTicks(5);
            installCapture(); installJumpHook();
            double baseX=Math.floor(mc.thePlayer.posX); double baseZ=Math.floor(mc.thePlayer.posZ);
            String probeSys=System.getProperty("fdp.smoke.probe");
            if(probeSys!=null&&probeSys.trim().equalsIgnoreCase("sprint-owner")){
                try{ runSprintSingleWriter(baseX+20,baseZ+20); report("CASE sprint-single-writer OK"); }catch(Throwable e){ report("CASE sprint-single-writer FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
                if(failure==null){ try{ runDisabledSprintMotion(baseX+44,baseZ+20); report("CASE motion-sprint-module-off OK"); }catch(Throwable e){ report("CASE motion-sprint-module-off FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); } }
            } else if(probeSys!=null&&probeSys.trim().equalsIgnoreCase("telly")){
                int tw=sysInt("fdp.smoke.telly.ticks",180);
                try{ runTellyResearch(baseX+20,baseZ+20,tw,false); report("CASE telly-research OK"); }catch(Throwable e){ report("CASE telly-research FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
                if(failure==null&&Boolean.getBoolean("fdp.smoke.telly.disableTail")){ try{ runTellyResearch(baseX+260,baseZ+20,tw,true); report("CASE telly-research-disable OK"); }catch(Throwable e){ report("CASE telly-research-disable FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); } }
            } else {
            // Use fixed far platform to avoid spawn clutter: offset from current pos.
            int ci=0;
            outer: for(String mode:MODES) for(boolean align:new boolean[]{false,true}){
                double cx=baseX+20+ci*16, cz=baseZ+20; ci++;
                try{ runSprintCombo(mode,align,cx,cz); report("CASE sprint-"+mode+"-align"+(align?"On":"Off")+" OK"); }catch(Throwable e){ report("CASE sprint-"+mode+"-align"+(align?"On":"Off")+" FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); break outer; }
            }
            if(failure==null){
                try{ runTellyHeld(baseX+140,baseZ+20,false); report("CASE telly-auto OK"); }catch(Throwable e){ report("CASE telly-auto FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
            }
            if(failure==null){
                try{ runTellyHeld(baseX+156,baseZ+20,true); report("CASE telly-heldjump OK"); }catch(Throwable e){ report("CASE telly-heldjump FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
            }
            if(failure==null){
                try{ runJumpCancel(baseX+172,baseZ+20); report("CASE jump-cancel OK hits="+cancelPreHits); }catch(Throwable e){ report("CASE jump-cancel FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
            }
            if(failure==null){
                try{ runDisableMidairChangeLook(baseX+188,baseZ+20); report("CASE disable-midair-changeLook OK"); }catch(Throwable e){ report("CASE disable-midair-changeLook FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
            }
            if(failure==null){
                try{ runNoRotationPath(baseX+204,baseZ+20); report("CASE no-active-rotation OK"); }catch(Throwable e){ report("CASE no-active-rotation FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
            }
            if(failure==null){
                try{ runCrossWrap(baseX+220,baseZ+20); report("CASE crosswrap-yaw OK"); }catch(Throwable e){ report("CASE crosswrap-yaw FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
            }
            if(failure==null){
                try{ runFreeCamSuppression(baseX+236,baseZ+20); report("CASE freecam-suppress OK"); }catch(Throwable e){ report("CASE freecam-suppress FAIL "+e); emitEnd(0,false,String.valueOf(e)); failure=e instanceof AssertionError?(AssertionError)e:new AssertionError(e); }
            }
            }
        } finally {
            try{ cancelJumpArmed=false; releaseKeys(); }catch(Exception e){ System.err.println("[ScaffoldSprintProbe] cleanup failed: "+e); }
            try{ recordJumps=false; onClient(()->{ if(mc!=null&&mc.timer!=null) mc.timer.timerSpeed=1.0f; }); }catch(Exception e){ System.err.println("[ScaffoldSprintProbe] cleanup failed: "+e); }
            try{ onClient(()->{ Module s=(Module)(Object)Scaffold.INSTANCE; if(s.getState()) s.setState(false); Module sp=(Module)(Object)Sprint.INSTANCE; if(sp.getState()) sp.setState(false); Module ah=(Module)(Object)AntiHunger.INSTANCE; if(ah.getState()) ah.setState(false); }); }catch(Exception e){ System.err.println("[ScaffoldSprintProbe] cleanup failed: "+e); }
            try{ awaitTicks(1);}catch(Exception e){ System.err.println("[ScaffoldSprintProbe] cleanup failed: "+e); }
            removeJumpHook(); removeCapture();
            if(out!=null){ out.flush(); out.close(); out=null; }
        }
        if(failure!=null) throw failure;
        check(captureFailure==null,"pending-block capture failed: "+captureFailure);
        report(failure!=null?"END FAIL "+failure.getMessage():"END PASS trace="+tracePath);
    }
}
