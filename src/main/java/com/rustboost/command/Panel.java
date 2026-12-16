package com.rustboost.command;

import com.rustboost.opt.GcPauseMonitor;
import com.rustboost.opt.MemoryGovernor;
import com.rustboost.opt.Tuning;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The chat dashboard: proportional bars and traffic-light colors, in the
 * layout approved by the owner. The math helpers are pure (see
 * tools/PanelCheck.java); only the Component builders touch Minecraft.
 */
public final class Panel {
    private Panel() {
    }

    // ------------------------------------------------------------------
    // Pure helpers (covered by tools/PanelCheck.java)
    // ------------------------------------------------------------------

    /** Filled segment count of a proportional bar: round(width * ratio). */
    public static int barFilled(int width, double ratio) {
        double r = Math.max(0.0, Math.min(1.0, ratio));
        return (int) Math.round(width * r);
    }

    /** Empty segment count of a proportional bar. */
    public static int barEmpty(int width, double ratio) {
        return width - barFilled(width, ratio);
    }

    /** Traffic-light for usage-style ratios: green to 70%, yellow to 85%. */
    public static String healthCode(double ratio) {
        if (ratio <= 0.70) {
            return "a";
        }
        return ratio <= 0.85 ? "e" : "c";
    }

    /** Traffic-light for FPS against a target: green from 95%, yellow from 60%. */
    public static String fpsCode(double fps, double target) {
        double ratio = target <= 0 ? 1.0 : fps / target;
        if (ratio >= 0.95) {
            return "a";
        }
        return ratio >= 0.60 ? "e" : "c";
    }

    /** Heap line like "4.7/10.0 GB". */
    public static String heapLine(double usedMb, double maxMb) {
        return String.format(Locale.ROOT, "%.1f/%.1f GB", usedMb / 1024.0, maxMb / 1024.0);
    }

    // ------------------------------------------------------------------
    // Component builders
    // ------------------------------------------------------------------

    private static MutableComponent bar(int width, double ratio, String code) {
        int filled = barFilled(width, ratio);
        return Component.literal("█".repeat(filled)).withStyle(colorFromCode(code))
                .append(Component.literal("░".repeat(width - filled)).withStyle(ChatFormatting.DARK_GRAY));
    }

    private static ChatFormatting colorFromCode(String code) {
        return switch (code) {
            case "a" -> ChatFormatting.GREEN;
            case "e" -> ChatFormatting.YELLOW;
            default -> ChatFormatting.RED;
        };
    }

    private static MutableComponent line(String label, MutableComponent content) {
        return Component.literal("  " + label + " ").withStyle(ChatFormatting.DARK_GRAY)
                .append(content);
    }

    private static MutableComponent section(String name) {
        return Component.literal("  ◆ ").withStyle(ChatFormatting.DARK_AQUA)
                .append(Component.literal(name).withStyle(ChatFormatting.AQUA));
    }

    private static MutableComponent statusDot(double ratio) {
        return Component.literal("● ").withStyle(colorFromCode(healthCode(ratio)));
    }

    /** The full /rustboost dashboard, in the owner's layout. */
    public static List<Component> dashboard() {
        List<Component> out = new ArrayList<>();
        double fps = Tuning.fps();
        double targetFps = 1000.0 / Tuning.targetFrameMs();
        double frameMs = Tuning.frameMsEwma();
        double tickMs = Tuning.tickMsEwma();
        double usedMb = MemoryGovernor.usedBytes() / 1024.0 / 1024.0;
        double maxMb = MemoryGovernor.maxBytes() / 1024.0 / 1024.0;
        double usage = MemoryGovernor.usage();
        int chunks = MemoryGovernor.targetDistance() > 0
                ? MemoryGovernor.targetDistance() : MemoryGovernor.baseDistance();

        out.add(section("THE JANITOR").append(Component.literal(Tuning.isEnabled() ? "   Ativo" : "   Pausado")
                .withStyle(Tuning.isEnabled() ? ChatFormatting.GREEN : ChatFormatting.GRAY)));
        out.add(line("Quadros", Component.literal(String.format(Locale.ROOT, "%.0f FPS  ·  %.1f ms", fps, frameMs))
                .withStyle(colorFromCode(fpsCode(fps, targetFps)))));
        out.add(line("Mundo", Component.literal(String.format(Locale.ROOT, "%.1f ms/tick  ·  %d chunks", tickMs, chunks))
                .withStyle(ChatFormatting.WHITE)));
        out.add(line("Heap", bar(8, usage, healthCode(usage)).append(Component.literal("  " + heapLine(usedMb, maxMb))
                .withStyle(ChatFormatting.WHITE))));
        out.add(action("Memória", "/rustboost memory").append("   ").append(action("Contadores", "/rustboost stats"))
                .append("   ").append(action("Motor", "/rustboost motor")));
        return out;
    }

