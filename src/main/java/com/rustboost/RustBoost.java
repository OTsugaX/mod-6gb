package com.rustboost;

import com.mojang.logging.LogUtils;
import com.rustboost.command.RustBoostCommand;
import com.rustboost.nativebridge.NativeLib;
import com.rustboost.opt.Tuning;
import com.rustboost.opt.TuningConfig;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;

/**
 * RustBoost: live optimization for NeoForge 1.21.1.
 *
 * The mod samples frame and tick time at runtime, moves its culling thresholds
 * with a governor written in Rust, and culls entity rendering with a batch
 * distance kernel that also runs in Rust. If the native library cannot load,
 * pure Java fallbacks keep the mod working.
 */
@Mod(RustBoost.MOD_ID)
public final class RustBoost {
    public static final String MOD_ID = "rustboost";
    public static final Logger LOGGER = LogUtils.getLogger();

    public RustBoost(IEventBus modEventBus, ModContainer modContainer) {
        TuningConfig.load();
        NativeLib.load();
        Tuning.logStartup();
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        RustBoostCommand.register(event.getDispatcher());
    }
}
