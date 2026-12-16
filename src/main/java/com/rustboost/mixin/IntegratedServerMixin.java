package com.rustboost.mixin;

import com.rustboost.opt.OsPressure;
import com.rustboost.opt.ViewBudget;
import net.minecraft.client.server.IntegratedServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(value = IntegratedServer.class, remap = false)
public abstract class IntegratedServerMixin {
    // Apply FPS/heap budgets to the distance vanilla advertises to the integrated client.
    @ModifyArg(method = "tickServer", index = 1, require = 0,
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/Options;renderDistance()Lnet/minecraft/client/OptionInstance;"),
                    to = @At(value = "INVOKE",
                            target = "Lnet/minecraft/client/Options;simulationDistance()Lnet/minecraft/client/OptionInstance;")),
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 0))
    private int rustboost$capViewDistance(int configured) {
        return ViewBudget.capDistance(configured);
    }

    // Vanilla compares this effective value with previousSimulationDistance before applying it.
    @ModifyArg(method = "tickServer", index = 1, require = 0,
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/Options;simulationDistance()Lnet/minecraft/client/OptionInstance;")),
            at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(II)I", ordinal = 0))
    private int rustboost$capSimulationDistance(int configured) {
        return OsPressure.simulationDistance(configured);
    }
}
