package com.rustboost.opt;

/**
 * Developer check for the shared Fase 0 infrastructure from the author's
 * advanced-optimizations plan: PressureLevel hysteresis and FeatureGuard
 * circuit-breaker.
 */
public final class Fase0Check {
    private static int failures;

    public static void main(String[] args) {
        long base = 1_000_000_000_000L; // arbitrary "now"

        // PressureLevel: rises after RISE_MS (2s) above the threshold...
        PressureLevel pl = new PressureLevel(0.80, 2000, 15_000);
        check("starts calm", pl.level() == 0);
        pl.sample(base, 0.90);            // above threshold
        check("first hot sample does not rise", pl.level() == 0);
        pl.sample(base + 1000, 0.90);     // 1s hot: not yet 2s
        check("1s hot does not rise", pl.level() == 0);
        pl.sample(base + 2100, 0.90);     // 2.1s hot: rises
        check("2s hot rises to 1", pl.level() == 1);
        pl.sample(base + 2200, 0.95);     // still hot: can climb one more
        check("still hot climbs to 2", pl.level() == 2);

        // ...and falls only after FALL_MS (15s) below the release threshold.
        pl.sample(base + 3000, 0.30);     // cool now
        check("cool sample holds level (hysteresis)", pl.level() == 2);
        pl.sample(base + 10_000, 0.30);   // 7s cool: not yet 15s
        check("7s cool holds level", pl.level() == 2);
        pl.sample(base + 18_200, 0.30);   // 15.2s cool: falls
        check("15s cool falls to 0", pl.level() == 0);

        // FeatureGuard: trips after N exceptions, self-recovers after cooldown.
        FeatureGuard guard = new FeatureGuard("test", 3, 5000, base);
        check("guard starts on", guard.allow(base));
        guard.recordFailure(base + 1);
        guard.recordFailure(base + 2);
        check("2 failures still allowed", guard.allow(base + 3));
        guard.recordFailure(base + 3);
        check("3rd failure trips the feature", !guard.allow(base + 4));
        check("tripped feature stays off", !guard.allow(base + 4000));
        check("feature recovers after cooldown", guard.allow(base + 6000));
        guard.recordSuccess(base + 6100);
        check("success resets the counter", guard.failureCount() == 0);

        System.out.println(failures == 0 ? "PASS: fase 0 infra" : "FAIL: " + failures);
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
