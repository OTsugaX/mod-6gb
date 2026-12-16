package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.minecraft.server.MinecraftServer;

import java.util.Locale;

/**
 * Live view distance control by frame rate.
 *
 * <p>Every second the client calls {@link #tick(double, double, double)} with
 * its average frame time. If the game stays below 70% of the target fps for
 * 3 seconds, the view distance drops by one chunk. If the game stays above 95%
 * of the target for 8 seconds, it grows by one chunk, up to the user's base
 * distance. The memory governor can ask for less; this class never asks for
 * more than the base.</p>
 */
public final class ViewBudget {
    private static final double SLOW_SECONDS = 3.0;
    private static final double FAST_SECONDS = 8.0;
    private static final double LOW_RATIO = 0.70;
    private static final double HIGH_RATIO = 0.95;
    private static final int MIN_CHUNKS = 2;
    private static final int MAX_CHUNKS = 32;

    private static volatile boolean enabled = true;
    private static volatile int base;
    private static volatile int cap;
    private static volatile int steps;

    private static double slow;
    private static double fast;

    private ViewBudget() {
    }

    /** Starts a new base distance. Also used when a profile is applied. */
    public static synchronized void setBase(int chunks) {
        base = clamp(chunks);
        cap = base;
        slow = 0.0;
        fast = 0.0;
    }

    /** The saved slider is authoritative, including after a manual edit or a config reload. */
    public static void observeClientBase(int configured) {
        int chunks = clamp(configured);
        if (MemoryGovernor.baseDistance() != chunks) MemoryGovernor.setBase(chunks);
        if (base != chunks) setBase(chunks);
    }

    /** Only an active reduction can limit vanilla (which may already include a server cap). */
    public static int capDistance(int vanilla) {
        int distance = vanilla;
        int memory = MemoryGovernor.targetDistance();
        if (MemoryGovernor.isEnabled() && memory > 0 && memory < MemoryGovernor.baseDistance()) {
            distance = Math.min(distance, memory);
        }
        int fps = cap;
        if (enabled && fps > 0 && fps < base) distance = Math.min(distance, fps);
        return distance;
    }

    /** Called once per second by the client governor. */
    public static synchronized void tick(double seconds, double frameMs, double targetMs) {
        if (!enabled || base <= 0 || !Double.isFinite(frameMs) || frameMs <= 0.0 || seconds <= 0.0) {
            return;
        }
        if (cap <= 0) {
            cap = base;
        }
        double ratio = targetMs / frameMs;
        if (ratio < LOW_RATIO) {
            slow += seconds;
            fast = 0.0;
        } else if (ratio > HIGH_RATIO) {
            fast += seconds;
            slow = 0.0;
        } else {
            slow = 0.0;
            fast = 0.0;
        }

        int min = Math.max(MIN_CHUNKS, Math.min(MemoryGovernor.minDistance(), base));
        int next = cap;
        if (slow >= SLOW_SECONDS) {
            next = Math.max(min, cap - 1);
            slow = 0.0;
        } else if (fast >= FAST_SECONDS) {
            next = Math.min(base, cap + 1);
            fast = 0.0;
        }
        if (next != cap) {
            RustBoost.LOGGER.debug("[RustBoost] FPS governor: view distance {} -> {} ({} fps, target {})",
                    cap, next, Math.round(1000.0 / frameMs), Math.round(1000.0 / targetMs));
            cap = next;
            steps++;
        }
    }

    /** Smallest of the FPS cap and the memory target. */
    public static int effective(int memoryTarget) {
        int memory = memoryTarget <= 0 ? base : memoryTarget;
        if (!enabled || cap <= 0) {
            return memory;
        }
        return Math.min(cap, memory);
    }

    public static int cap() {
        return cap;
    }

    public static int base() {
        return base;
    }

    public static int steps() {
        return steps;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        enabled = value;
        if (!value && base > 0) {
            cap = base;
        }
        slow = 0.0;
        fast = 0.0;
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] FPS view control {}.", value ? "enabled" : "disabled");
    }

    /** Applies the combined distance to the server chunk loading. */
    public static void apply(MinecraftServer server) {
        int target = effective(MemoryGovernor.targetDistance());
        if (target <= 0) {
            return;
        }
        try {
            if (server.getPlayerList().getViewDistance() != target) {
                server.getPlayerList().setViewDistance(target);
            }
        } catch (Throwable t) {
            RustBoost.LOGGER.warn("[RustBoost] Could not set the server view distance to {}", target, t);
        }
    }

    public static String statusLine() {
        return String.format(Locale.ROOT, "controleFps=%s base=%d limite=%d quedas=%d",
                enabled ? "on" : "off", base, cap, steps);
    }

    static void applyConfig(boolean control, int baseDistance) {
        enabled = control;
        if (baseDistance > 0) {
            base = clamp(baseDistance);
            cap = base;
        }
    }

    private static int clamp(int chunks) {
        return Math.max(MIN_CHUNKS, Math.min(MAX_CHUNKS, chunks));
    }
}
