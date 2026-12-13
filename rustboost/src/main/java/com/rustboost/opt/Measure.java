package com.rustboost.opt;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Short measurement window, used to compare the game with the live culling on
 * and off. It records frames, server ticks and skipped entity draws for a fixed
 * number of seconds, then reports the averages.
 */
public final class Measure {
    private static boolean running;
    private static long startNanos;
    private static long endNanos;
    private static long startCulls;
    private static long frames;
    private static long ticks;
    private static double frameMsSum;
    private static double tickMsSum;
    @Nullable
    private static Player starter;
    private static String setup = "";
    private static String lastResult = "";
    private static boolean delivered;

    private Measure() {
    }

    public static boolean isRunning() {
        return running;
    }

    public static void start(int seconds, @Nullable Player player) {
        startNanos = System.nanoTime();
        endNanos = startNanos + seconds * 1_000_000_000L;
        startCulls = Tuning.culledEntities();
        frames = 0;
        ticks = 0;
        frameMsSum = 0.0;
        tickMsSum = 0.0;
        starter = player;
        setup = String.format(Locale.ROOT, "culling=%s raio=%.0f alvo=%.0f fps",
                Tuning.isEnabled() ? "on" : "off",
                Tuning.entityCullDistance(),
                1000.0 / Tuning.targetFrameMs());
        running = true;
        delivered = false;
        lastResult = "";
    }

    public static void onFrame(double ms) {
        if (!running) {
            return;
        }
        frames++;
        frameMsSum += ms;
    }

    public static void onTick(double ms) {
        if (!running) {
            return;
        }
        ticks++;
        tickMsSum += ms;
    }

    public static String progress() {
        if (!running) {
            return "sem medicao ativa";
        }
        long leftMs = Math.max(0L, (endNanos - System.nanoTime()) / 1_000_000L);
        return String.format(Locale.ROOT, "medindo: %.1f s restantes", leftMs / 1000.0);
    }

    /**
     * Builds the result once the window closed. Sends it to the player who
     * started the window. Returns null while the window is still open or after
     * the message was already sent.
     */
    @Nullable
    public static String takeFinishedMessage() {
        if (!running || delivered) {
            return null;
        }
        long now = System.nanoTime();
        if (now < endNanos) {
            return null;
        }
        running = false;
        delivered = true;

        double seconds = Math.max(0.5, (now - startNanos) / 1_000_000_000.0);
        long culled = Tuning.culledEntities() - startCulls;
        double fps = frames > 0 ? frames / seconds : 0.0;
        double frameMs = frames > 0 ? frameMsSum / frames : 0.0;
        double tickMs = ticks > 0 ? tickMsSum / ticks : 0.0;
        double skipRate = culled / seconds;

        lastResult = String.format(Locale.ROOT,
                "Resultado (%.1f s, %s): %.1f fps, %.2f ms/frame, %.2f ms/tick, %.0f puladas/s (%d no total)",
                seconds, setup, fps, frameMs, tickMs, skipRate, culled);

        Player target = starter;
        if (target != null) {
            target.displayClientMessage(Component.literal("[RustBoost] " + lastResult), false);
        }
        return lastResult;
    }

    public static String lastResult() {
        return lastResult.isEmpty() ? "nenhum resultado ainda; rode /rustboost measure" : lastResult;
    }
}
