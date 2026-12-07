/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.injection.transformers;

import net.ccbluex.liquidbounce.handler.payload.ClientFixes;
import net.ccbluex.liquidbounce.script.remapper.injection.utils.ClassUtils;
import net.ccbluex.liquidbounce.script.remapper.injection.utils.NodeUtils;
import net.minecraft.launchwrapper.IClassTransformer;
import net.minecraftforge.fml.common.network.handshake.FMLHandshakeMessage;
import net.minecraftforge.fml.common.registry.PersistentRegistryManager;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.tree.*;

import io.netty.channel.ChannelHandlerContext;
import io.netty.util.Attribute;
import io.netty.util.AttributeKey;

import java.lang.reflect.Field;

import static net.ccbluex.liquidbounce.utils.client.MinecraftInstance.mc;
import static org.objectweb.asm.Opcodes.*;

/**
 * Transform bytecode of classes
 */
public class ForgeNetworkTransformer implements IClassTransformer {

    /**
     * Transform a class
     *
     * @param name            of target class
     * @param transformedName of target class
     * @param basicClass      bytecode of target class
     * @return new bytecode
     */
    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (name.equals("net.minecraftforge.fml.common.network.handshake.NetworkDispatcher")) {
            try {
                final ClassNode classNode = ClassUtils.INSTANCE.toClassNode(basicClass);

                classNode.methods.stream().filter(methodNode -> methodNode.name.equals("handleVanilla")).forEach(methodNode -> {
                    final LabelNode labelNode = new LabelNode();

                    methodNode.instructions.insertBefore(methodNode.instructions.getFirst(), NodeUtils.INSTANCE.toNodes(
                            new MethodInsnNode(INVOKESTATIC, "net/ccbluex/liquidbounce/injection/transformers/ForgeNetworkTransformer", "returnMethod", "()Z", false),
                            new JumpInsnNode(IFEQ, labelNode),
                            new InsnNode(ICONST_0),
                            new InsnNode(IRETURN),
                            labelNode
                    ));
                });

                return ClassUtils.INSTANCE.toBytes(classNode);
            } catch(final Throwable throwable) {
                throwable.printStackTrace();
            }
        }

        if (name.equals("net.minecraftforge.fml.common.network.handshake.HandshakeMessageHandler")) {
            try {
                final ClassNode classNode = ClassUtils.INSTANCE.toClassNode(basicClass);

                classNode.methods.stream().filter(method -> method.name.equals("channelRead0")).forEach(methodNode -> {
                    final LabelNode labelNode = new LabelNode();

                    // A handmade HandshakeReset is legal in every state: the proxy sends one whenever the
                    // backend changes, and Forge only handles it in DONE. Every other state casts the
                    // message straight to its expected type, so the reset throws ClassCastException and
                    // the connection dies. Unwind to HELLO exactly like DONE does.
                    methodNode.instructions.insertBefore(methodNode.instructions.getFirst(), NodeUtils.INSTANCE.toNodes(
                            new VarInsnNode(ALOAD, 0),
                            new VarInsnNode(ALOAD, 1),
                            new VarInsnNode(ALOAD, 2),
                            new MethodInsnNode(INVOKESTATIC,
                                    "net/ccbluex/liquidbounce/injection/transformers/ForgeNetworkTransformer",
                                    "handleHandshakeReset", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)Z", false
                            ),
                            new JumpInsnNode(IFEQ, labelNode),
                            new InsnNode(RETURN),
                            labelNode
                    ));

                    final LabelNode antiForgeLabel = new LabelNode();

                    methodNode.instructions.insertBefore(methodNode.instructions.getFirst(), NodeUtils.INSTANCE.toNodes(
                            new MethodInsnNode(INVOKESTATIC,
                                    "net/ccbluex/liquidbounce/injection/transformers/ForgeNetworkTransformer",
                                    "returnMethod", "()Z", false
                            ),
                            new JumpInsnNode(IFEQ, antiForgeLabel),
                            new InsnNode(RETURN),
                            antiForgeLabel
                    ));
                });

                return ClassUtils.INSTANCE.toBytes(classNode);
            } catch(final Throwable throwable) {
                throwable.printStackTrace();
            }
        }

        return basicClass;
    }

    public static boolean returnMethod() {
        return ClientFixes.INSTANCE.getFmlFixesEnabled() && ClientFixes.INSTANCE.getBlockFML() && !mc.isIntegratedServerRunning();
    }

    private static final Logger LOGGER = LogManager.getLogger("FDPClient");

    /**
     * Handles {@code FMLHandshakeMessage.HandshakeReset} in every state of Forge's client handshake.
     *
     * <p>Forge 1.8.9 only recognises the reset in {@code DONE}; every other state casts the incoming
     * message to the type it expects, so a reset arriving while the handshake is still incomplete
     * throws {@code ClassCastException} and kills the connection. That is exactly what happens on a
     * proxy: the handshake stalls waiting for registry data a non-Forge backend never sends, and the
     * proxy resets it on every backend switch.
     *
     * <p>Mirror what {@code DONE} does — drop the injected registry snapshot and restart from
     * {@code HELLO} — so the proxy's follow-up {@code ServerHello} is processed normally.
     *
     * @return true when the message was a reset and the caller must skip Forge's own handling
     */
    public static boolean handleHandshakeReset(Object handler, Object context, Object message) {
        if (!(message instanceof FMLHandshakeMessage.HandshakeReset)) {
            return false;
        }

        try {
            final Class<?> handlerClass = handler.getClass();
            final Field stateKeyField = handlerClass.getDeclaredField("fmlHandshakeState");
            stateKeyField.setAccessible(true);
            final Field stateTypeField = handlerClass.getDeclaredField("stateType");
            stateTypeField.setAccessible(true);

            @SuppressWarnings("unchecked")
            final Class<? extends Enum<?>> stateType = (Class<? extends Enum<?>>) stateTypeField.get(handler);
            final Object hello = Enum.valueOf((Class) stateType, "HELLO");

            @SuppressWarnings("unchecked")
            final AttributeKey<Object> stateKey = (AttributeKey<Object>) stateKeyField.get(handler);
            final Attribute<Object> attribute = ((ChannelHandlerContext) context).attr(stateKey);
            attribute.set(hello);

            LOGGER.info("FML handshake reset intercepted outside DONE; restarted at HELLO.");
        } catch (final Throwable throwable) {
            // Never fall through to Forge's cast: swallowing the reset keeps the connection alive, and the
            // next ServerHello still restarts the handshake through the ordinary path.
            LOGGER.warn("FML handshake reset could not be rebased to HELLO.", throwable);
        }

        // Same cleanup DONE performs. Failure here must not undo the state restore above.
        try {
            PersistentRegistryManager.revertToFrozen();
        } catch (final Throwable throwable) {
            LOGGER.warn("FML registry snapshot could not be reverted.", throwable);
        }

        return true;
    }
}