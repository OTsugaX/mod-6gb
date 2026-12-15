package com.rustboost.opt;

import com.rustboost.RustBoost;

import java.util.Locale;

/**
 * Ready-made performance presets.
 *
 * <p>The values are plain numbers and enum names, so this class is safe on a
 * dedicated server. Only the client applies the video options (see
 * {@code ClientGovernor}); the server applies the simulation distance.</p>
 */
public final class Profiles {
    public record Preset(String name, int renderDistance, int simulationDistance, String graphics,
                         String particles, String clouds, int mipmap, int fpsLimit,
                         boolean entityShadows, int biomeBlend) {
    }

    /** Smallest picture that still shows the world. */
    public static final Preset LEVE = new Preset("leve", 5, 5, "FAST", "MINIMAL", "OFF", 0, 60, false, 0);
    /** Daily play on a weak PC. */
    public static final Preset MEDIO = new Preset("medio", 8, 6, "FAST", "DECREASED", "FAST", 2, 70, false, 2);
    /** Good looking, for a PC that can take it. */
    public static final Preset PESADO = new Preset("pesado", 12, 8, "FANCY", "ALL", "FAST", 4, 120, true, 2);

    private static volatile Preset current;
    private static volatile boolean pending;

    private Profiles() {
    }

    /** Reads the preset by name. Returns null for an unknown name. */
    public static Preset byName(String name) {
        if (name == null) {
            return null;
        }
        return switch (name.trim().toLowerCase(Locale.ROOT)) {
            case "leve", "low", "baixo" -> LEVE;
            case "medio", "medium", "médio" -> MEDIO;
            case "pesado", "high", "alto" -> PESADO;
            case "auto", "automatico" -> auto();
            default -> null;
        };
    }

    /** Picks a preset from the heap the game was started with. */
    public static Preset auto() {
        long max = Runtime.getRuntime().maxMemory();
        double gb = max / 1024.0 / 1024.0 / 1024.0;
        if (gb < 3.5) {
            return LEVE;
        }
        if (gb < 6.5) {
            return MEDIO;
        }
        return PESADO;
    }

    public static void select(String name) {
        Preset preset = byName(name);
        if (preset == null) {
            return;
        }
        current = preset;
        pending = true;
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] Profile {} selected: render {} chunks, simulation {}, graphics {}.",
                preset.name(), preset.renderDistance(), preset.simulationDistance(), preset.graphics());
    }

    public static Preset current() {
        return current;
    }

    /** True once after a new preset is selected. The client consumes it. */
    public static boolean takePending() {
        if (!pending) {
            return false;
        }
        pending = false;
        return true;
    }

    public static String statusLine() {
        Preset preset = current;
        if (preset == null) {
            return "perfil=nenhum (use /rustboost perfil leve|medio|pesado|auto)";
        }
        return String.format(Locale.ROOT,
                "perfil=%s render=%d simulacao=%d graficos=%s particulas=%s nuvens=%s mipmap=%d limiteFps=%d sombras=%s",
                preset.name(), preset.renderDistance(), preset.simulationDistance(), preset.graphics(),
                preset.particles(), preset.clouds(), preset.mipmap(), preset.fpsLimit(),
                preset.entityShadows() ? "on" : "off");
    }

    static void applyConfig(String name) {
        Preset preset = byName(name);
        if (preset != null) {
            current = preset;
        }
    }

    static String configName() {
        Preset preset = current;
        return preset == null ? "" : preset.name();
    }
}
