package com.rustboost.mixin;

import com.rustboost.opt.ParticleBudget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Drops new particles once the per-second budget is spent.
 *
 * <p>Only the plain {@code addParticle} path is limited. Confetti, fireworks
 * and other always-visible particles keep their own method and are not cut.</p>
 */
@Mixin(value = ClientLevel.class, remap = false)
public abstract class ClientLevelParticleMixin {

    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V",
            at = @At("HEAD"), cancellable = true)
    private void rustboost$limitParticles(ParticleOptions options, double x, double y, double z,
                                          double vx, double vy, double vz, CallbackInfo ci) {
        if (!ParticleBudget.allow()) {
            ci.cancel();
        }
    }
}
