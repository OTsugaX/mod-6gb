package com.rustboost.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.rustboost.nativebridge.Kernels;
import com.rustboost.nativebridge.NativeLib;
import com.rustboost.opt.FurnaceObservation;
import com.rustboost.opt.Measure;
import com.rustboost.opt.MemoryGovernor;
import com.rustboost.opt.ParticleBudget;
import com.rustboost.opt.Profiles;
import com.rustboost.opt.Tuning;
import com.rustboost.opt.TuningConfig;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;

import java.util.Locale;

/** {@code /rustboost ...} - live status and tuning. */
public final class RustBoostCommand {
    private RustBoostCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("rustboost")
                .then(Commands.literal("status").executes(RustBoostCommand::status))
                .then(operatorCommand("on").executes(ctx -> toggle(ctx.getSource(), true)))
                .then(operatorCommand("off").executes(ctx -> toggle(ctx.getSource(), false)))
                .then(operatorCommand("reload").executes(RustBoostCommand::reload))
                .then(Commands.literal("stats").executes(RustBoostCommand::stats))
                .then(Commands.literal("ram").executes(RustBoostCommand::memory))
                .then(Commands.literal("memory")
                        .executes(RustBoostCommand::memory)
                        .then(operatorCommand("on").executes(ctx -> memoryToggle(ctx, true)))
                        .then(operatorCommand("off").executes(ctx -> memoryToggle(ctx, false))))
                .then(Commands.literal("perfil")
                        .executes(RustBoostCommand::profile)
                        .then(operatorCommand("leve").executes(ctx -> profileSet(ctx, "leve")))
                        .then(operatorCommand("medio").executes(ctx -> profileSet(ctx, "medio")))
                        .then(operatorCommand("pesado").executes(ctx -> profileSet(ctx, "pesado")))
                        .then(operatorCommand("auto").executes(ctx -> profileSet(ctx, "auto"))))
                .then(Commands.literal("motor").executes(RustBoostCommand::engine))
                .then(Commands.literal("particulas")
                        .executes(RustBoostCommand::particles)
                        .then(operatorCommand("on").executes(ctx -> particlesToggle(ctx, true)))
                        .then(operatorCommand("off").executes(ctx -> particlesToggle(ctx, false))))
                .then(operatorCommand("reset").executes(RustBoostCommand::reset))
                .then(operatorCommand("measure")
                        .executes(ctx -> measure(ctx, 10))
                        .then(Commands.argument("segundos", IntegerArgumentType.integer(3, 120))
                                .executes(ctx -> measure(ctx, IntegerArgumentType.getInteger(ctx, "segundos")))))
                .then(operatorCommand("target")
                        .then(Commands.argument("fps", DoubleArgumentType.doubleArg(10, 480))
                                .executes(RustBoostCommand::target)))
                .then(Commands.literal("nearest")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 32))
                                .executes(RustBoostCommand::nearest)))
                .executes(RustBoostCommand::status));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> operatorCommand(String name) {
        return Commands.literal(name).requires(source -> source.hasPermission(Commands.LEVEL_GAMEMASTERS));
    }

    private static int status(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        for (Component line : Panel.dashboard()) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** Live counters. Use it before and after a culling toggle to see the difference. */
    private static int stats(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        for (Component line : Panel.statsPanel()) {
            source.sendSuccess(() -> line, false);
        }
        if (Measure.isRunning()) {
            source.sendSuccess(() -> Component.literal("[RustBoost] " + Measure.progress()), false);
        }
        source.sendSuccess(() -> Component.literal("[RustBoost] " + MemoryGovernor.statusLine()), false);
        return 1;
    }

    private static int profile(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        for (Component line : Panel.perfilPanel()) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int profileSet(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, String name) {
        CommandSourceStack source = ctx.getSource();
        Profiles.Preset before = Profiles.current();
        Profiles.select(name);
        Profiles.Preset now = Profiles.current();
        if (now == null) {
            source.sendFailure(Component.literal("[RustBoost] perfil desconhecido: " + name));
            return 0;
        }
        sourceMessage(source, "perfil " + now.name() + " selecionado" + (before == now ? " (ja era o atual)" : ""));
        for (Component line : Panel.perfilPanel()) {
            source.sendSuccess(() -> line, false);
        }

        return 1;
    }

    /** Reports the graphics engine mods and what RustBoost can and cannot do about them. */
    private static int engine(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        String[][] known = {
                {"embeddium", "Embeddium"}, {"sodium", "Sodium"}, {"modernfix", "ModernFix"},
                {"ferritecore", "FerriteCore"}, {"krypton", "Krypton"}, {"radium", "Radium"},
                {"canary", "Canary"}, {"lithium", "Lithium"}
        };
        StringBuilder found = new StringBuilder();
        ModList modList = ModList.get();
        for (String[] pair : known) {
            if (modList != null && modList.isLoaded(pair[0])) {
                if (found.length() > 0) {
                    found.append(", ");
                }
                found.append(pair[1]);
            }
        }
        String list = found.length() == 0 ? "nenhum" : found.toString();
        for (Component line : Panel.motorPanel(list)) {
            source.sendSuccess(() -> line, false);
        }
        if (found.length() == 0) {
            source.sendSuccess(() -> Component.literal(
                    "  Para trocar o motor, instale Embeddium (NeoForge 1.21.1) + ModernFix e FerriteCore."), false);
        }
        return 1;
    }

    private static int particles(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        for (Component line : Panel.particulasPanel()) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int particlesToggle(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, boolean value) {
        CommandSourceStack source = ctx.getSource();
        ParticleBudget.setEnabled(value);
        sourceMessage(source, "limite de particulas " + (value ? "ligado" : "desligado"));
        for (Component line : Panel.particulasPanel()) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    /** Live memory pressure and the view distance the mod is using. */
    private static int memory(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        for (Component line : Panel.memoryPanel()) {
            source.sendSuccess(() -> line, false);
        }
        return 1;
    }

    private static int memoryToggle(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, boolean value) {
        CommandSourceStack source = ctx.getSource();
        MemoryGovernor.setEnabled(value);
        MemoryGovernor.tick();
        sourceMessage(source, "controle de memoria " + (value ? "ligado" : "desligado"));
        source.sendSuccess(() -> Component.literal("[RustBoost] " + MemoryGovernor.statusLine()), false);
        return 1;
    }

    private static int reset(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        Tuning.resetCounters();
        FurnaceObservation.resetCounters();
        sourceMessage(ctx.getSource(), "contadores zerados");
        return 1;
    }

    /**
     * Measures a fixed window: average fps, ms/frame, ms/tick and skipped draws
     * per second. Compare one run with culling on and one with culling off.
     */
    private static int measure(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, int seconds) {
        CommandSourceStack source = ctx.getSource();
        if (Measure.isRunning()) {
            sourceMessage(source, Measure.progress() + ". Aguarde o fim.");
            return 0;
        }
        Player player = source.getPlayer();
        Measure.start(seconds, player);
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[RustBoost] medindo por %d s com culling=%s, raio=%.0f. Fique parado e olhe na mesma direcao. Repita com /rustboost off para comparar.",
                seconds, Tuning.isEnabled() ? "on" : "off", Tuning.entityCullDistance())), true);
        return 1;
    }

    private static int toggle(CommandSourceStack source, boolean value) {
        Tuning.setEnabled(value);
        sourceMessage(source, value ? "Otimização ativada." : "Otimização pausada.");
        return 1;
    }

    private static int reload(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        TuningConfig.load();
        sourceMessage(source, "Configuração recarregada.");
        return 1;
    }

    private static int target(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        double fps = DoubleArgumentType.getDouble(ctx, "fps");
        Tuning.setTargetFps(fps);
        sourceMessage(ctx.getSource(), String.format(Locale.ROOT, "Meta ajustada para %.0f FPS (%.2f ms).", fps, Tuning.targetFrameMs()));
        return 1;
    }

    /**
     * Runs the native nearest-neighbour kernel over the entities of this level.
     * Useful to see the native layer working on a busy world.
     */
    private static int nearest(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        int k = IntegerArgumentType.getInteger(ctx, "count");
        CommandSourceStack source = ctx.getSource();
        ServerLevel level = source.getLevel();

        int capacity = 4096;
        double[] xs = new double[capacity];
        double[] ys = new double[capacity];
        double[] zs = new double[capacity];
        int n = 0;
        for (Entity entity : level.getAllEntities()) {
            if (n == capacity) {
                break;
            }
            xs[n] = entity.getX();
            ys[n] = entity.getY();
            zs[n] = entity.getZ();
            n++;
        }
        double[] px = xs;
        double[] py = ys;
        double[] pz = zs;
        int count = n;
        int[] out = new int[k];
        var pos = source.getPosition();
        int found = Kernels.nearestK(pos.x, pos.y, pos.z, Double.MAX_VALUE, px, py, pz, count, k, out);

        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[RustBoost] nearest kernel over %d entities -> %d results (%s path)",
                count, found, NativeLib.available() ? "native" : "java")), false);

        java.util.List<Entity> all = new java.util.ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            all.add(entity);
            if (all.size() >= count) {
                break;
            }
        }
        for (int i = 0; i < found; i++) {
            int idx = out[i];
            if (idx < 0 || idx >= all.size()) {
                continue;
            }
            Entity entity = all.get(idx);
            source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                    " - %s at %.1f %.1f %.1f", entity.getType().toString(),
                    entity.getX(), entity.getY(), entity.getZ())), false);
        }
        return Math.max(1, found);
    }

    private static void sourceMessage(CommandSourceStack source, String message) {
        source.sendSuccess(() -> Panel.confirm(message), true);
    }
}
