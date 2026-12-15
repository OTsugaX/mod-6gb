package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * Measures frame time and drives the live tuning on the client.
 *
 * <p>Once per second it feeds the FPS governor, applies the distance that the
 * FPS governor and the memory governor agree on, and applies a new performance
 * profile when the user asks for one.</p>
 */
@EventBusSubscriber(modid = RustBoost.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class ClientGovernor {
    private static long frameStart;
    private static int frames;
    private static long lastBudgetNanos;

    private ClientGovernor() {
    }

    /** Turns a profile into real video options, on the client only. */
    public static void applyProfile() {
        if (!Profiles.takePending()) {
            return;
        }
        Profiles.Preset preset = Profiles.current();
        Minecraft minecraft = Minecraft.getInstance();
        if (preset == null || minecraft.options == null) {
            return;
        }
        Options options = minecraft.options;
        try {
            options.renderDistance().set(preset.renderDistance());
            options.simulationDistance().set(preset.simulationDistance());
            options.graphicsMode().set(GraphicsStatus.valueOf(preset.graphics()));
            options.particles().set(ParticleStatus.valueOf(preset.particles()));
            options.cloudStatus().set(CloudStatus.valueOf(preset.clouds()));
            options.mipmapLevels().set(preset.mipmap());
            options.framerateLimit().set(preset.fpsLimit());
            options.entityShadows().set(preset.entityShadows());
            options.biomeBlendRadius().set(preset.biomeBlend());
            options.enableVsync().set(false);
            options.save();
        } catch (Throwable t) {
            RustBoost.LOGGER.warn("[RustBoost] Could not apply the {} profile", preset.name(), t);
            return;
        }
        MemoryGovernor.setBase(preset.renderDistance());
        ViewBudget.setBase(preset.renderDistance());
        TuningConfig.save();
        if (minecraft.level != null) minecraft.levelRenderer.allChanged();
        RustBoost.LOGGER.info("[RustBoost] Profile {} applied.", preset.name());
    }

    /** Sets the render distance to the smallest value the two governors allow. */
    private static void applyDistance() {
        MemoryGovernor.tick();
        Minecraft minecraft = Minecraft.getInstance();
        int current = minecraft.options.renderDistance().get();
        MemoryGovernor.ensureBase(current);
        if (ViewBudget.base() <= 0) {
            ViewBudget.setBase(current);
        }
        int target = ViewBudget.effective(MemoryGovernor.targetDistance());
        OsPressure.setClientBase(target > 0 ? target : current);
        if (target <= 0 || target == current) {
            return;
        }
        minecraft.options.renderDistance().set(target);
        minecraft.levelRenderer.allChanged();
    }

    @SubscribeEvent
    public static void onFramePre(RenderFrameEvent.Pre event) {
        frameStart = System.nanoTime();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return;
        }
        if (!Tuning.isEnabled()) {
            CullStats.sample();
            return;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        CullCache.refresh(level, camera, Tuning.entityCullDistance());
    }

    @SubscribeEvent
    public static void onFramePost(RenderFrameEvent.Post event) {
        if (frameStart == 0L) {
            return;
        }
        double ms = (System.nanoTime() - frameStart) / 1_000_000.0;
        frameStart = 0L;
        Tuning.observeFrame(ms);
        CullStats.sample();
        Measure.onFrame(ms);
        Measure.takeFinishedMessage();
        if ((++frames & 0xF) == 0) {
            Tuning.retune();
        }
        if (Minecraft.getInstance().level == null) {
            return;
        }
        long now = System.nanoTime();
        if (lastBudgetNanos == 0L) {
            lastBudgetNanos = now;
        }
        double seconds = (now - lastBudgetNanos) / 1_000_000_000.0;
        if (seconds < 1.0) {
            return;
        }
        lastBudgetNanos = now;
        applyProfile();
        ViewBudget.tick(seconds, Tuning.frameMsEwma(), Tuning.targetFrameMs());
        applyDistance();
        Telemetry.onSecond(Tuning.fps(), Tuning.frameMsEwma(), Tuning.tickMsEwma(),
                Tuning.entityCullDistance(), Tuning.culledEntities(),
                MemoryGovernor.usedBytes(), MemoryGovernor.maxBytes(),
                GcPauseMonitor.rateMsPerSec(), GcPauseMonitor.maxRecentPauseMs());
    }
}
