package com.rustboost.mixin;

import com.rustboost.opt.FeatureGuard;
import com.rustboost.opt.FurnaceObservation;
import com.rustboost.opt.SleepProbe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity", remap = false)
public abstract class FurnaceProbeMixin {
    @Shadow @Final private BlockEntity blockEntity;
    @Unique private SleepProbe rustboost$probe;
    @Unique private FeatureGuard rustboost$guard;
    @Unique private CompoundTag rustboost$before;

    @Unique private static final String RUSTBOOST_TICK =
            "Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V";

    @Inject(method = "tick", require = 0, at = @At(value = "INVOKE", target = RUSTBOOST_TICK))
    private void rustboost$beforeTick(CallbackInfo ci) {
        rustboost$before = null;
        if (!FurnaceObservation.active() || blockEntity.getClass() != FurnaceBlockEntity.class) return;
        Level level = blockEntity.getLevel();
        if (level == null || level.isClientSide) return;
        if (rustboost$probe == null) {
            rustboost$probe = new SleepProbe();
            rustboost$guard = new FeatureGuard("furnace-shadow", 3, 5000, 0);
        }
        long now = System.nanoTime() / 1_000_000;
        if (!rustboost$guard.allow(now)) return;
        try {
            FurnaceBlockEntity furnace = (FurnaceBlockEntity) blockEntity;
            boolean idle = !furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT) && furnace.getItem(0).isEmpty();
            if (rustboost$probe.predict(level.getGameTime(), idle, FurnaceObservation.interval())) {
                rustboost$before = furnace.saveWithoutMetadata(level.registryAccess());
            }
        } catch (RuntimeException failedProbe) {
            rustboost$guard.recordFailure(now);
            rustboost$probe.invalidate();
        }
    }

    @Inject(method = "tick", require = 0, at = @At(value = "INVOKE", target = RUSTBOOST_TICK, shift = At.Shift.AFTER))
    private void rustboost$afterTick(CallbackInfo ci) {
        if (rustboost$before == null) return;
        long now = System.nanoTime() / 1_000_000;
        try {
            boolean changed = !rustboost$before.equals(blockEntity.saveWithoutMetadata(blockEntity.getLevel().registryAccess()));
            FurnaceObservation.record(changed);
            if (changed) rustboost$probe.invalidate();
            rustboost$guard.recordSuccess(now);
        } catch (RuntimeException failedProbe) {
            rustboost$guard.recordFailure(now);
            rustboost$probe.invalidate();
        } finally {
            rustboost$before = null;
        }
    }
}
