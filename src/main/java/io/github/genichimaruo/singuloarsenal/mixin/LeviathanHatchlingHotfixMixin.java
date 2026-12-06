package io.github.genichimaruo.singuloarsenal.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Temporary, client-side compatibility fix for the Singulo 0.23.2 hatchling mesh. */
@Pseudo
@Mixin(targets = "io.github.genichimaruo.singulo.client.ErgosphereLeviathanRenderer", remap = false)
abstract class LeviathanHatchlingHotfixMixin {
    @ModifyArg(method = "renderHatchling",
            at = @At(value = "INVOKE", target = "Lio/github/genichimaruo/singulo/client/FxDraw;sphere(Lcom/mojang/blaze3d/vertex/PoseStack$Pose;Lcom/mojang/blaze3d/vertex/VertexConsumer;FII)V", remap = false),
            index = 1, require = 0)
    private static VertexConsumer arsenal$refreshHatchlingBuffer(VertexConsumer original,
                                                                  @Local(argsOnly = true) MultiBufferSource buffers) {
        if (!ModList.get().getModContainerById("singulo")
                .map(mod -> "0.23.2".equals(mod.getModInfo().getVersion().toString())).orElse(false)) {
            return original;
        }
        // Drawing the block-model scales can flush this same buffer between spheres.
        return buffers.getBuffer(RenderType.entitySolid(new ResourceLocation("singulo", "textures/misc/white.png")));
    }
}

