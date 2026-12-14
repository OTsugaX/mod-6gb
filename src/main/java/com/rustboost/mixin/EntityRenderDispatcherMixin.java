package com.rustboost.mixin;

import com.rustboost.opt.CullCache;
import com.rustboost.opt.Tuning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips rendering of entities outside the live culling radius.
 *
 * <p>Entities that must always be visible (the camera entity, glowing entities
 * and entities with a visible name) are never culled. Vanilla culling still
 * runs for everything that passes this check.</p>
 */
@Mixin(value = EntityRenderDispatcher.class, remap = false)
public abstract class EntityRenderDispatcherMixin {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void rustboost$liveCull(Entity entity, net.minecraft.client.renderer.culling.Frustum frustum,
                                    double camX, double camY, double camZ,
                                    CallbackInfoReturnable<Boolean> cir) {
        if (!Tuning.isEnabled()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (entity == minecraft.getCameraEntity() || entity == minecraft.player) {
            return;
        }
        if (entity.isCurrentlyGlowing() || entity.hasCustomName()) {
            return;
        }
        if (entity.isPassenger() || entity.isVehicle()) {
            return;
        }
        // Cheap camera-to-entity pre-check keeps the cache honest while the
        // camera moves between frames.
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        if (camera.distanceToSqr(entity.position()) > (Tuning.entityCullDistance() + 8.0) * (Tuning.entityCullDistance() + 8.0)) {
            return;
        }
        if (CullCache.shouldCull(entity)) {
            Tuning.countCulled();
            cir.setReturnValue(false);
        }
    }
}
