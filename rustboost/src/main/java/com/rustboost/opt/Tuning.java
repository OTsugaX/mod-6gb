package com.rustboost.opt;

import com.rustboost.RustBoost;
import com.rustboost.nativebridge.Kernels;
import com.rustboost.nativebridge.NativeLib;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Live tuning state. All fields are volatile: the render thread reads them
 * while the governor writes them from the tick or frame thread.
 */
public final class Tuning {
    public static final double MIN_RADIUS = 24.0;
    public static final double MAX_RADIUS = 160.0;

    private static volatile boolean enabled = true;
    private static volatile double targetFrameMs = 1000.0 / 60.0;
    private static volatile double frameMsEwma = 1000.0 / 60.0;
    private static volatile double tickMsEwma = 0.0;
    private static volatile double entityCullDistance = 96.0;
    private static volatile int tier = 0;

    private static final AtomicLong CULLED_ENTITIES = new AtomicLong();

    private Tuning() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] Live optimization {}.", value ? "enabled" : "disabled");
    }

    public static double targetFrameMs() {
        return targetFrameMs;
    }

    public static void setTargetFps(double fps) {
        targetFrameMs = 1000.0 / Math.max(10.0, Math.min(480.0, fps));
        TuningConfig.save();
    }

    public static double frameMsEwma() {
        return frameMsEwma;
    }

    public static double tickMsEwma() {
        return tickMsEwma;
    }

    public static double entityCullDistance() {
        return entityCullDistance;
    }

    /** 0 = at or under target, 3 = far over target. */
    public static int tier() {
        return tier;
    }

    public static long culledEntities() {
        return CULLED_ENTITIES.get();
    }

    public static void countCulled() {
        CULLED_ENTITIES.incrementAndGet();
    }

    public static void resetCounters() {
        CULLED_ENTITIES.set(0);
        CullStats.reset();
    }

    /** Client only: frames per second from the smoothed frame time. */
    public static double fps() {
        return frameMsEwma > 0.0 ? 1000.0 / frameMsEwma : 0.0;
    }

    /** Called once per rendered frame with the measured frame time. */
    public static void observeFrame(double ms) {
        if (!Double.isFinite(ms) || ms <= 0.0) {
            return;
        }
        frameMsEwma = frameMsEwma * 0.90 + ms * 0.10;
    }

    /** Called once per server tick with the measured server tick time. */
    public static void observeTick(double ms) {
        if (!Double.isFinite(ms) || ms < 0.0) {
            return;
        }
        tickMsEwma = tickMsEwma * 0.90 + ms * 0.10;
    }

    /** Moves the live thresholds with the Rust governor. */
    public static void retune() {
        if (!enabled) {
            return;
        }
        entityCullDistance = Kernels.governor(entityCullDistance, frameMsEwma, targetFrameMs,
                MIN_RADIUS, MAX_RADIUS, 6.0);

        double ratio = frameMsEwma / targetFrameMs;
        tier = ratio < 1.05 ? 0 : (ratio < 1.30 ? 1 : (ratio < 1.80 ? 2 : 3));
    }

    public static String statusLine() {
        return String.format(Locale.ROOT,
                "enabled=%s tier=%d frame=%.2fms (%.0f fps) target=%.2fms raio=%.0f puladas/s=%.0f total=%d native=%s calls=%d",
                enabled, tier, frameMsEwma, fps(), targetFrameMs, entityCullDistance,
                CullStats.perSecond(5), CULLED_ENTITIES.get(),
                NativeLib.available() ? "yes" : "no", Kernels.nativeCalls());
    }

    public static void logStartup() {
        RustBoost.LOGGER.info("[RustBoost] Native layer: {}. Live culling radius starts at {} blocks.",
                NativeLib.describe(), String.format("%.0f", entityCullDistance));
    }

    // Values restored from the config file.
    static void applyConfig(boolean on, double targetFps, double radius) {
        enabled = on;
        setTargetFpsQuiet(targetFps);
        entityCullDistance = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius));
    }

    private static void setTargetFpsQuiet(double fps) {
        targetFrameMs = 1000.0 / Math.max(10.0, Math.min(480.0, fps));
        frameMsEwma = targetFrameMs;
    }
}
