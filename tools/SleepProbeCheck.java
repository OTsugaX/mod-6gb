package com.rustboost.opt;

public final class SleepProbeCheck {
    public static void main(String[] args) {
        SleepProbe probe = new SleepProbe();
        require(!probe.predict(1, true, 16), "new ticker");
        require(probe.predict(2, true, 16), "idle tick");
        require(!probe.predict(3, false, 16), "input wakes immediately");
        require(!probe.predict(20, true, 16), "chunk reload");
        require(probe.predict(21, true, 16), "sleep after recheck");
        probe.invalidate();
        require(!probe.predict(22, true, 16), "divergence wakes");
        for (long tick = 23; tick <= 205; tick++) {
            boolean predicted = probe.predict(tick, true, 16);
            if (tick == 200) require(!predicted, "canary");
        }
        for (long tick = 206; tick < 300; tick++) require(!probe.predict(tick, true, 1), "vanilla interval");
        System.out.println("PASS: furnace shadow schedule");
    }

    private static void require(boolean condition, String what) {
        if (!condition) throw new AssertionError(what);
    }
}
