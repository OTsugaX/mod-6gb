package com.rustboost.opt;

import java.util.List;
import java.util.Locale;

/**
 * Fase 0 (author's advanced plan): shared pressure level with hysteresis.
 *
 * <p>Rises one level after {@code riseMs} continuously above the threshold
 * (max level 3), and falls back to 0 only after {@code fallMs} continuously
 * below the release threshold (threshold minus releaseMargin). Levels feed
 * the governors via subscribers.</p>
 */
public final class PressureLevel {
    public static final int MAX_LEVEL = 3;

    /** Independent dwell timers for calibrated OS bands. All times are monotonic milliseconds. */
    public static final class Bands {
        private final long[] since = new long[MAX_LEVEL];
        private int observed;
        private int active;

        void restartDwell(long nowMs) {
            java.util.Arrays.fill(since, nowMs);
        }

        public int update(long nowMs, int raw) {
            if (raw < 0) {
                observed = 0;
                active = 0;
                return 0;
            }
            for (int i = 0; i < MAX_LEVEL; i++) {
                int bit = 1 << i;
                boolean above = raw > i;
                if (above != ((observed & bit) != 0)) {
                    since[i] = nowMs;
                    observed ^= bit;
                }
                if (nowMs - since[i] >= (above ? 2000 : 15000)) {
                    active = above ? active | bit : active & ~bit;
                }
            }
            return Integer.bitCount(active);
        }
    }

    private final double threshold;
    private final double releaseMargin;
    private final long riseMs;
    private final long fallMs;

    private int level;
    private long hotSinceNanos;
    private long coolSinceNanos;
    private boolean hot;

    /** Subscribers notified whenever the level changes. */
    public interface Listener {
        void onChange(int level);
    }

    private final List<Listener> listeners = new java.util.ArrayList<>();

    public PressureLevel(double threshold, long riseMs, long fallMs) {
        this(threshold, 0.05, riseMs, fallMs);
    }

    public PressureLevel(double threshold, double releaseMargin, long riseMs, long fallMs) {
        this.threshold = threshold;
        this.releaseMargin = releaseMargin;
        this.riseMs = riseMs;
        this.fallMs = fallMs;
    }

    public void subscribe(Listener l) {
        listeners.add(l);
    }

    /** One measurement per second (call from the existing 1 Hz gates). */
    public void sample(long nowNanos, double value) {
        if (value >= threshold) {
            if (!hot) {
                hot = true;
                hotSinceNanos = nowNanos;
                coolSinceNanos = nowNanos;
            }
            if (level < MAX_LEVEL && nowNanos - hotSinceNanos >= riseMs) {
                setLevel(level + 1);
            }
        } else if (value < threshold - releaseMargin) {
            if (hot) {
                hot = false;
                coolSinceNanos = nowNanos;
            }
            if (level > 0 && nowNanos - coolSinceNanos >= fallMs) {
                setLevel(0);
            }
        } else {
            // inside the dead zone: hysteresis holds the level
        }
    }

    private void setLevel(int newLevel) {
        level = newLevel;
        for (Listener l : listeners) {
            l.onChange(level);
        }
    }

    public int level() {
        return level;
    }

    public void reset() {
        level = 0;
        hot = false;
        hotSinceNanos = 0;
        coolSinceNanos = 0;
    }
}