    private static MutableComponent action(String label, String command) {
        return Component.literal(label).withStyle(style -> style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new net.minecraft.network.chat.ClickEvent(
                        net.minecraft.network.chat.ClickEvent.Action.RUN_COMMAND, command)));
    }

    public static List<Component> memoryPanel() {
        return List.of(section("MEMÓRIA"),
                line("Heap", Component.literal(heapLine(MemoryGovernor.usedBytes() / 1048576.0,
                        MemoryGovernor.maxBytes() / 1048576.0) + "  ·  " + levelName(MemoryGovernor.level()))
                        .withStyle(ChatFormatting.WHITE)),
                line("Coletor", Component.literal(String.format(Locale.ROOT, "%.0f ms/s  ·  maior pausa %.0f ms",
                        GcPauseMonitor.rateMsPerSec(), GcPauseMonitor.maxRecentPauseMs())).withStyle(ChatFormatting.WHITE)),
                line("Sistema", Component.literal(com.rustboost.opt.OsPressure.status()).withStyle(ChatFormatting.WHITE)));
    }

    /** Stats section alone, for /rustboost stats. */
    public static List<Component> statsPanel() {
        List<Component> out = new ArrayList<>();
        out.add(section("CONTADORES"));
        out.add(line("", Component.literal(com.rustboost.opt.FurnaceObservation.status()).withStyle(ChatFormatting.GRAY)));
        out.add(line("", Component.literal("Puladas/s: " + com.rustboost.opt.CullStats.perSecond(1)
                + " (5s: " + com.rustboost.opt.CullStats.perSecond(5)
                + " · 30s: " + com.rustboost.opt.CullStats.perSecond(30)
                + ") · total: " + Tuning.culledEntities()).withStyle(ChatFormatting.WHITE)));
        out.add(line("", Component.literal("Culling " + (Tuning.isEnabled() ? "LIGADO" : "DESLIGADO")
                + " · raio " + String.format(Locale.ROOT, "%.0f", Tuning.entityCullDistance())
                + " blocos · tier " + Tuning.tier()).withStyle(ChatFormatting.GRAY)));
        return out;
    }

    /** Profile section, for /rustboost perfil. */
    public static List<Component> perfilPanel() {
        List<Component> out = new ArrayList<>();
        out.add(section("PERFIL"));
        out.add(line("", Component.literal(com.rustboost.opt.Profiles.statusLine()).withStyle(ChatFormatting.WHITE)));
        out.add(line("", Component.literal("Opções: leve · médio · pesado · auto")
                .withStyle(ChatFormatting.GRAY)));
        return out;
    }

    /** Particle budget section, for /rustboost particulas. */
    public static List<Component> particulasPanel() {
        List<Component> out = new ArrayList<>();
        out.add(section("PARTÍCULAS"));
        out.add(line("", Component.literal(com.rustboost.opt.ParticleBudget.statusLine())
                .withStyle(ChatFormatting.WHITE)));
        return out;
    }

    /** Render engine section, for /rustboost motor. */
    public static List<Component> motorPanel(String engines) {
        List<Component> out = new ArrayList<>();
        out.add(section("MOTOR DE RENDER"));
        out.add(line("", Component.literal(engines).withStyle(ChatFormatting.WHITE)));
        out.add(line("", Component.literal("O mod não troca o motor — reduz o que ele desenha.")
                .withStyle(ChatFormatting.GRAY)));
        return out;
    }

    /** Green check confirmation line. */
    public static Component confirm(String message) {
        return Component.literal("Janitor  ›  ").withStyle(ChatFormatting.GREEN)
                .append(Component.literal(message).withStyle(ChatFormatting.WHITE));
    }

    private static String levelName(MemoryGovernor.Level level) {
        return switch (level) {
            case CRITICAL -> "CRÍTICA";
            case HIGH -> "ALTA";
            case MEDIUM -> "MÉDIA";
            default -> "CALMA";
        };
    }
}
