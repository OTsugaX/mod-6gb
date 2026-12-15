package com.rustboost.client;

import com.rustboost.nativebridge.NativeLib;
import com.rustboost.opt.*;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

public final class JanitorScreen extends OptionsSubScreen {
    JanitorScreen(Screen parent) {
        super(parent, Minecraft.getInstance().options, Component.literal("The Janitor").withStyle(ChatFormatting.AQUA));
    }

    @Override
    protected void addOptions() {
        section("Desempenho");
        list.addSmall(toggle("Raio adaptativo", Tuning.isEnabled(), Tuning::setEnabled,
                        "Adapta o raio de desenho das entidades ao tempo de quadro. Também habilita a atuação da F2."),
                choice("Meta de FPS", (int) Math.round(1000 / Tuning.targetFrameMs()),
                        List.of(30, 45, 60, 75, 90, 120, 144, 165, 240), fps -> Tuning.setTargetFps(fps),
                        "Meta usada pelo ajuste automático. O limite de FPS do Minecraft é independente."));
        list.addSmall(toggle("Distância por FPS", ViewBudget.isEnabled(), ViewBudget::setEnabled,
                        "Reduz a distância de visão quando o tempo de quadro sobe."),
                toggle("Controle de heap", MemoryGovernor.isEnabled(), MemoryGovernor::setEnabled,
                        "Ajusta a distância de visão quando a memória Java fica sob pressão."));
        list.addSmall(toggle("Filtrar partículas", ParticleBudget.isEnabled(), ParticleBudget::setEnabled,
                        "Limita quantas partículas novas podem aparecer por segundo."),
                choice("Partículas/s", ParticleBudget.maxPerSecond(), List.of(500, 1000, 2000, 4000, 8000, 16000),
                        ParticleBudget::setMaxPerSecond, "Orçamento de novas partículas por segundo."));

        section("Memória e diagnóstico");
        list.addSmall(toggle("Controle de GC", GcPauseMonitor.isEnabled(), on -> {
                    GcPauseMonitor.configure(on, GcPauseMonitor.targetMs());
                    TuningConfig.save();
                }, "Considera pausas do coletor de lixo ao ajustar o orçamento de memória."),
                choice("Alvo GC (ms)", (int) Math.round(GcPauseMonitor.targetMs()), List.of(100, 150, 200, 250, 300, 400),
                        ms -> {
                            GcPauseMonitor.configure(GcPauseMonitor.isEnabled(), ms);
                            TuningConfig.save();
                        }, "Duração de pausa usada como referência pelo controle de GC."));
        list.addSmall(choice("Pressão do SO", OsPressure.mode(), List.of("Off", "Sombra", "Ativa"),
                        mode -> {
                            OsPressure.setMode(mode);
                            TuningConfig.save();
                        }, "Linux PSI. Sombra apenas acompanha o nível. Ativa ajusta partículas e distâncias."),
                toggle("Telemetria CSV", Telemetry.isEnabled(), on -> {
                    Telemetry.configure(on);
                    TuningConfig.save();
                }, "Grava amostras locais por segundo na pasta logs enquanto você joga."));

        list.addSmall(toggle("Sonda de fornalhas", FurnaceObservation.requested(), FurnaceObservation::setEnabled,
                "No mundo local, compara o NBT antes e depois de ticks candidatos. Mantém todos os ticks."), null);

        section("Perfis de vídeo");
        list.addSmall(profile("Leve", "leve"), profile("Médio", "medio"));
        list.addSmall(profile("Pesado", "pesado"), profile("Automático", "auto"));
        section("Motor de cálculo · " + (NativeLib.available() ? "Rust / JNI" : "Java"));
    }

    private Button profile(String label, String name) {
        return Button.builder(Component.literal(label), button -> {
            Profiles.Preset preset = Profiles.byName(name);
            minecraft.setScreen(new ConfirmScreen(accept -> {
                if (accept) {
                    Profiles.select(name);
                    ClientGovernor.applyProfile();
                }
                minecraft.setScreen(this);
            }, Component.literal("Aplicar perfil " + preset.name() + "?"),
                    Component.literal("Substitui suas opções de vídeo, incluindo gráficos, nuvens, sombras, partículas e VSync. "
                            + "Renderização: " + preset.renderDistance() + " chunks. Simulação: "
                            + preset.simulationDistance() + ". Limite: " + preset.fpsLimit() + " FPS.")));
        }).width(150).build();
    }

    private void section(String title) {
        list.addSmall(new StringWidget(310, 20, Component.literal(title).withStyle(ChatFormatting.AQUA), font).alignLeft(), null);
    }

    private static CycleButton<Boolean> toggle(String name, boolean current, Consumer<Boolean> change, String help) {
        return CycleButton.onOffBuilder(current).withTooltip(value -> Tooltip.create(Component.literal(help)))
                .create(Component.literal(name), (button, value) -> change.accept(value));
    }

    private static <T> CycleButton<T> choice(String name, T current, List<T> values, Consumer<T> change, String help) {
        return CycleButton.<T>builder(value -> Component.literal(value.toString())).withValues(values)
                .withInitialValue(current).withTooltip(value -> Tooltip.create(Component.literal(help)))
                .create(Component.literal(name), (button, value) -> change.accept(value));
    }
}
