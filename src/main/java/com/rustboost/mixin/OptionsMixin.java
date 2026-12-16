package com.rustboost.mixin;

import com.rustboost.opt.OsPressure;
import com.rustboost.opt.ViewBudget;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Options.class, remap = false)
public abstract class OptionsMixin {
    @Inject(method = "getEffectiveRenderDistance", at = @At("RETURN"), cancellable = true, require = 0)
    private void rustboost$capRenderDistance(CallbackInfoReturnable<Integer> result) {
        int vanilla = result.getReturnValueI();
        int capped = OsPressure.capRenderDistance(ViewBudget.capDistance(vanilla));
        if (capped < vanilla) result.setReturnValue(capped);
    }
}
