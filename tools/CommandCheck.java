package com.rustboost.command;

import com.mojang.brigadier.CommandDispatcher;
import com.rustboost.opt.FurnaceObservation;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/** Runs the production command tree with ordinary and operator sources. */
public final class CommandCheck {
    public static void main(String[] args) throws Exception {
        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        RustBoostCommand.register(dispatcher);
        var player = source(0);
        var moderator = source(1);
        var operator = source(2);

        for (String command : List.of("", " status", " stats", " ram", " memory", " perfil",
                " motor", " particulas", " nearest 2")) {
            require(parses(dispatcher, player, "rustboost" + command), "player access to rustboost" + command);
        }
        for (String command : List.of("on", "off", "reload", "reset", "measure", "measure 3", "target 60",
                "memory on", "memory off", "perfil leve", "perfil medio", "perfil pesado", "perfil auto",
                "particulas on", "particulas off")) {
            String input = "rustboost " + command;
            require(!parses(dispatcher, player, input), "player denied " + input);
            require(!parses(dispatcher, moderator, input), "level 1 denied " + input);
            require(parses(dispatcher, operator, input), "operator allowed " + input);
        }

        FurnaceObservation.record(false);
        FurnaceObservation.record(true);
        require(FurnaceObservation.status().endsWith("2 previsões · 1 divergências"), "observations recorded");
        require(dispatcher.execute("rustboost reset", operator) == 1, "operator reset");
        require(FurnaceObservation.status().endsWith("0 previsões · 0 divergências"), "observations reset");
        System.out.println("PASS: command permissions and furnace counter reset");
    }

    private static CommandSourceStack source(int level) {
        return new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, level,
                "test", Component.literal("test"), null, null);
    }

    private static boolean parses(CommandDispatcher<CommandSourceStack> dispatcher, CommandSourceStack source,
                                  String command) {
        var result = dispatcher.parse(command, source);
        return !result.getReader().canRead() && result.getContext().getCommand() != null;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
