package com.rustboost.opt;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;

/**
 * F2 (author's advanced plan): OS pressure, read from the system - not the JVM.
 *
 * <p>Control sources: /proc/pressure/{cpu,memory} (PSI "some avg10" lines). Read-only, no network, no credentials. The
 * pure parsing helpers are covered by tools/OsPressureCheck.java.</p>
 */
public final class OsPressure {
    private OsPressure() {
    }

    // Calibration from the author's plan (levels 1/2/3).
    private static final double[] CPU_LEVELS = {40.0, 60.0, 80.0};
    private static final double[] MEM_LEVELS = {5.0, 15.0, 30.0};

    private static double[] cpuLevels = CPU_LEVELS;
    private static double[] memLevels = MEM_LEVELS;
    private static final PressureLevel.Bands bands = new PressureLevel.Bands();
    private static final FeatureGuard guard = new FeatureGuard("os-pressure", 3, 5000, 0);
    private static boolean enabled;
    private static volatile boolean shadow;
    private static volatile int level;
    private static volatile int clientBase = Integer.MAX_VALUE;
    private static volatile boolean simulationCompatible;
    private static volatile int renderReduction;
    private static long lastStepMs;
    private static long lastSampleMs;
    private static boolean renderCompatible = true;

    static synchronized boolean configure(Properties props, boolean allowRender, boolean allowSimulation) {
        enabled = Boolean.parseBoolean(props.getProperty("osPressureControl", "false"));
        cpuLevels = thresholds(props.getProperty("osCpuLevels", ""), CPU_LEVELS);
        memLevels = thresholds(props.getProperty("osMemLevels", ""), MEM_LEVELS);
        shadow = Boolean.parseBoolean(props.getProperty("osPressureShadow", "false"));
        simulationCompatible = allowSimulation;
        renderCompatible = allowRender;
        reset();
        return enabled || shadow;
    }

    private static double[] thresholds(String raw, double[] defaults) {
        String[] values = raw.split(",", -1);
        if (values.length != 3) return defaults;
        double[] parsed = new double[3];
        double previous = 0;
        try {
            for (int i = 0; i < values.length; i++) {
                double value = Double.parseDouble(values[i].trim());
                if (!(value > previous && value <= 100)) return defaults;
                parsed[i] = value;
                previous = value;
            }
        } catch (NumberFormatException ignored) {
            return defaults;
        }
        return parsed;
    }

    static synchronized void writeConfig(Properties props) {
        props.setProperty("osPressureControl", Boolean.toString(enabled));
        props.setProperty("osPressureShadow", Boolean.toString(shadow));
        props.setProperty("osCpuLevels", formatLevels(cpuLevels));
        props.setProperty("osMemLevels", formatLevels(memLevels));
    }

    private static String formatLevels(double[] values) {
        return values[0] + "," + values[1] + "," + values[2];
    }

    private static void reset() {
        level = bands.update(0, -1);
        renderReduction = 0;
        lastStepMs = 0;
        lastSampleMs = 0;
    }

    static synchronized void tick(long nowMs, boolean tuningEnabled) {
        if ((!enabled && !shadow) || !tuningEnabled || !guard.allow(nowMs)) {
            reset();
            return;
        }
        int raw = sampleLevel();
        if (raw < 0) {
            guard.recordFailure(nowMs);
            reset();
            return;
        }
        guard.recordSuccess(nowMs);
        observe(nowMs, raw);
    }

    static synchronized void observe(long nowMs, int raw) {
        if (lastSampleMs != 0 && nowMs - lastSampleMs > 2500) {
            bands.restartDwell(nowMs);
            lastStepMs = nowMs;
        }
        lastSampleMs = nowMs;
        level = bands.update(nowMs, raw);
        int desired = renderCompatible ? Math.max(0, level - 1) * 2 : 0;
        if (desired == renderReduction) {
            lastStepMs = nowMs;
        } else if (nowMs - lastStepMs >= 5000) {
            renderReduction += Integer.signum(desired - renderReduction);
            lastStepMs = nowMs;
        }
    }

    static void setClientBase(int chunks) {
        clientBase = chunks;
    }

    public static int capRenderDistance(int vanilla) {
        if (shadow || renderReduction == 0) return vanilla;
        return Math.min(vanilla, Math.max(2, clientBase - renderReduction));
    }

    public static int simulationDistance(int base) {
        return !shadow && simulationCompatible && level == 3 ? Math.max(2, base - 2) : base;
    }

    static int particleLimit(int base) {
        return !shadow && level > 0 ? base - base / 4 : base;
    }

    public static synchronized String mode() {
        if (shadow) return "Sombra";
        return enabled ? "Ativa" : "Off";
    }

    public static synchronized void setMode(String mode) {
        shadow = "Sombra".equals(mode);
        enabled = "Ativa".equals(mode);
        reset();
    }

    public static String status() {
        return "osPressure=" + level + (shadow ? " (shadow)" : "");
    }

    /** Parses the "some avg10=NN.NN" value from a /proc/pressure line block. -1 when absent. */
    public static double parsePsiSomeAvg10(String content) {
        if (content == null) {
            return -1.0;
        }
        for (String line : content.split("\n")) {
            line = line.trim();
            if (line.startsWith("some ")) {
                for (String token : line.split("\\s+")) {
                    if (token.startsWith("avg10=")) {
                        try {
                            double avg = Double.parseDouble(token.substring("avg10=".length()));
                            return avg >= 0 && avg <= 100 ? avg : -1.0;
                        } catch (NumberFormatException e) {
                            return -1.0;
                        }
                    }
                }
            }
        }
        return -1.0;
    }

    /** Parses MemAvailable (kB) from /proc/meminfo content. -1 when absent. */
    public static double parseMemAvailableKb(String content) {
        if (content == null) {
            return -1.0;
        }
        for (String line : content.split("\n")) {
            if (line.startsWith("MemAvailable:")) {
                String value = line.substring("MemAvailable:".length()).replace("kB", "").trim();
                try {
                    return Double.parseDouble(value);
                } catch (NumberFormatException e) {
                    return -1.0;
                }
            }
        }
        return -1.0;
    }

    /** Combined pressure level (0-3) from cpu and memory PSI avg10 values (percent). */
    public static synchronized int levelFrom(double cpuAvg10, double memAvg10) {
        if (cpuAvg10 < 0 && memAvg10 < 0) return -1;
        int level = 0;
        for (double t : cpuLevels) {
            if (cpuAvg10 >= t && level < 3) {
                level++;
            }
        }
        int memLevel = 0;
        for (double t : memLevels) {
            if (memAvg10 >= t && memLevel < 3) {
                memLevel++;
            }
        }
        return Math.max(level, memLevel);
    }

    /** One OS sample: returns the combined level (0-3), or -1 when nothing is readable. */
    public static int sampleLevel() {
        double cpu = parsePsiSomeAvg10(readFile("/proc/pressure/cpu"));
        double mem = parsePsiSomeAvg10(readFile("/proc/pressure/memory"));
        return levelFrom(cpu, mem);
    }

    private static String readFile(String path) {
        try {
            return Files.readString(Path.of(path));
        } catch (IOException | SecurityException e) {
            return "";
        }
    }

    /** Human line for logs. */
    public static String describe(double cpuAvg10, double memAvg10) {
        return String.format(Locale.ROOT, "os cpu=%.1f%% mem=%.1f%%", cpuAvg10, memAvg10);
    }
}
