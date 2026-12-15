package com.rustboost.opt;

/** Per-ticker shadow schedule. Invalidated by unload, discontinuous ticks or any state change. */
public final class SleepProbe {
    private long lastTick = Long.MIN_VALUE;
    private long nextProbe;
    private int interval = 1;

    public boolean predict(long tick, boolean idle, int maxInterval) {
        if (!idle || tick != lastTick + 1 || tick % 200 == 0) {
            interval = 1;
            nextProbe = tick;
        }
        lastTick = tick;
        if (!idle || maxInterval <= 1) return false;
        if (tick < nextProbe) return true;
        interval = Math.min(maxInterval, interval * 2);
        nextProbe = tick + interval;
        return false;
    }

    public void invalidate() {
        lastTick = Long.MIN_VALUE;
    }
}
