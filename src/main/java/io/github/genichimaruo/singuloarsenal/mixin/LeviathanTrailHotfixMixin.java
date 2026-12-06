package io.github.genichimaruo.singuloarsenal.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.ArrayDeque;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Bound the Leviathan's trail on both the client and the server. */
@Pseudo
@Mixin(targets = "io.github.genichimaruo.singulo.ruin.ErgosphereLeviathan", remap = false)
abstract class LeviathanTrailHotfixMixin {
    @WrapOperation(method = "recordTrail",
            at = @At(value = "INVOKE", target = "Ljava/util/ArrayDeque;remove(Ljava/lang/Object;)Z", remap = false),
            require = 0)
    private boolean arsenal$trimOldestTrailPoint(ArrayDeque<?> trail, Object value, Operation<Boolean> original) {
        // ArrayDeque.remove(int) resolves to remove(Object), not indexed removal.
        // This targeted call is only reached in the loop that bounds the trail.
        return trail.pollLast() != null;
    }
}

