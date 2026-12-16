package com.rustboost.opt;

/**
 * Developer check for the OS pressure parsing (F2). The parser is pure:
 * lines from /proc/pressure in, pressure percentages out.
 */
public final class OsPressureCheck {
    private static int failures;

    public static void main(String[] args) {
        // PSI format: "some avg10=12.34 avg60=5.00 avg300=1.00 total=12345678"
        String cpu = "some avg10=42.00 avg60=10.00 avg300=2.00 total=999999 full avg10=1.00 avg60=0.50 avg300=0.10 total=111";
        check("cpu some avg10 parsed", Math.abs(OsPressure.parsePsiSomeAvg10(cpu) - 42.0) < 0.01);
        check("no psi file -> -1", OsPressure.parsePsiSomeAvg10("") == -1.0);
        check("garbage line -> -1", OsPressure.parsePsiSomeAvg10("garbage content") == -1.0);

        String mem = "some avg10=5.55 avg60=3.00 avg300=1.00 total=222";
        check("mem some avg10 parsed", Math.abs(OsPressure.parsePsiSomeAvg10(mem) - 5.55) < 0.01);

        // meminfo: MemAvailable in kB -> GB available
        String meminfo = "MemTotal:       16384000 kB\n"
                + "MemFree:         1024000 kB\n"
                + "MemAvailable:    6144000 kB\n";
        check("memavailable parsed", Math.abs(OsPressure.parseMemAvailableKb(meminfo) - 6144000.0) < 0.5);
        check("meminfo empty -> -1", OsPressure.parseMemAvailableKb("") == -1.0);

        // Level from the friend's calibration: mem >=5/15/30 => 1/2/3, cpu >=40/60/80 => 1/2/3, combined by max.
        check("mem 10 com cpu calma -> level 1 (calibracao 5/15/30)", OsPressure.levelFrom(2.0, 10.0) == 1);
        check("calm real (cpu 2, mem 3) stays 0", OsPressure.levelFrom(2.0, 3.0) == 0);
        check("mem just below 5 stays calm", OsPressure.levelFrom(2.0, 4.99) == 0);
        check("mem at 5 enters level 1", OsPressure.levelFrom(2.0, 5.0) == 1);
        check("cpu 50 -> level 1", OsPressure.levelFrom(50.0, 10.0) == 1);
        check("cpu 70 -> level 2", OsPressure.levelFrom(70.0, 10.0) == 2);
        check("mem 20 with calm cpu -> level 2", OsPressure.levelFrom(10.0, 20.0) == 2);
        check("mem 35 with calm cpu -> level 3", OsPressure.levelFrom(10.0, 35.0) == 3);
        check("max wins", OsPressure.levelFrom(85.0, 35.0) == 3);

        PressureLevel.Bands bands = new PressureLevel.Bands();
        check("first hot sample", bands.update(0, 2) == 0);
        check("transient severe spike", bands.update(1000, 3) == 0);
        check("sustained high", bands.update(2000, 2) == 2);
        for (int t = 3000; t < 18000; t += 1000) {
            check("lower pressure held at " + t, bands.update(t, 1) == 2);
        }
        check("returns to medium", bands.update(18000, 1) == 1);
        check("unavailable resets", bands.update(19000, -1) == 0);
        check("zero PSI is a valid sample", OsPressure.levelFrom(-1, 0) == 0);
        check("both PSI sources absent", OsPressure.levelFrom(-1, -1) == -1);

        var props = new java.util.Properties();
        props.setProperty("osPressureControl", "true");
        props.setProperty("osMemLevels", "8,16,32");
        OsPressure.configure(props, true, true);
        check("custom thresholds", OsPressure.levelFrom(0, 7) == 0);
        for (int second = 1; second <= 23; second++) {
            OsPressure.observe(second * 1000L, 3);
            if (second == 5) check("no early render step", OsPressure.capRenderDistance(12) == 12);
            if (second == 7) check("first render step", OsPressure.capRenderDistance(12) == 11);
        }
        check("virtual render cap", OsPressure.capRenderDistance(12) == 8);
        check("F2 reduces the lower server distance", OsPressure.capRenderDistance(7) == 3);
        check("render minimum", OsPressure.capRenderDistance(3) == 2);
        check("reduced particles", OsPressure.particleLimit(4000) == 3000);
        check("integrated simulation", OsPressure.simulationDistance(8) == 6);
        check("simulation minimum", OsPressure.simulationDistance(2) == 2);
        OsPressure.observe(27000, 3);
        check("sampling pause preserves committed caps", OsPressure.capRenderDistance(12) == 8
                && OsPressure.simulationDistance(8) == 6);
        for (int second = 28; second <= 42; second++) OsPressure.observe(second * 1000L, 0);
        check("cooldown holds", OsPressure.capRenderDistance(12) == 8);
        for (int second = 43; second <= 65; second++) OsPressure.observe(second * 1000L, 0);
        check("recovers budgets", OsPressure.capRenderDistance(12) == 12
                && OsPressure.simulationDistance(8) == 8 && OsPressure.particleLimit(4000) == 4000);
        OsPressure.configure(props, false, false);
        for (int second = 1; second <= 24; second++) OsPressure.observe(second * 1000L, 3);
        check("conflicts only suppress affected budgets", OsPressure.capRenderDistance(12) == 12
                && OsPressure.simulationDistance(8) == 8 && OsPressure.particleLimit(4000) == 3000);
        props.setProperty("osPressureShadow", "true");
        OsPressure.configure(props, true, true);
        for (int second = 1; second <= 24; second++) OsPressure.observe(second * 1000L, 3);
        check("shadow samples without acting", OsPressure.status().contains("3")
                && OsPressure.simulationDistance(8) == 8 && OsPressure.capRenderDistance(12) == 12
                && OsPressure.particleLimit(4000) == 4000);
        props.clear();
        OsPressure.configure(props, true, true);
        OsPressure.tick(25000, true);
        check("default off restores all budgets", OsPressure.simulationDistance(8) == 8
                && OsPressure.capRenderDistance(12) == 12 && OsPressure.particleLimit(4000) == 4000);

        System.out.println(failures == 0 ? "PASS: os pressure parsing" : "FAIL: " + failures);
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
