package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.Path;
import java.util.Properties;

/** Small properties file in the {@code config} folder. No third party config library. */
public final class TuningConfig {
    private static final String FILE_NAME = "rustboost.properties";

    private TuningConfig() {
    }

    /** Null when the loader is not running (for example in a headless check). */
    private static Path path() {
        try {
            Path dir = FMLPaths.CONFIGDIR.get();
            return dir == null ? null : dir.resolve(FILE_NAME);
        } catch (Throwable t) {
            return null;
        }
    }

    public static void load() {
        Path path = path();
        if (path == null) {
            return;
        }
        Properties props = new Properties();
        if (Files.isRegularFile(path)) {
            try (InputStream in = Files.newInputStream(path)) {
                props.load(in);
            } catch (IOException e) {
                RustBoost.LOGGER.warn("[RustBoost] Could not read {}", path, e);
            }
        }
        boolean enabled = Boolean.parseBoolean(props.getProperty("enabled", "true"));
        double targetFps = parseDouble(props, "targetFps", 60.0);
        double radius = parseDouble(props, "cullRadius", 96.0);
        Tuning.applyConfig(enabled, targetFps, radius);

        boolean memoryControl = Boolean.parseBoolean(props.getProperty("memoryControl", "true"));
        int minViewDistance = (int) parseDouble(props, "minViewDistance", 6.0);
        double memoryHigh = parseDouble(props, "memoryHigh", 0.82);
        double memoryCritical = parseDouble(props, "memoryCritical", 0.90);
        int baseViewDistance = (int) parseDouble(props, "baseViewDistance", 0.0);
        MemoryGovernor.applyConfig(memoryControl, minViewDistance, memoryHigh, memoryCritical, baseViewDistance);
        boolean gcPauseControl = Boolean.parseBoolean(props.getProperty("gcPauseControl", "false"));
        double gcPauseTargetMs = parseDouble(props, "gcPauseTargetMs", 200.0);
        GcPauseMonitor.configure(gcPauseControl, gcPauseTargetMs);

        boolean allowRender = !ModList.get().isLoaded("sodium")
                && !ModList.get().isLoaded("embeddium");
        boolean allowSimulation = !ModList.get().isLoaded("c2me");
        boolean osSampling = OsPressure.configure(props, allowRender, allowSimulation);
        if (!allowSimulation && osSampling) {
            RustBoost.LOGGER.info("[RustBoost] OS simulation cap disabled for C2ME.");
        }
        if (!allowRender && osSampling) {
            RustBoost.LOGGER.info("[RustBoost] OS render cap disabled for the installed renderer.");
        }
        FurnaceObservation.configure(Boolean.parseBoolean(props.getProperty("furnaceShadow", "false")),
                (int) parseDouble(props, "maxSleepTicks", 16),
                !ModList.get().isLoaded("lithium") && !ModList.get().isLoaded("radium"));
        Profiles.applyConfig(props.getProperty("profile", ""));
        boolean fpsControl = Boolean.parseBoolean(props.getProperty("fpsControl", "true"));
        int fpsBase = (int) parseDouble(props, "fpsBaseDistance", 0.0);
        ViewBudget.applyConfig(fpsControl, fpsBase);

        boolean particleControl = Boolean.parseBoolean(props.getProperty("particlesControl", "true"));
        int maxParticles = (int) parseDouble(props, "maxParticles", 4000.0);
        ParticleBudget.applyConfig(particleControl, maxParticles);

        boolean telemetry = Boolean.parseBoolean(props.getProperty("telemetry", "true"));
        Telemetry.configure(telemetry);
    }

    public static synchronized void save() {
        Path path = path();
        if (path == null) {
            return;
        }
        Properties props = new Properties();
        props.setProperty("enabled", Boolean.toString(Tuning.isEnabled()));
        props.setProperty("targetFps", String.format(java.util.Locale.ROOT, "%.0f", 1000.0 / Tuning.targetFrameMs()));
        props.setProperty("cullRadius", String.format(java.util.Locale.ROOT, "%.1f", Tuning.entityCullDistance()));
        props.setProperty("memoryControl", Boolean.toString(MemoryGovernor.isEnabled()));
        props.setProperty("minViewDistance", Integer.toString(MemoryGovernor.minDistance()));
        props.setProperty("memoryHigh", String.format(java.util.Locale.ROOT, "%.2f", MemoryGovernor.highThreshold()));
        props.setProperty("memoryCritical", String.format(java.util.Locale.ROOT, "%.2f", MemoryGovernor.criticalThreshold()));
        props.setProperty("baseViewDistance", Integer.toString(MemoryGovernor.baseDistance()));
        props.setProperty("gcPauseControl", Boolean.toString(GcPauseMonitor.isEnabled()));
        props.setProperty("gcPauseTargetMs", String.format(java.util.Locale.ROOT, "%.0f", GcPauseMonitor.targetMs()));
        props.setProperty("profile", Profiles.configName());
        props.setProperty("fpsControl", Boolean.toString(ViewBudget.isEnabled()));
        props.setProperty("fpsBaseDistance", Integer.toString(ViewBudget.base()));
        props.setProperty("particlesControl", Boolean.toString(ParticleBudget.isEnabled()));
        props.setProperty("maxParticles", Integer.toString(ParticleBudget.maxPerSecond()));
        props.setProperty("furnaceShadow", Boolean.toString(FurnaceObservation.requested()));
        props.setProperty("maxSleepTicks", Integer.toString(FurnaceObservation.interval()));
        OsPressure.writeConfig(props);
        props.setProperty("telemetry", Boolean.toString(Telemetry.isEnabled()));
        try {
            Files.createDirectories(path.getParent());
            Path temp = Files.createTempFile(path.getParent(), "rustboost-", ".tmp");
            try {
                try (OutputStream out = Files.newOutputStream(temp)) {
                    props.store(out, "RustBoost - live optimization settings");
                }
                try {
                    Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException ignored) {
                    Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
        } catch (IOException e) {
            RustBoost.LOGGER.warn("[RustBoost] Could not write {}", path, e);
        }
    }

    static double parseDouble(Properties props, String key, double fallback) {
        String raw = props.getProperty(key);
        if (raw == null) return fallback;
        try {
            double value = Double.parseDouble(raw.trim());
            if (Double.isFinite(value)) return value;
        } catch (NumberFormatException ignored) {
            // Malformed and non-finite numbers use the same recovery path.
        }
        RustBoost.LOGGER.warn("[RustBoost] Invalid numeric setting {}; using {}", key, fallback);
        return fallback;
    }
}
