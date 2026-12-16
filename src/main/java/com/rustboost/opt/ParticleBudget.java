package com.rustboost.opt;

import com.rustboost.RustBoost;

import java.util.Locale;

/**
 * Live particle limiter.
 *
 * <p>A frame in a busy world can spawn thousands of particles. Above the
 * configured budget the new particles of that second are dropped, so the
 * client keeps drawing the frame instead of paying for effects nobody has
 * time to see. Particles that are already alive are not touched.</p>
 */
public final class ParticleBudget {
    private static final long WINDOW_NANOS = 1_000_000_000L;

    private static volatile boolean enabled = true;
    private static volatile int maxPerSecond = 4000;
    private static volatile long dropped;

    private static int windowCount;
    private static long windowStart;

    private ParticleBudget() {
    }

    /** True when this particle may spawn. */
    public static boolean allow() {
        if (!enabled) {
            return true;
        }
        long now = System.nanoTime();
        if (windowStart == 0L || now - windowStart >= WINDOW_NANOS) {
            windowStart = now;
            windowCount = 0;
        }
        if (windowCount >= OsPressure.particleLimit(maxPerSecond)) {
            dropped++;
            return false;
        }
        windowCount++;
        return true;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        enabled = value;
        windowCount = 0;
        windowStart = System.nanoTime();
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] Particle limiter {}.", value ? "enabled" : "disabled");
    }

    public static int maxPerSecond() {
        return maxPerSecond;
    }

    public static void setMaxPerSecond(int value) {
        maxPerSecond = Math.max(0, Math.min(200_000, value));
        TuningConfig.save();
    }

    public static long dropped() {
        return dropped;
    }

    public static String statusLine() {
        return String.format(Locale.ROOT, "limiteParticulas=%s %d/s descartadas=%d",
                enabled ? "on" : "off", maxPerSecond, dropped);
    }

    static void applyConfig(boolean control, int max) {
        enabled = control;
        maxPerSecond = Math.max(0, Math.min(200_000, max));
    }
}
