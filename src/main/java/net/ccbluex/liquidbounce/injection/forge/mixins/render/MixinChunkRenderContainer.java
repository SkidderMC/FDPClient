/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.injection.forge.mixins.render;

import net.ccbluex.liquidbounce.features.module.modules.visual.ChunkAnimator;
import net.minecraft.client.renderer.ChunkRenderContainer;
import net.minecraft.client.renderer.chunk.RenderChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkRenderContainer.class)
public abstract class MixinChunkRenderContainer {
    // The display-list and VBO renderers each surround this method with their own push/pop.
    @Inject(method = "preRenderChunk", at = @At("RETURN"))
    private void applyChunkOffset(RenderChunk chunk, CallbackInfo ci) {
        ChunkAnimator.INSTANCE.translate(chunk);
    }
}
