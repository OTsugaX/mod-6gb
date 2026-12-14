package com.rustboost.opt;

/**
 * Developer check for the GC-aware decision logic. Not part of the mod jar.
 *
 * <p>Covers the pure classifier of {@link GcPauseMonitor}: the level it reports
 * for a given pause duty-cycle rate, max recent pause and target.</p>
 */
public final class GcGovernorCheck {
    private static int failures;

    public static void main(String[] args) {
        // Young-only flood: high duty-cycle rate, but no single big pause.
        // The rate may push HIGH, never CRITICAL on its own.
        check("young flood: rate high, pauses small -> HIGH",
              GcPauseMonitor.classify(250, 120, 200, MemoryGovernor.Level.MEDIUM)
                  == MemoryGovernor.Level.HIGH);

        // One heavy pause with a calm rate: the old-generation signal.
        check("single 450ms pause with calm rate -> CRITICAL",
              GcPauseMonitor.classify(50, 450, 200, MemoryGovernor.Level.CALM)
                  == MemoryGovernor.Level.CRITICAL);

        // Calm rate, small pauses: nothing to see here.
        check("calm rate and small pauses -> CALM",
              GcPauseMonitor.classify(30, 90, 200, MemoryGovernor.Level.CALM)
                  == MemoryGovernor.Level.CALM);

        // No beans / no data (SerialGC in CI, first second after launch):
        // no signal, keep the current level - v0.1 behavior.
        check("zero data keeps current level",
              GcPauseMonitor.classify(0, 0, 200, MemoryGovernor.Level.MEDIUM)
                  == MemoryGovernor.Level.MEDIUM);

        // Exactly at the target rate: not yet HIGH (strict inequality).
        check("rate at target keeps current",
              GcPauseMonitor.classify(200, 100, 200, MemoryGovernor.Level.MEDIUM)
                  == MemoryGovernor.Level.MEDIUM);

        // C1 latch: CRITICAL must decay after the evidence grace, not stick.
        long now = 100_000_000_000L;
        check("CRITICAL decays to HIGH after grace with no evidence",
              GcPauseMonitor.decay(now, now - 16_000_000_000L, MemoryGovernor.Level.CRITICAL, 15_000_000_000L)
                  == MemoryGovernor.Level.HIGH);
        check("CRITICAL holds inside the grace window",
              GcPauseMonitor.decay(now, now - 5_000_000_000L, MemoryGovernor.Level.CRITICAL, 15_000_000_000L)
                  == MemoryGovernor.Level.CRITICAL);
        check("HIGH decays to CALM after grace",
              GcPauseMonitor.decay(now, now - 16_000_000_000L, MemoryGovernor.Level.HIGH, 15_000_000_000L)
                  == MemoryGovernor.Level.CALM);
        check("MEDIUM is untouched by decay",
              GcPauseMonitor.decay(now, now - 99_000_000_000L, MemoryGovernor.Level.MEDIUM, 15_000_000_000L)
                  == MemoryGovernor.Level.MEDIUM);

        // I3: real-world bean name tables (probed on JDK 21).
        check("G1 Young Generation is young",
              GcPauseMonitor.isYoungBean("G1 Young Generation"));
        check("PS Scavenge is young",
              GcPauseMonitor.isYoungBean("PS Scavenge"));
        check("Copy is young",
              GcPauseMonitor.isYoungBean("Copy"));
        check("ParNew is young",
              GcPauseMonitor.isYoungBean("ParNew"));
        check("G1 Old Generation is old",
              GcPauseMonitor.isOldBean("G1 Old Generation"));
        check("PS MarkSweep is old",
              GcPauseMonitor.isOldBean("PS MarkSweep"));
        check("MarkSweepCompact is old",
              GcPauseMonitor.isOldBean("MarkSweepCompact"));
        check("ConcurrentMarkSweep is old",
              GcPauseMonitor.isOldBean("ConcurrentMarkSweep"));
        check("G1 Concurrent GC is concurrent (excluded from pauses)",
              GcPauseMonitor.isConcurrentBean("G1 Concurrent GC"));
        check("ZGC Pauses is unknown (excluded, v0.1 behavior)",
              !GcPauseMonitor.isYoungBean("ZGC Pauses") && !GcPauseMonitor.isOldBean("ZGC Pauses"));

        // I2: live values must round-trip for the config save.
        GcPauseMonitor.configure(false, 500.0);
        check("configure(false,500) round-trips enabled",
              !GcPauseMonitor.isEnabled());
        check("configure(false,500) round-trips target",
              GcPauseMonitor.targetMs() == 500.0);
        GcPauseMonitor.configure(true, 200.0);
        check("configure(true,200) round-trips back",
              GcPauseMonitor.isEnabled() && GcPauseMonitor.targetMs() == 200.0);

        System.out.println(failures == 0 ? "PASS: gc governor logic"
                                         : "FAIL: " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String label, boolean condition) {
        if (!condition) {
            System.out.println("FAIL: " + label);
            failures++;
        } else {
            System.out.println("ok: " + label);
        }
    }
}
