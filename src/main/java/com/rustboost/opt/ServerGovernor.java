package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Measures the server tick time. Works on single player and on dedicated servers. */
@EventBusSubscriber(modid = RustBoost.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class ServerGovernor {
    private static long tickStart;
    private static int ticks;

    private ServerGovernor() {
    }

    @SubscribeEvent
    public static void onTickPre(ServerTickEvent.Pre event) {
        tickStart = System.nanoTime();
    }

    @SubscribeEvent
    public static void onTickPost(ServerTickEvent.Post event) {
        if (tickStart == 0L) {
            return;
        }
        double ms = (System.nanoTime() - tickStart) / 1_000_000.0;
        tickStart = 0L;
        Tuning.observeTick(ms);
        Measure.onTick(ms);
        Measure.takeFinishedMessage();
        if ((++ticks % 20) == 0) {
            var playerList = event.getServer().getPlayerList();
            MemoryGovernor.ensureBase(playerList.getViewDistance());
            if (ViewBudget.base() <= 0) {
                ViewBudget.setBase(playerList.getViewDistance());
            }
            MemoryGovernor.tick();
            ViewBudget.apply(event.getServer());
            // The profile also sets how many chunks keep ticking. This is the
            // cheapest large CPU win: fewer simulated chunks, fewer active mobs.
            Profiles.Preset preset = Profiles.current();
            if (preset == null) return;
            int targetSimulation = event.getServer().isDedicatedServer()
                    ? preset.simulationDistance() : OsPressure.simulationDistance(preset.simulationDistance());
            if (playerList.getSimulationDistance() != targetSimulation) {
                try {
                    playerList.setSimulationDistance(targetSimulation);
                } catch (Throwable t) {
                    RustBoost.LOGGER.warn("[RustBoost] Could not set the simulation distance to {}",
                            targetSimulation, t);
                }
            }
        }
    }
}
