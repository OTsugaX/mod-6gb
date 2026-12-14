# RustBoost — pacote de contexto para outra IA de código

Copie **este arquivo inteiro** e cole na outra IA. Ele traz o objetivo, as regras do projeto e o código-fonte completo. Depois mande o que você quer mudar.

---

## 1. Briefing (leia primeiro)

Você vai trabalhar em um mod de Minecraft.

- Nome: **RustBoost**.
- Versão do jogo: **Minecraft 1.21.1**.
- Loader: **NeoForge 21.1.268**.
- Java: **21**.
- Build: **Gradle 8.12** + plugin `net.neoforged.moddev` 2.0.150.
- Camada nativa: **Rust** (`jni` 0.21), compilada por `cargo` e copiada para `src/main/resources` pelo Gradle.
- Objetivo do mod: fazer PCs fracos rodarem modpacks pesados. O mod reduz a carga ao vivo, mesmo que o jogo fique um pouco feio.

### O que o mod faz hoje

1. **Culling de entidades**: pula o render de entidades fora do campo de visão ou muito longe. Roda em lote por frame, não por entidade.
2. **Medição**: `/rustboost stats`, `/rustboost measure <segundos>`, `/rustboost reset`. Conta entidades puladas por segundo.
3. **Memória**: `/rustboost memory` mostra a pressão de heap. Baixa a distância de render quando a RAM aperta. Tem fallback em Java se a lib nativa não carregar.
4. **Perfis**: `/rustboost perfil leve|medio|pesado|auto`. Ajusta opções reais do cliente (gráficos, nuvens, mipmap, sombra, partículas, limite de FPS) e a distância de simulação.
5. **Governador de FPS**: mede o FPS e sobe ou desce a distância de render ao vivo, entre a distância base e um mínimo do perfil.
6. **Limite de partículas**: `/rustboost particulas on|off`. Descarta partículas acima de N por segundo.
7. **Diagnóstico de motor**: `/rustboost motor` avisa se Embeddium, ModernFix ou FerriteCore estão instalados. O mod **não** troca o motor de render gráfico; isso só é possível com esses mods.

### Regras do projeto (siga sempre)

- Responda em português, com frases curtas e palavras comuns.
- Não chame código nativo por entidade. Use lote por frame.
- Todo mixin leva `remap = false`. O NeoForge 21.1 roda Mojmap em produção e não usa refmap.
- Classes que usam API de cliente ficam separadas. O servidor dedicado não pode carregar classe de cliente. Por isso existe `Profiles` (só números e strings) e `ClientGovernor` (só cliente).
- Só um lugar escreve a distância de render. Hoje é `ClientGovernor` e `ServerGovernor` pelo `ViewBudget`. Não crie um segundo escritor.
- Se a lib nativa falhar, o caminho Java tem que dar o mesmo resultado.
- Não implemente congelamento de tick de entidade longe. Isso quebra farms.
- Sempre compile e rode as checagens antes de dizer que terminou.

### Como compilar

```bash
# nativo
cd native/rustboost && cargo build --release && cargo test
# java + jar (build oficial, precisa de 6 GB de RAM livre)
./gradlew build
```

Jar de saída: `build/libs/rustboost-0.1.0.jar`.

### Checagens rápidas sem abrir o jogo

```bash
java -cp "/tmp/apout:$(cat /tmp/cp_full.txt)" BudgetCheck
java -cp "/tmp/apout:$(cat /tmp/cp_full.txt)" com.rustboost.opt.MemoryGovernorCheck
```

### Árvore de arquivos

```
build.gradle
gradle.properties
settings.gradle
src/main/resources/META-INF/neoforge.mods.toml
src/main/resources/rustboost.mixins.json
src/main/resources/assets/rustboost/lang/en_us.json
src/main/java/com/rustboost/RustBoost.java
src/main/java/com/rustboost/command/RustBoostCommand.java
src/main/java/com/rustboost/mixin/EntityRenderDispatcherMixin.java
src/main/java/com/rustboost/mixin/ClientLevelParticleMixin.java
src/main/java/com/rustboost/nativebridge/NativeLib.java
src/main/java/com/rustboost/nativebridge/Kernels.java
src/main/java/com/rustboost/opt/Tuning.java
src/main/java/com/rustboost/opt/TuningConfig.java
src/main/java/com/rustboost/opt/CullCache.java
src/main/java/com/rustboost/opt/CullStats.java
src/main/java/com/rustboost/opt/Measure.java
src/main/java/com/rustboost/opt/MemoryGovernor.java
src/main/java/com/rustboost/opt/ServerGovernor.java
src/main/java/com/rustboost/opt/ClientGovernor.java
src/main/java/com/rustboost/opt/ViewBudget.java
src/main/java/com/rustboost/opt/ParticleBudget.java
src/main/java/com/rustboost/opt/Profiles.java
native/rustboost/Cargo.toml
native/rustboost/src/lib.rs
native/rustboost/src/kernels.rs
tools/BudgetCheck.java
tools/MemoryGovernorCheck.java
tools/JniSmokeTest.java
```

### Pedido em aberto

O autor quer chegar ao ponto em que PCs fracos rodem modpacks pesados. Melhorias já mapeadas e ainda não feitas:

- esconder nome e sombra de entidade longe;
- reduzir atlas, mipmap e caches de textura por pressão de RAM;
- perfil automático na primeira execução;
- culling de partículas e de blocos de entidade (BE) por distância.

---

## 2. Código-fonte completo

Os blocos abaixo são os arquivos do projeto, um por um. Recrie cada arquivo com o caminho indicado no título do bloco.

### `build.gradle`

````groovy
plugins {
    id 'java'
    id 'net.neoforged.moddev' version '2.0.150'
}

version = mod_version
group = mod_group_id

base {
    archivesName = mod_id
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(21)
}

neoForge {
    version = neo_version
    validateAccessTransformers = true

    runs {
        client {
            client()
            gameDirectory = file('run/client')
        }
        server {
            server()
            programArgument '--nogui'
            gameDirectory = file('run/server')
        }
    }

    mods {
        rustboost {
            sourceSet sourceSets.main
        }
    }
}

// ---------------------------------------------------------------------------
// Rust native layer
// ---------------------------------------------------------------------------
def nativeDir = layout.projectDirectory.dir('native/rustboost')
def nativesOut = layout.buildDirectory.dir('generated/natives')

def cargoOnPath = {
    def name = System.getProperty('os.name').toLowerCase(Locale.ROOT).contains('win') ? 'cargo.exe' : 'cargo'
    def path = System.getenv('PATH') ?: ''
    return path.split(File.pathSeparator).any { dir -> dir && new File(dir, name).canExecute() }
}

def hostPlatform = {
    def os = System.getProperty('os.name').toLowerCase(Locale.ROOT)
    def arch = System.getProperty('os.arch').toLowerCase(Locale.ROOT)
    def osPart = os.contains('win') ? 'windows' : (os.contains('mac') ? 'macos' : 'linux')
    def archPart = (arch.contains('aarch64') || arch.contains('arm64')) ? 'aarch64' : 'x86_64'
    def libName = osPart == 'windows' ? 'rustboost.dll' : (osPart == 'macos' ? 'librustboost.dylib' : 'librustboost.so')
    [dir: "${osPart}-${archPart}", lib: libName]
}

tasks.register('cargoBuild', Exec) {
    group = 'build'
    description = 'Builds the Rust native library for the host platform.'
    workingDir = nativeDir.asFile
    onlyIf {
        if (project.hasProperty('skipNative')) {
            logger.lifecycle('[rustboost] Native build skipped (-PskipNative).')
            return false
        }
        if (!cargoOnPath()) {
            logger.warn('[rustboost] cargo not found on PATH, the mod will use the Java fallback. Install Rust or pass -PskipNative.')
            return false
        }
        return true
    }
    def bin = System.getProperty('os.name').toLowerCase(Locale.ROOT).contains('win') ? 'cargo.exe' : 'cargo'
    commandLine bin, 'build', '--release'
    inputs.dir(nativeDir.dir('src'))
    inputs.file(nativeDir.file('Cargo.toml'))
    outputs.dir(nativeDir.dir('target/release'))
    standardOutput = System.out
    errorOutput = System.err
}

tasks.register('bundleNatives', Sync) {
    group = 'build'
    description = 'Copies the host native library into the mod jar resources.'
    dependsOn 'cargoBuild'
    def platform = hostPlatform()
    from(nativeDir.dir('target/release')) {
        include platform.lib
    }
    into(nativesOut.map { it.dir("natives/${platform.dir}") })
}

sourceSets.main.resources.srcDir(nativesOut)
tasks.named('processResources') { dependsOn 'bundleNatives' }

tasks.withType(JavaCompile).configureEach {
    options.encoding = 'UTF-8'
    options.release = 21
}
````

### `settings.gradle`

````groovy
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven { name = 'NeoForged'; url = 'https://maven.neoforged.net/releases' }
    }
}

plugins {
    id 'org.gradle.toolchains.foojay-resolver-convention' version '0.8.0'
}

rootProject.name = 'rustboost'
````

### `gradle.properties`

````properties
org.gradle.jvmargs=-Xmx2g
org.gradle.daemon=false
org.gradle.parallel=false

mod_id=rustboost
mod_name=RustBoost
mod_version=0.1.0
mod_group_id=com.rustboost
neo_version=21.1.268
````

### `src/main/resources/META-INF/neoforge.mods.toml`

````toml
modLoader = "javafml"
loaderVersion = "[4,)"
license = "MIT"
issueTrackerURL = "https://example.invalid/rustboost/issues"

[[mods]]
modId = "rustboost"
version = "0.1.0"
displayName = "RustBoost"
authors = "RustBoost"
description = '''
Live optimization for NeoForge 1.21.1 with a Rust native layer.
Measures frame and tick time at runtime, moves the entity culling radius with a
Rust governor, and runs the per-frame culling batch in Rust. Falls back to Java
when the native library cannot load.
'''

[[mixins]]
config = "rustboost.mixins.json"

[[dependencies.rustboost]]
modId = "neoforge"
type = "required"
versionRange = "[21.1.0,)"
ordering = "NONE"
side = "BOTH"

[[dependencies.rustboost]]
modId = "minecraft"
type = "required"
versionRange = "[1.21.1,1.22)"
ordering = "NONE"
side = "BOTH"
````

### `src/main/resources/rustboost.mixins.json`

````json
{
  "required": true,
  "minVersion": "0.8.5",
  "package": "com.rustboost.mixin",
  "compatibilityLevel": "JAVA_21",
  "client": [
    "EntityRenderDispatcherMixin",
    "ClientLevelParticleMixin"
  ],
  "injectors": {
    "defaultRequire": 1
  }
}
````

### `src/main/resources/assets/rustboost/lang/en_us.json`

````json
{
  "rustboost.name": "RustBoost",
  "rustboost.tooltip": "Live optimization with a Rust native layer"
}
````

### `src/main/java/com/rustboost/RustBoost.java`

````java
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
````

### `src/main/java/com/rustboost/command/RustBoostCommand.java`

````java
package com.rustboost.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.rustboost.nativebridge.Kernels;
import com.rustboost.nativebridge.NativeLib;
import com.rustboost.opt.CullStats;
import com.rustboost.opt.Measure;
import com.rustboost.opt.MemoryGovernor;
import com.rustboost.opt.ParticleBudget;
import com.rustboost.opt.Profiles;
import com.rustboost.opt.Tuning;
import com.rustboost.opt.ViewBudget;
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
                .then(Commands.literal("on").executes(ctx -> toggle(ctx.getSource(), true)))
                .then(Commands.literal("off").executes(ctx -> toggle(ctx.getSource(), false)))
                .then(Commands.literal("reload").executes(RustBoostCommand::reload))
                .then(Commands.literal("stats").executes(RustBoostCommand::stats))
                .then(Commands.literal("ram").executes(RustBoostCommand::memory))
                .then(Commands.literal("memory")
                        .executes(RustBoostCommand::memory)
                        .then(Commands.literal("on").executes(ctx -> memoryToggle(ctx, true)))
                        .then(Commands.literal("off").executes(ctx -> memoryToggle(ctx, false))))
                .then(Commands.literal("perfil")
                        .executes(RustBoostCommand::profile)
                        .then(Commands.literal("leve").executes(ctx -> profileSet(ctx, "leve")))
                        .then(Commands.literal("medio").executes(ctx -> profileSet(ctx, "medio")))
                        .then(Commands.literal("pesado").executes(ctx -> profileSet(ctx, "pesado")))
                        .then(Commands.literal("auto").executes(ctx -> profileSet(ctx, "auto"))))
                .then(Commands.literal("motor").executes(RustBoostCommand::engine))
                .then(Commands.literal("particulas")
                        .executes(RustBoostCommand::particles)
                        .then(Commands.literal("on").executes(ctx -> particlesToggle(ctx, true)))
                        .then(Commands.literal("off").executes(ctx -> particlesToggle(ctx, false))))
                .then(Commands.literal("reset").executes(RustBoostCommand::reset))
                .then(Commands.literal("measure")
                        .executes(ctx -> measure(ctx, 10))
                        .then(Commands.argument("segundos", IntegerArgumentType.integer(3, 120))
                                .executes(ctx -> measure(ctx, IntegerArgumentType.getInteger(ctx, "segundos")))))
                .then(Commands.literal("target")
                        .then(Commands.argument("fps", DoubleArgumentType.doubleArg(10, 480))
                                .executes(RustBoostCommand::target)))
                .then(Commands.literal("nearest")
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 32))
                                .executes(RustBoostCommand::nearest)))
                .executes(RustBoostCommand::status));
    }

    private static int status(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.literal("[RustBoost] " + Tuning.statusLine()), false);
        source.sendSuccess(() -> Component.literal(
                "[RustBoost] native=" + NativeLib.describe()
                        + " nativeCalls=" + Kernels.nativeCalls()
                        + " javaCalls=" + Kernels.fallbackCalls()
                        + String.format(Locale.ROOT, " tick=%.2fms tier=%d", Tuning.tickMsEwma(), Tuning.tier())), false);
        return 1;
    }

    /** Live counters. Use it before and after a culling toggle to see the difference. */
    private static int stats(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[RustBoost] puladas/s: 1s=%d 5s=%d 30s=%d | total=%d",
                CullStats.perSecond(1), CullStats.perSecond(5), CullStats.perSecond(30),
                Tuning.culledEntities())), false);
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[RustBoost] %.1f fps, %.2f ms/frame, %.2f ms/tick | culling=%s raio=%.0f tier=%d",
                Tuning.fps(), Tuning.frameMsEwma(), Tuning.tickMsEwma(),
                Tuning.isEnabled() ? "on" : "off", Tuning.entityCullDistance(), Tuning.tier())), false);
        if (Measure.isRunning()) {
            source.sendSuccess(() -> Component.literal("[RustBoost] " + Measure.progress()), false);
        }
        source.sendSuccess(() -> Component.literal("[RustBoost] " + MemoryGovernor.statusLine()), false);
        source.sendSuccess(() -> Component.literal("[RustBoost] " + ViewBudget.statusLine()
                + " | " + ParticleBudget.statusLine()), false);
        source.sendSuccess(() -> Component.literal("[RustBoost] " + Profiles.statusLine()), false);
        source.sendSuccess(() -> Component.literal("[RustBoost] ultima medicao: " + Measure.lastResult()), false);
        return 1;
    }

    private static int profile(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.literal("[RustBoost] " + Profiles.statusLine()), false);
        source.sendSuccess(() -> Component.literal(
                "[RustBoost] use /rustboost perfil leve | medio | pesado | auto"), false);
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
        source.sendSuccess(() -> Component.literal("[RustBoost] " + Profiles.statusLine()), false);
        source.sendSuccess(() -> Component.literal(
                "[RustBoost] aplica no proximo segundo. Reverter: /rustboost perfil pesado ou ajuste manual em Opcoes."), false);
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
        source.sendSuccess(() -> Component.literal("[RustBoost] motores de render instalados: " + list), false);
        source.sendSuccess(() -> Component.literal(
                "[RustBoost] o RustBoost nao troca o motor. Ele reduz o que o motor desenha: entidades longe, distancia, particulas."), false);
        if (found.length() == 0) {
            source.sendSuccess(() -> Component.literal(
                    "[RustBoost] para trocar o motor, instale Embeddium (NeoForge 1.21.1) e os utilitarios ModernFix e FerriteCore."), false);
        }
        return 1;
    }

    private static int particles(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        source.sendSuccess(() -> Component.literal("[RustBoost] " + ParticleBudget.statusLine()), false);
        source.sendSuccess(() -> Component.literal(
                "[RustBoost] use /rustboost particulas on | off"), false);
        return 1;
    }

    private static int particlesToggle(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, boolean value) {
        CommandSourceStack source = ctx.getSource();
        ParticleBudget.setEnabled(value);
        sourceMessage(source, "limite de particulas " + (value ? "ligado" : "desligado"));
        source.sendSuccess(() -> Component.literal("[RustBoost] " + ParticleBudget.statusLine()), false);
        return 1;
    }

    /** Live memory pressure and the view distance the mod is using. */
    private static int memory(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MemoryGovernor.tick();
        source.sendSuccess(() -> Component.literal("[RustBoost] " + MemoryGovernor.statusLine()), false);
        source.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[RustBoost] limite alto=%.0f%% critico=%.0f%% | /rustboost memory off devolve a distancia %d",
                MemoryGovernor.highThreshold() * 100.0, MemoryGovernor.criticalThreshold() * 100.0,
                MemoryGovernor.baseDistance())), false);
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
        source.sendSuccess(() -> Component.literal("[RustBoost] live optimization " + (value ? "on" : "off")), true);
        return 1;
    }

    private static int reload(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        TuningConfig.load();
        source.sendSuccess(() -> Component.literal("[RustBoost] config reloaded: " + Tuning.statusLine()), true);
        return 1;
    }

    private static int target(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx) {
        double fps = DoubleArgumentType.getDouble(ctx, "fps");
        Tuning.setTargetFps(fps);
        sourceMessage(ctx.getSource(), "target frame time set to " + String.format(Locale.ROOT, "%.2f ms", Tuning.targetFrameMs()));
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
        source.sendSuccess(() -> Component.literal("[RustBoost] " + message), true);
    }
}
````

### `src/main/java/com/rustboost/mixin/EntityRenderDispatcherMixin.java`

````java
package com.rustboost.mixin;

import com.rustboost.opt.CullCache;
import com.rustboost.opt.Tuning;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Skips rendering of entities outside the live culling radius.
 *
 * <p>Entities that must always be visible (the camera entity, glowing entities
 * and entities with a visible name) are never culled. Vanilla culling still
 * runs for everything that passes this check.</p>
 */
@Mixin(value = EntityRenderDispatcher.class, remap = false)
public abstract class EntityRenderDispatcherMixin {

    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void rustboost$liveCull(Entity entity, net.minecraft.client.renderer.culling.Frustum frustum,
                                    double camX, double camY, double camZ,
                                    CallbackInfoReturnable<Boolean> cir) {
        if (!Tuning.isEnabled()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (entity == minecraft.getCameraEntity() || entity == minecraft.player) {
            return;
        }
        if (entity.isCurrentlyGlowing() || entity.hasCustomName()) {
            return;
        }
        if (entity.isPassenger() || entity.isVehicle()) {
            return;
        }
        // Cheap camera-to-entity pre-check keeps the cache honest while the
        // camera moves between frames.
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        if (camera.distanceToSqr(entity.position()) > (Tuning.entityCullDistance() + 8.0) * (Tuning.entityCullDistance() + 8.0)) {
            return;
        }
        if (CullCache.shouldCull(entity)) {
            Tuning.countCulled();
            cir.setReturnValue(false);
        }
    }
}
````

### `src/main/java/com/rustboost/mixin/ClientLevelParticleMixin.java`

````java
package com.rustboost.mixin;

import com.rustboost.opt.ParticleBudget;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Drops new particles once the per-second budget is spent.
 *
 * <p>Only the plain {@code addParticle} path is limited. Confetti, fireworks
 * and other always-visible particles keep their own method and are not cut.</p>
 */
@Mixin(value = ClientLevel.class, remap = false)
public abstract class ClientLevelParticleMixin {

    @Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V",
            at = @At("HEAD"), cancellable = true)
    private void rustboost$limitParticles(ParticleOptions options, double x, double y, double z,
                                          double vx, double vy, double vz, CallbackInfo ci) {
        if (!ParticleBudget.allow()) {
            ci.cancel();
        }
    }
}
````

### `src/main/java/com/rustboost/nativebridge/NativeLib.java`

````java
package com.rustboost.nativebridge;

import com.rustboost.RustBoost;
import org.jetbrains.annotations.Nullable;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/**
 * Loads the Rust native layer from the mod jar and declares the JNI methods.
 *
 * <p>Call {@link #load()} once. It never throws: when the library is missing or
 * cannot load, {@link #available()} stays false and {@link Kernels} uses the
 * Java fallback.</p>
 */
public final class NativeLib {
    private static volatile boolean available;
    private static volatile String version = "unavailable";
    private static volatile String failure = "";

    private NativeLib() {
    }

    /** Loads the library for the host platform. Returns true on success. */
    public static synchronized boolean load() {
        if (available) {
            return true;
        }
        String platform = platformDir();
        String fileName = libraryFileName();
        String resource = "/natives/" + platform + "/" + fileName;

        try (InputStream in = NativeLib.class.getResourceAsStream(resource)) {
            if (in == null) {
                failure = "no native library for " + platform + " in the mod jar";
                return false;
            }
            Path dir = Files.createTempDirectory("rustboost-native");
            dir.toFile().deleteOnExit();
            Path target = dir.resolve(fileName);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            target.toFile().deleteOnExit();
            System.load(target.toAbsolutePath().toString());
            version = nativeVersion();
            available = true;
            failure = "";
            return true;
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + ": " + t.getMessage();
            RustBoost.LOGGER.warn("[RustBoost] Native layer not loaded ({}). Using the Java fallback.", failure);
            return false;
        }
    }

    public static boolean available() {
        return available;
    }

    public static String version() {
        return version;
    }

    public static String failure() {
        return failure;
    }

    public static String describe() {
        return available ? version + " [" + platformDir() + "]" : "java fallback (" + failure + ")";
    }

    /** Directory name used inside the jar, for example {@code linux-x86_64}. */
    public static String platformDir() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String osPart = os.contains("win") ? "windows" : (os.contains("mac") ? "macos" : "linux");
        String archPart = (arch.contains("aarch64") || arch.contains("arm64")) ? "aarch64" : "x86_64";
        return osPart + "-" + archPart;
    }

    public static String libraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return "rustboost.dll";
        }
        if (os.contains("mac")) {
            return "librustboost.dylib";
        }
        return "librustboost.so";
    }

    // ------------------------------------------------------------------
    // Native entry points. Null arrays are treated as empty by the Rust side.
    // ------------------------------------------------------------------

    @Nullable
    static native String nativeVersion();

    static native int distMask(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count, long[] mask);

    static native int nearestK(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count,
                               int k, int[] out);

    static native double governor(double current, double observedMs, double targetMs,
                                  double lower, double upper, double maxStep);
}
````

### `src/main/java/com/rustboost/nativebridge/Kernels.java`

````java
package com.rustboost.nativebridge;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Front door for the math kernels. Uses the Rust native layer when it is
 * loaded, and an equivalent Java implementation otherwise. Both paths return
 * the same results (see the Rust unit tests and the Java smoke test).
 */
public final class Kernels {
    private static final AtomicLong NATIVE_CALLS = new AtomicLong();
    private static final AtomicLong FALLBACK_CALLS = new AtomicLong();

    private Kernels() {
    }

    public static long nativeCalls() {
        return NATIVE_CALLS.get();
    }

    public static long fallbackCalls() {
        return FALLBACK_CALLS.get();
    }

    /**
     * Sets one bit per candidate that lies within {@code maxSq} of the center.
     * Clears all bits first. Returns the number of candidates kept.
     */
    public static int distMask(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count, long[] mask) {
        int n = Math.min(count, Math.min(xs.length, Math.min(ys.length, zs.length)));
        if (NativeLib.available()) {
            try {
                int kept = NativeLib.distMask(cx, cy, cz, maxSq, xs, ys, zs, n, mask);
                if (kept >= 0) {
                    NATIVE_CALLS.incrementAndGet();
                    return kept;
                }
            } catch (Throwable ignored) {
                // fall through to Java
            }
        }
        FALLBACK_CALLS.incrementAndGet();
        return javaDistMask(cx, cy, cz, maxSq, xs, ys, zs, n, mask);
    }

    /**
     * Writes the {@code k} nearest candidates into {@code out}, sorted by
     * distance. Returns how many were written.
     */
    public static int nearestK(double cx, double cy, double cz, double maxSq,
                               double[] xs, double[] ys, double[] zs, int count,
                               int k, int[] out) {
        int n = Math.min(count, Math.min(xs.length, Math.min(ys.length, zs.length)));
        if (NativeLib.available()) {
            try {
                int written = NativeLib.nearestK(cx, cy, cz, maxSq, xs, ys, zs, n, k, out);
                if (written >= 0) {
                    NATIVE_CALLS.incrementAndGet();
                    return written;
                }
            } catch (Throwable ignored) {
                // fall through to Java
            }
        }
        FALLBACK_CALLS.incrementAndGet();
        return javaNearestK(cx, cy, cz, maxSq, xs, ys, zs, n, k, out);
    }

    /** Moves a live threshold toward a target time, in a damped way. */
    public static double governor(double current, double observedMs, double targetMs,
                                  double lower, double upper, double maxStep) {
        if (NativeLib.available()) {
            try {
                double next = NativeLib.governor(current, observedMs, targetMs, lower, upper, maxStep);
                if (Double.isFinite(next)) {
                    NATIVE_CALLS.incrementAndGet();
                    return next;
                }
            } catch (Throwable ignored) {
                // fall through to Java
            }
        }
        FALLBACK_CALLS.incrementAndGet();
        return javaGovernor(current, observedMs, targetMs, lower, upper, maxStep);
    }

    // ------------------------------------------------------------------
    // Java fallbacks (same behaviour as native/rustboost/src/kernels.rs)
    // ------------------------------------------------------------------

    static int javaDistMask(double cx, double cy, double cz, double maxSq,
                            double[] xs, double[] ys, double[] zs, int n, long[] mask) {
        java.util.Arrays.fill(mask, 0L);
        int capacity = mask.length * 64;
        int limit = Math.min(n, capacity);
        int kept = 0;
        for (int i = 0; i < limit; i++) {
            double dx = xs[i] - cx;
            double dy = ys[i] - cy;
            double dz = zs[i] - cz;
            if (dx * dx + dy * dy + dz * dz <= maxSq) {
                mask[i >> 6] |= 1L << (i & 63);
                kept++;
            }
        }
        return kept;
    }

    static int javaNearestK(double cx, double cy, double cz, double maxSq,
                            double[] xs, double[] ys, double[] zs, int n, int k, int[] out) {
        int limit = Math.min(k, out.length);
        if (limit <= 0 || n <= 0) {
            return 0;
        }
        int size = 0;
        double[] bestDist = new double[limit + 1];
        int[] bestIdx = new int[limit + 1];

        for (int i = 0; i < n; i++) {
            double dx = xs[i] - cx;
            double dy = ys[i] - cy;
            double dz = zs[i] - cz;
            double d = dx * dx + dy * dy + dz * dz;
            if (d > maxSq) {
                continue;
            }
            if (size == limit && d >= bestDist[size - 1]) {
                continue;
            }
            int pos = size;
            while (pos > 0 && bestDist[pos - 1] > d) {
                pos--;
            }
            int move = Math.min(size, limit - pos);
            if (move > 0) {
                System.arraycopy(bestDist, pos, bestDist, pos + 1, move);
                System.arraycopy(bestIdx, pos, bestIdx, pos + 1, move);
            }
            bestDist[pos] = d;
            bestIdx[pos] = i;
            if (size < limit) {
                size++;
            }
        }
        System.arraycopy(bestIdx, 0, out, 0, size);
        return size;
    }

    static double javaGovernor(double current, double observedMs, double targetMs,
                               double lower, double upper, double maxStep) {
        if (!Double.isFinite(observedMs) || !Double.isFinite(targetMs) || targetMs <= 0.0) {
            return Math.max(lower, Math.min(upper, current));
        }
        double error = 1.0 - (observedMs / targetMs);
        double factor = Math.max(-0.05, Math.min(0.09, error * 0.18));
        double proposed = current * (1.0 + factor);
        double step = Math.max(-maxStep, Math.min(maxStep, proposed - current));
        return Math.max(lower, Math.min(upper, current + step));
    }
}
````

### `src/main/java/com/rustboost/opt/Tuning.java`

````java
package com.rustboost.opt;

import com.rustboost.RustBoost;
import com.rustboost.nativebridge.Kernels;
import com.rustboost.nativebridge.NativeLib;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Live tuning state. All fields are volatile: the render thread reads them
 * while the governor writes them from the tick or frame thread.
 */
public final class Tuning {
    public static final double MIN_RADIUS = 24.0;
    public static final double MAX_RADIUS = 160.0;

    private static volatile boolean enabled = true;
    private static volatile double targetFrameMs = 1000.0 / 60.0;
    private static volatile double frameMsEwma = 1000.0 / 60.0;
    private static volatile double tickMsEwma = 0.0;
    private static volatile double entityCullDistance = 96.0;
    private static volatile int tier = 0;

    private static final AtomicLong CULLED_ENTITIES = new AtomicLong();

    private Tuning() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] Live optimization {}.", value ? "enabled" : "disabled");
    }

    public static double targetFrameMs() {
        return targetFrameMs;
    }

    public static void setTargetFps(double fps) {
        targetFrameMs = 1000.0 / Math.max(10.0, Math.min(480.0, fps));
        TuningConfig.save();
    }

    public static double frameMsEwma() {
        return frameMsEwma;
    }

    public static double tickMsEwma() {
        return tickMsEwma;
    }

    public static double entityCullDistance() {
        return entityCullDistance;
    }

    /** 0 = at or under target, 3 = far over target. */
    public static int tier() {
        return tier;
    }

    public static long culledEntities() {
        return CULLED_ENTITIES.get();
    }

    public static void countCulled() {
        CULLED_ENTITIES.incrementAndGet();
    }

    public static void resetCounters() {
        CULLED_ENTITIES.set(0);
        CullStats.reset();
    }

    /** Client only: frames per second from the smoothed frame time. */
    public static double fps() {
        return frameMsEwma > 0.0 ? 1000.0 / frameMsEwma : 0.0;
    }

    /** Called once per rendered frame with the measured frame time. */
    public static void observeFrame(double ms) {
        if (!Double.isFinite(ms) || ms <= 0.0) {
            return;
        }
        frameMsEwma = frameMsEwma * 0.90 + ms * 0.10;
    }

    /** Called once per server tick with the measured server tick time. */
    public static void observeTick(double ms) {
        if (!Double.isFinite(ms) || ms < 0.0) {
            return;
        }
        tickMsEwma = tickMsEwma * 0.90 + ms * 0.10;
    }

    /** Moves the live thresholds with the Rust governor. */
    public static void retune() {
        if (!enabled) {
            return;
        }
        entityCullDistance = Kernels.governor(entityCullDistance, frameMsEwma, targetFrameMs,
                MIN_RADIUS, MAX_RADIUS, 6.0);

        double ratio = frameMsEwma / targetFrameMs;
        tier = ratio < 1.05 ? 0 : (ratio < 1.30 ? 1 : (ratio < 1.80 ? 2 : 3));
    }

    public static String statusLine() {
        return String.format(Locale.ROOT,
                "enabled=%s tier=%d frame=%.2fms (%.0f fps) target=%.2fms raio=%.0f puladas/s=%.0f total=%d native=%s calls=%d",
                enabled, tier, frameMsEwma, fps(), targetFrameMs, entityCullDistance,
                CullStats.perSecond(5), CULLED_ENTITIES.get(),
                NativeLib.available() ? "yes" : "no", Kernels.nativeCalls());
    }

    public static void logStartup() {
        RustBoost.LOGGER.info("[RustBoost] Native layer: {}. Live culling radius starts at {} blocks.",
                NativeLib.describe(), String.format("%.0f", entityCullDistance));
    }

    // Values restored from the config file.
    static void applyConfig(boolean on, double targetFps, double radius) {
        enabled = on;
        setTargetFpsQuiet(targetFps);
        entityCullDistance = Math.max(MIN_RADIUS, Math.min(MAX_RADIUS, radius));
    }

    private static void setTargetFpsQuiet(double fps) {
        targetFrameMs = 1000.0 / Math.max(10.0, Math.min(480.0, fps));
        frameMsEwma = targetFrameMs;
    }
}
````

### `src/main/java/com/rustboost/opt/TuningConfig.java`

````java
package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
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
        double targetFps = parseDouble(props.getProperty("targetFps"), 60.0);
        double radius = parseDouble(props.getProperty("cullRadius"), 96.0);
        Tuning.applyConfig(enabled, targetFps, radius);

        boolean memoryControl = Boolean.parseBoolean(props.getProperty("memoryControl", "true"));
        int minViewDistance = (int) parseDouble(props.getProperty("minViewDistance"), 6.0);
        double memoryHigh = parseDouble(props.getProperty("memoryHigh"), 0.82);
        double memoryCritical = parseDouble(props.getProperty("memoryCritical"), 0.90);
        int baseViewDistance = (int) parseDouble(props.getProperty("baseViewDistance"), 0.0);
        MemoryGovernor.applyConfig(memoryControl, minViewDistance, memoryHigh, memoryCritical, baseViewDistance);

        Profiles.applyConfig(props.getProperty("profile", ""));
        boolean fpsControl = Boolean.parseBoolean(props.getProperty("fpsControl", "true"));
        int fpsBase = (int) parseDouble(props.getProperty("fpsBaseDistance"), 0.0);
        ViewBudget.applyConfig(fpsControl, fpsBase);

        boolean particleControl = Boolean.parseBoolean(props.getProperty("particlesControl", "true"));
        int maxParticles = (int) parseDouble(props.getProperty("maxParticles"), 4000.0);
        ParticleBudget.applyConfig(particleControl, maxParticles);
    }

    public static void save() {
        Path path = path();
        if (path == null) {
            return;
        }
        Properties props = new Properties();
        props.setProperty("enabled", Boolean.toString(Tuning.isEnabled()));
        props.setProperty("targetFps", String.format("%.0f", 1000.0 / Tuning.targetFrameMs()));
        props.setProperty("cullRadius", String.format("%.1f", Tuning.entityCullDistance()));
        props.setProperty("memoryControl", Boolean.toString(MemoryGovernor.isEnabled()));
        props.setProperty("minViewDistance", Integer.toString(MemoryGovernor.minDistance()));
        props.setProperty("memoryHigh", String.format("%.2f", MemoryGovernor.highThreshold()));
        props.setProperty("memoryCritical", String.format("%.2f", MemoryGovernor.criticalThreshold()));
        props.setProperty("baseViewDistance", Integer.toString(MemoryGovernor.baseDistance()));
        props.setProperty("profile", Profiles.configName());
        props.setProperty("fpsControl", Boolean.toString(ViewBudget.isEnabled()));
        props.setProperty("fpsBaseDistance", Integer.toString(ViewBudget.base()));
        props.setProperty("particlesControl", Boolean.toString(ParticleBudget.isEnabled()));
        props.setProperty("maxParticles", Integer.toString(ParticleBudget.maxPerSecond()));
        try {
            Files.createDirectories(path.getParent());
            try (OutputStream out = Files.newOutputStream(path)) {
                props.store(out, "RustBoost - live optimization settings");
            }
        } catch (IOException e) {
            RustBoost.LOGGER.warn("[RustBoost] Could not write {}", path, e);
        }
    }

    private static double parseDouble(String raw, double fallback) {
        try {
            return raw == null ? fallback : Double.parseDouble(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
````

### `src/main/java/com/rustboost/opt/CullCache.java`

````java
package com.rustboost.opt;

import com.rustboost.nativebridge.Kernels;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/**
 * Per-frame culling batch.
 *
 * <p>Once per frame the positions of all rendered entities are copied into
 * plain arrays and one Rust call marks the ones inside the live radius. The
 * mixin on {@code EntityRenderDispatcher#shouldRender} then only reads one bit
 * per entity.</p>
 */
public final class CullCache {
    private static double[] xs = new double[1024];
    private static double[] ys = new double[1024];
    private static double[] zs = new double[1024];
    private static long[] mask = new long[16];
    private static final Int2IntMap SLOT_BY_ID = new Int2IntOpenHashMap(1024);
    private static int count;
    private static boolean fresh;

    private CullCache() {
    }

    /** Rebuilds the batch. Called on the render thread before the frame is drawn. */
    public static void refresh(ClientLevel level, Vec3 camera, double radius) {
        fresh = false;
        SLOT_BY_ID.clear();
        int n = 0;
        for (Entity entity : level.entitiesForRendering()) {
            if (n == xs.length) {
                grow();
            }
            xs[n] = entity.getX();
            ys[n] = entity.getY();
            zs[n] = entity.getZ();
            SLOT_BY_ID.put(entity.getId(), n);
            n++;
        }
        count = n;

        int words = Math.max(1, (n + 63) >>> 6);
        if (mask.length < words) {
            mask = new long[words];
        }
        if (n > 0) {
            Kernels.distMask(camera.x, camera.y, camera.z, radius * radius, xs, ys, zs, n, mask);
        } else {
            Arrays.fill(mask, 0L);
        }
        fresh = true;
    }

    /** True when this entity is outside the live radius and can be skipped. */
    public static boolean shouldCull(Entity entity) {
        if (!fresh || !Tuning.isEnabled()) {
            return false;
        }
        int slot = SLOT_BY_ID.getOrDefault(entity.getId(), -1);
        if (slot < 0 || slot >= count) {
            return false;
        }
        boolean inside = (mask[slot >> 6] & (1L << (slot & 63))) != 0L;
        return !inside;
    }

    private static void grow() {
        int size = xs.length * 2;
        xs = Arrays.copyOf(xs, size);
        ys = Arrays.copyOf(ys, size);
        zs = Arrays.copyOf(zs, size);
    }
}
````

### `src/main/java/com/rustboost/opt/CullStats.java`

````java
package com.rustboost.opt;

/**
 * Per-second history of skipped entity draws.
 *
 * <p>{@link #sample()} runs once per client frame: it takes the delta of the
 * global counter and stores it in the bucket of the current second. Then
 * {@link #perSecond(int)} gives an average over the last seconds.</p>
 */
public final class CullStats {
    /** Power of two so the bucket index is a cheap mask. */
    private static final int CAPACITY = 32;
    private static final long[] COUNTS = new long[CAPACITY];
    private static final long[] STAMPS = new long[CAPACITY];
    private static long lastTotal;
    private static boolean primed;

    private CullStats() {
    }

    /** Call once per rendered frame, on the render thread. */
    public static void sample() {
        long total = Tuning.culledEntities();
        long delta = total - lastTotal;
        lastTotal = total;
        if (!primed) {
            // Skip the first delta so a counter that already grew before the
            // first sample does not inflate the rate.
            primed = true;
            return;
        }
        if (delta <= 0) {
            return;
        }
        long second = System.nanoTime() / 1_000_000_000L;
        int index = (int) (second & (CAPACITY - 1));
        synchronized (CullStats.class) {
            if (STAMPS[index] != second) {
                STAMPS[index] = second;
                COUNTS[index] = 0;
            }
            COUNTS[index] += delta;
        }
    }

    /** Average skipped draws per second over the last {@code window} seconds. */
    public static long perSecond(int window) {
        int span = Math.max(1, Math.min(window, CAPACITY - 1));
        long now = System.nanoTime() / 1_000_000_000L;
        long from = now - span + 1;
        long sum = 0;
        synchronized (CullStats.class) {
            for (int i = 0; i < CAPACITY; i++) {
                if (STAMPS[i] >= from) {
                    sum += COUNTS[i];
                }
            }
        }
        return Math.round((double) sum / span);
    }

    public static void reset() {
        synchronized (CullStats.class) {
            java.util.Arrays.fill(COUNTS, 0L);
            java.util.Arrays.fill(STAMPS, 0L);
            lastTotal = Tuning.culledEntities();
            primed = true;
        }
    }
}
````

### `src/main/java/com/rustboost/opt/Measure.java`

````java
package com.rustboost.opt;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Short measurement window, used to compare the game with the live culling on
 * and off. It records frames, server ticks and skipped entity draws for a fixed
 * number of seconds, then reports the averages.
 */
public final class Measure {
    private static boolean running;
    private static long startNanos;
    private static long endNanos;
    private static long startCulls;
    private static long frames;
    private static long ticks;
    private static double frameMsSum;
    private static double tickMsSum;
    @Nullable
    private static Player starter;
    private static String setup = "";
    private static String lastResult = "";
    private static boolean delivered;

    private Measure() {
    }

    public static boolean isRunning() {
        return running;
    }

    public static void start(int seconds, @Nullable Player player) {
        startNanos = System.nanoTime();
        endNanos = startNanos + seconds * 1_000_000_000L;
        startCulls = Tuning.culledEntities();
        frames = 0;
        ticks = 0;
        frameMsSum = 0.0;
        tickMsSum = 0.0;
        starter = player;
        setup = String.format(Locale.ROOT, "culling=%s raio=%.0f alvo=%.0f fps",
                Tuning.isEnabled() ? "on" : "off",
                Tuning.entityCullDistance(),
                1000.0 / Tuning.targetFrameMs());
        running = true;
        delivered = false;
        lastResult = "";
    }

    public static void onFrame(double ms) {
        if (!running) {
            return;
        }
        frames++;
        frameMsSum += ms;
    }

    public static void onTick(double ms) {
        if (!running) {
            return;
        }
        ticks++;
        tickMsSum += ms;
    }

    public static String progress() {
        if (!running) {
            return "sem medicao ativa";
        }
        long leftMs = Math.max(0L, (endNanos - System.nanoTime()) / 1_000_000L);
        return String.format(Locale.ROOT, "medindo: %.1f s restantes", leftMs / 1000.0);
    }

    /**
     * Builds the result once the window closed. Sends it to the player who
     * started the window. Returns null while the window is still open or after
     * the message was already sent.
     */
    @Nullable
    public static String takeFinishedMessage() {
        if (!running || delivered) {
            return null;
        }
        long now = System.nanoTime();
        if (now < endNanos) {
            return null;
        }
        running = false;
        delivered = true;

        double seconds = Math.max(0.5, (now - startNanos) / 1_000_000_000.0);
        long culled = Tuning.culledEntities() - startCulls;
        double fps = frames > 0 ? frames / seconds : 0.0;
        double frameMs = frames > 0 ? frameMsSum / frames : 0.0;
        double tickMs = ticks > 0 ? tickMsSum / ticks : 0.0;
        double skipRate = culled / seconds;

        lastResult = String.format(Locale.ROOT,
                "Resultado (%.1f s, %s): %.1f fps, %.2f ms/frame, %.2f ms/tick, %.0f puladas/s (%d no total)",
                seconds, setup, fps, frameMs, tickMs, skipRate, culled);

        Player target = starter;
        if (target != null) {
            target.displayClientMessage(Component.literal("[RustBoost] " + lastResult), false);
        }
        return lastResult;
    }

    public static String lastResult() {
        return lastResult.isEmpty() ? "nenhum resultado ainda; rode /rustboost measure" : lastResult;
    }
}
````

### `src/main/java/com/rustboost/opt/MemoryGovernor.java`

````java
package com.rustboost.opt;

import com.rustboost.RustBoost;

import java.util.Locale;

/**
 * Live memory control.
 *
 * <p>Reads the Java heap once per second and, when usage passes the configured
 * thresholds, lowers the view distance. When the heap is calm again it grows
 * the distance back to the user's base value. It never goes above the base and
 * never below {@link #minDistance()}.</p>
 */
public final class MemoryGovernor {
    public enum Level {
        CALM, MEDIUM, HIGH, CRITICAL
    }

    private static final long SAMPLE_INTERVAL_NANOS = 1_000_000_000L;
    private static final long SHRINK_INTERVAL_NANOS = 1_000_000_000L;
    private static final long GROW_INTERVAL_NANOS = 3_000_000_000L;
    private static final double RELEASE_MARGIN = 0.05;
    private static final double GC_DROP_FRACTION = 1.0 / 12.0;

    private static volatile boolean enabled = true;
    private static volatile int baseDistance;
    private static volatile int targetDistance;
    private static volatile int minDistance = 6;
    private static volatile double highThreshold = 0.82;
    private static volatile double criticalThreshold = 0.90;

    private static volatile Level level = Level.CALM;
    private static volatile double usage;
    private static volatile long usedBytes;
    private static volatile long committedBytes;
    private static volatile long maxBytes;

    private static long previousUsed;
    private static long gcDrops;
    private static long lastSampleNanos;
    private static long lastChangeNanos;

    private MemoryGovernor() {
    }

    /**
     * Samples the heap and moves the target distance. Cheap: it works at most
     * once per second. Safe to call from the client frame loop and the server
     * tick loop.
     */
    public static synchronized void tick() {
        long now = System.nanoTime();
        if (lastSampleNanos != 0L && now - lastSampleNanos < SAMPLE_INTERVAL_NANOS) {
            return;
        }
        lastSampleNanos = now;
        sampleHeap();
        retune(now);
    }

    /** Sets a new base distance, for example when a profile is applied. */
    public static synchronized void setBase(int chunks) {
        setBaseInternal(Math.max(2, Math.min(32, chunks)));
    }

    /** Captures the base distance the first time a value is seen. */
    public static synchronized void ensureBase(int observed) {
        if (baseDistance > 0) {
            return;
        }
        setBaseInternal(observed);
    }

    private static void setBaseInternal(int observed) {
        baseDistance = Math.max(2, Math.min(32, observed));
        targetDistance = baseDistance;
        lastChangeNanos = System.nanoTime();
    }

    private static void sampleHeap() {
        Runtime runtime = Runtime.getRuntime();
        long max = runtime.maxMemory();
        long committed = runtime.totalMemory();
        long used = Math.max(0L, committed - runtime.freeMemory());
        if (previousUsed > 0L && used + (long) (max * GC_DROP_FRACTION) < previousUsed) {
            gcDrops++;
        }
        previousUsed = used;
        maxBytes = max;
        committedBytes = committed;
        usedBytes = used;
        usage = max > 0L ? (double) used / (double) max : 0.0;
    }

    private static void retune(long now) {
        double high = highThreshold;
        double critical = Math.max(high + 0.01, criticalThreshold);

        if (usage >= critical) {
            level = Level.CRITICAL;
        } else if (usage >= high) {
            level = Level.HIGH;
        } else if (usage >= high - RELEASE_MARGIN) {
            level = (level == Level.HIGH || level == Level.CRITICAL) ? Level.HIGH : Level.MEDIUM;
        } else {
            level = Level.CALM;
        }

        int base = baseDistance;
        if (base <= 0) {
            return;
        }
        int min = Math.min(Math.max(2, minDistance), base);
        int current = targetDistance > 0 ? targetDistance : base;

        int desired;
        if (!enabled) {
            desired = base;
        } else {
            switch (level) {
                case CRITICAL -> desired = min;
                case HIGH -> desired = current - 1;
                case CALM -> desired = current + 1;
                default -> desired = current;
            }
        }
        desired = Math.max(min, Math.min(base, desired));

        if (desired != current && level != Level.CRITICAL) {
            // Critical pressure drops straight to the minimum. Everything else
            // waits for the interval so the distance does not oscillate.
            boolean shrink = desired < current;
            long interval = shrink ? SHRINK_INTERVAL_NANOS : GROW_INTERVAL_NANOS;
            if (lastChangeNanos != 0L && now - lastChangeNanos < interval) {
                desired = current;
            }
        }
        if (desired != current) {
            targetDistance = desired;
            lastChangeNanos = now;
            RustBoost.LOGGER.debug("[RustBoost] Memory level {}, view distance {} -> {} (heap {}% of max)",
                    level, current, desired, Math.round(usage * 100.0));
        }
    }

    // ------------------------------------------------------------------
    // State for commands and config
    // ------------------------------------------------------------------

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        enabled = value;
        if (!value && baseDistance > 0) {
            targetDistance = baseDistance;
            lastChangeNanos = System.nanoTime();
        }
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] Memory control {}.", value ? "enabled" : "disabled");
    }

    public static Level level() {
        return level;
    }

    public static double usage() {
        return usage;
    }

    public static long usedBytes() {
        return usedBytes;
    }

    public static long committedBytes() {
        return committedBytes;
    }

    public static long maxBytes() {
        return maxBytes;
    }

    public static long gcDrops() {
        return gcDrops;
    }

    public static int baseDistance() {
        return baseDistance;
    }

    public static int targetDistance() {
        return targetDistance;
    }

    public static int minDistance() {
        return minDistance;
    }

    public static double highThreshold() {
        return highThreshold;
    }

    public static double criticalThreshold() {
        return criticalThreshold;
    }

    public static synchronized void resetCounters() {
        gcDrops = 0;
    }

    public static synchronized void applyConfig(boolean control, int minViewDistance,
                                                double high, double critical, int base) {
        enabled = control;
        minDistance = Math.max(2, Math.min(32, minViewDistance));
        highThreshold = Math.max(0.30, Math.min(0.99, high));
        criticalThreshold = Math.max(highThreshold + 0.01, Math.min(0.995, critical));
        if (base > 0) {
            setBaseInternal(base);
        }
    }

    public static String statusLine() {
        double usedMb = usedBytes / 1024.0 / 1024.0;
        double committedMb = committedBytes / 1024.0 / 1024.0;
        double maxMb = maxBytes / 1024.0 / 1024.0;
        return String.format(Locale.ROOT,
                "heap=%.0f/%.0f/%.0f MB pressao=%.0f%% nivel=%s controle=%s distancia=%d->%d (min %d) gcDrops=%d",
                usedMb, committedMb, maxMb, usage * 100.0, level,
                enabled ? "on" : "off", baseDistance, targetDistance, minDistance, gcDrops);
    }
}
````

### `src/main/java/com/rustboost/opt/ServerGovernor.java`

````java
package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Measures the server tick time. Works on single player and on dedicated servers. */
@EventBusSubscriber(modid = RustBoost.MOD_ID, bus = EventBusSubscriber.Bus.GAME)
public final class ServerGovernor {
    private static long tickStart;
    private static int ticks;

    private ServerGovernor() {
    }

    @SubscribeEvent
    public static void onTickPre(ServerTickEvent.Pre event) {
        tickStart = System.nanoTime();
    }

    @SubscribeEvent
    public static void onTickPost(ServerTickEvent.Post event) {
        if (tickStart == 0L) {
            return;
        }
        double ms = (System.nanoTime() - tickStart) / 1_000_000.0;
        tickStart = 0L;
        Tuning.observeTick(ms);
        Measure.onTick(ms);
        Measure.takeFinishedMessage();
        if ((++ticks % 20) == 0) {
            var playerList = event.getServer().getPlayerList();
            MemoryGovernor.ensureBase(playerList.getViewDistance());
            if (ViewBudget.base() <= 0) {
                ViewBudget.setBase(playerList.getViewDistance());
            }
            MemoryGovernor.tick();
            ViewBudget.apply(event.getServer());
            // The profile also sets how many chunks keep ticking. This is the
            // cheapest large CPU win: fewer simulated chunks, fewer active mobs.
            Profiles.Preset preset = Profiles.current();
            if (preset != null && playerList.getSimulationDistance() != preset.simulationDistance()) {
                try {
                    playerList.setSimulationDistance(preset.simulationDistance());
                } catch (Throwable t) {
                    RustBoost.LOGGER.warn("[RustBoost] Could not set the simulation distance to {}",
                            preset.simulationDistance(), t);
                }
            }
        }
    }
}
````

### `src/main/java/com/rustboost/opt/ClientGovernor.java`

````java
package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

/**
 * Measures frame time and drives the live tuning on the client.
 *
 * <p>Once per second it feeds the FPS governor, applies the distance that the
 * FPS governor and the memory governor agree on, and applies a new performance
 * profile when the user asks for one.</p>
 */
@EventBusSubscriber(modid = RustBoost.MOD_ID, bus = EventBusSubscriber.Bus.GAME, value = Dist.CLIENT)
public final class ClientGovernor {
    private static long frameStart;
    private static int frames;
    private static long lastBudgetNanos;

    private ClientGovernor() {
    }

    /** Turns a profile into real video options, on the client only. */
    private static void applyProfile() {
        if (!Profiles.takePending()) {
            return;
        }
        Profiles.Preset preset = Profiles.current();
        Minecraft minecraft = Minecraft.getInstance();
        if (preset == null || minecraft.options == null) {
            return;
        }
        Options options = minecraft.options;
        try {
            options.renderDistance().set(preset.renderDistance());
            options.simulationDistance().set(preset.simulationDistance());
            options.graphicsMode().set(GraphicsStatus.valueOf(preset.graphics()));
            options.particles().set(ParticleStatus.valueOf(preset.particles()));
            options.cloudStatus().set(CloudStatus.valueOf(preset.clouds()));
            options.mipmapLevels().set(preset.mipmap());
            options.framerateLimit().set(preset.fpsLimit());
            options.entityShadows().set(preset.entityShadows());
            options.biomeBlendRadius().set(preset.biomeBlend());
            options.enableVsync().set(false);
            options.save();
        } catch (Throwable t) {
            RustBoost.LOGGER.warn("[RustBoost] Could not apply the {} profile", preset.name(), t);
            return;
        }
        MemoryGovernor.setBase(preset.renderDistance());
        ViewBudget.setBase(preset.renderDistance());
        minecraft.levelRenderer.allChanged();
        RustBoost.LOGGER.info("[RustBoost] Profile {} applied.", preset.name());
    }

    /** Sets the render distance to the smallest value the two governors allow. */
    private static void applyDistance() {
        MemoryGovernor.tick();
        Minecraft minecraft = Minecraft.getInstance();
        int current = minecraft.options.renderDistance().get();
        MemoryGovernor.ensureBase(current);
        if (ViewBudget.base() <= 0) {
            ViewBudget.setBase(current);
        }
        int target = ViewBudget.effective(MemoryGovernor.targetDistance());
        if (target <= 0 || target == current) {
            return;
        }
        minecraft.options.renderDistance().set(target);
        minecraft.levelRenderer.allChanged();
    }

    @SubscribeEvent
    public static void onFramePre(RenderFrameEvent.Pre event) {
        frameStart = System.nanoTime();
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return;
        }
        if (!Tuning.isEnabled()) {
            CullStats.sample();
            return;
        }
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        CullCache.refresh(level, camera, Tuning.entityCullDistance());
    }

    @SubscribeEvent
    public static void onFramePost(RenderFrameEvent.Post event) {
        if (frameStart == 0L) {
            return;
        }
        double ms = (System.nanoTime() - frameStart) / 1_000_000.0;
        frameStart = 0L;
        Tuning.observeFrame(ms);
        CullStats.sample();
        Measure.onFrame(ms);
        Measure.takeFinishedMessage();
        if ((++frames & 0xF) == 0) {
            Tuning.retune();
        }
        if (Minecraft.getInstance().level == null) {
            return;
        }
        long now = System.nanoTime();
        if (lastBudgetNanos == 0L) {
            lastBudgetNanos = now;
        }
        double seconds = (now - lastBudgetNanos) / 1_000_000_000.0;
        if (seconds < 1.0) {
            return;
        }
        lastBudgetNanos = now;
        applyProfile();
        ViewBudget.tick(seconds, Tuning.frameMsEwma(), Tuning.targetFrameMs());
        applyDistance();
    }
}
````

### `src/main/java/com/rustboost/opt/ViewBudget.java`

````java
package com.rustboost.opt;

import com.rustboost.RustBoost;
import net.minecraft.server.MinecraftServer;

import java.util.Locale;

/**
 * Live view distance control by frame rate.
 *
 * <p>Every second the client calls {@link #tick(double, double, double)} with
 * its average frame time. If the game stays below 70% of the target fps for
 * 3 seconds, the view distance drops by one chunk. If the game stays above 95%
 * of the target for 8 seconds, it grows by one chunk, up to the user's base
 * distance. The memory governor can ask for less; this class never asks for
 * more than the base.</p>
 */
public final class ViewBudget {
    private static final double SLOW_SECONDS = 3.0;
    private static final double FAST_SECONDS = 8.0;
    private static final double LOW_RATIO = 0.70;
    private static final double HIGH_RATIO = 0.95;
    private static final int MIN_CHUNKS = 2;
    private static final int MAX_CHUNKS = 32;

    private static volatile boolean enabled = true;
    private static volatile int base;
    private static volatile int cap;
    private static volatile int steps;

    private static double slow;
    private static double fast;

    private ViewBudget() {
    }

    /** Starts a new base distance. Also used when a profile is applied. */
    public static synchronized void setBase(int chunks) {
        base = clamp(chunks);
        cap = base;
        slow = 0.0;
        fast = 0.0;
    }

    /** Called once per second by the client governor. */
    public static synchronized void tick(double seconds, double frameMs, double targetMs) {
        if (!enabled || base <= 0 || !Double.isFinite(frameMs) || frameMs <= 0.0 || seconds <= 0.0) {
            return;
        }
        if (cap <= 0) {
            cap = base;
        }
        double ratio = targetMs / frameMs;
        if (ratio < LOW_RATIO) {
            slow += seconds;
            fast = 0.0;
        } else if (ratio > HIGH_RATIO) {
            fast += seconds;
            slow = 0.0;
        } else {
            slow = 0.0;
            fast = 0.0;
        }

        int min = Math.max(MIN_CHUNKS, Math.min(MemoryGovernor.minDistance(), base));
        int next = cap;
        if (slow >= SLOW_SECONDS) {
            next = Math.max(min, cap - 1);
            slow = 0.0;
        } else if (fast >= FAST_SECONDS) {
            next = Math.min(base, cap + 1);
            fast = 0.0;
        }
        if (next != cap) {
            RustBoost.LOGGER.debug("[RustBoost] FPS governor: view distance {} -> {} ({} fps, target {})",
                    cap, next, Math.round(1000.0 / frameMs), Math.round(1000.0 / targetMs));
            cap = next;
            steps++;
        }
    }

    /** Smallest of the FPS cap and the memory target. */
    public static int effective(int memoryTarget) {
        int memory = memoryTarget <= 0 ? base : memoryTarget;
        if (!enabled || cap <= 0) {
            return memory;
        }
        return Math.min(cap, memory);
    }

    public static int cap() {
        return cap;
    }

    public static int base() {
        return base;
    }

    public static int steps() {
        return steps;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        enabled = value;
        if (!value && base > 0) {
            cap = base;
        }
        slow = 0.0;
        fast = 0.0;
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] FPS view control {}.", value ? "enabled" : "disabled");
    }

    /** Applies the combined distance to the server chunk loading. */
    public static void apply(MinecraftServer server) {
        int target = effective(MemoryGovernor.targetDistance());
        if (target <= 0) {
            return;
        }
        try {
            if (server.getPlayerList().getViewDistance() != target) {
                server.getPlayerList().setViewDistance(target);
            }
        } catch (Throwable t) {
            RustBoost.LOGGER.warn("[RustBoost] Could not set the server view distance to {}", target, t);
        }
    }

    public static String statusLine() {
        return String.format(Locale.ROOT, "controleFps=%s base=%d limite=%d quedas=%d",
                enabled ? "on" : "off", base, cap, steps);
    }

    static void applyConfig(boolean control, int baseDistance) {
        enabled = control;
        if (baseDistance > 0) {
            base = clamp(baseDistance);
            cap = base;
        }
    }

    private static int clamp(int chunks) {
        return Math.max(MIN_CHUNKS, Math.min(MAX_CHUNKS, chunks));
    }
}
````

### `src/main/java/com/rustboost/opt/ParticleBudget.java`

````java
package com.rustboost.opt;

import com.rustboost.RustBoost;

import java.util.Locale;

/**
 * Live particle limiter.
 *
 * <p>A frame in a busy world can spawn thousands of particles. Above the
 * configured budget the new particles of that second are dropped, so the
 * client keeps drawing the frame instead of paying for effects nobody has
 * time to see. Particles that are already alive are not touched.</p>
 */
public final class ParticleBudget {
    private static final long WINDOW_NANOS = 1_000_000_000L;

    private static volatile boolean enabled = true;
    private static volatile int maxPerSecond = 4000;
    private static volatile long dropped;

    private static int windowCount;
    private static long windowStart;

    private ParticleBudget() {
    }

    /** True when this particle may spawn. */
    public static boolean allow() {
        if (!enabled) {
            return true;
        }
        long now = System.nanoTime();
        if (windowStart == 0L || now - windowStart >= WINDOW_NANOS) {
            windowStart = now;
            windowCount = 0;
        }
        if (windowCount >= maxPerSecond) {
            dropped++;
            return false;
        }
        windowCount++;
        return true;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setEnabled(boolean value) {
        enabled = value;
        windowCount = 0;
        windowStart = System.nanoTime();
        TuningConfig.save();
        RustBoost.LOGGER.info("[RustBoost] Particle limiter {}.", value ? "enabled" : "disabled");
    }

    public static int maxPerSecond() {
        return maxPerSecond;
    }

    public static void setMaxPerSecond(int value) {
        maxPerSecond = Math.max(0, Math.min(200_000, value));
        TuningConfig.save();
    }

    public static long dropped() {
        return dropped;
    }

    public static String statusLine() {
        return String.format(Locale.ROOT, "limiteParticulas=%s %d/s descartadas=%d",
                enabled ? "on" : "off", maxPerSecond, dropped);
    }

    static void applyConfig(boolean control, int max) {
        enabled = control;
        maxPerSecond = Math.max(0, Math.min(200_000, max));
    }
}
````

### `src/main/java/com/rustboost/opt/Profiles.java`

````java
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
    public static final Preset LEVE = new Preset("leve", 5, 4, "FAST", "MINIMAL", "OFF", 0, 60, false, 0);
    /** Daily play on a weak PC. */
    public static final Preset MEDIO = new Preset("medio", 8, 6, "FAST", "DECREASED", "FAST", 2, 75, false, 2);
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
````

### `native/rustboost/Cargo.toml`

````toml
[package]
name = "rustboost"
version = "0.1.0"
edition = "2021"
description = "Rust native optimization layer for the RustBoost NeoForge mod"
license = "MIT"

[lib]
name = "rustboost"
crate-type = ["cdylib", "rlib"]

[dependencies]
jni = "0.21"

[profile.release]
opt-level = 3
lto = "fat"
codegen-units = 1
strip = "debuginfo"
````

### `native/rustboost/src/lib.rs`

````rust
//! JNI entry points for the RustBoost native layer.
//!
//! Java class: `com.rustboost.nativebridge.NativeLib`
//! Every entry point is defensive: bad arguments return a negative value
//! instead of throwing, so a native failure can never crash the game.

mod kernels;

use jni::objects::{JClass, JDoubleArray, JFloatArray, JLongArray, JIntArray};
use jni::sys::{jdouble, jint, jstring};
use jni::JNIEnv;

use kernels as k;

const ERR: jint = -1;

/// Copies an array into a `Vec`. A null array becomes an empty `Vec`.
fn doubles(env: &mut JNIEnv, array: &JDoubleArray) -> Option<Vec<f64>> {
    if array.is_null() {
        return Some(Vec::new());
    }
    let len = env.get_array_length(array).ok()? as usize;
    let mut buf = vec![0.0f64; len];
    if len > 0 {
        env.get_double_array_region(array, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn floats(env: &mut JNIEnv, array: &JFloatArray) -> Option<Vec<f32>> {
    if array.is_null() {
        return Some(Vec::new());
    }
    let len = env.get_array_length(array).ok()? as usize;
    let mut buf = vec![0.0f32; len];
    if len > 0 {
        env.get_float_array_region(array, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn longs(env: &mut JNIEnv, array: &JLongArray) -> Option<Vec<i64>> {
    if array.is_null() {
        return Some(Vec::new());
    }
    let len = env.get_array_length(array).ok()? as usize;
    let mut buf = vec![0i64; len];
    if len > 0 {
        env.get_long_array_region(array, 0, &mut buf).ok()?;
    }
    Some(buf)
}

fn write_mask(env: &mut JNIEnv, array: &JLongArray, mask: &[i64]) {
    if array.is_null() || mask.is_empty() {
        return;
    }
    let _ = env.set_long_array_region(array, 0, mask);
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_distMask(
    mut env: JNIEnv,
    _class: JClass,
    cx: jdouble,
    cy: jdouble,
    cz: jdouble,
    max_sq: jdouble,
    xs: JDoubleArray,
    ys: JDoubleArray,
    zs: JDoubleArray,
    count: jint,
    mask: JLongArray,
) -> jint {
    let (Some(mut xs), Some(mut ys), Some(mut zs)) = (
        doubles(&mut env, &xs),
        doubles(&mut env, &ys),
        doubles(&mut env, &zs),
    ) else {
        return ERR;
    };
    let Some(mut words) = longs(&mut env, &mask) else {
        return ERR;
    };
    let n = count.max(0) as usize;
    if n < xs.len() {
        xs.truncate(n);
        ys.truncate(n);
        zs.truncate(n);
    }
    let kept = k::dist_mask(cx, cy, cz, max_sq, &xs, &ys, &zs, &mut words);
    write_mask(&mut env, &mask, &words);
    kept as jint
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_nearestK(
    mut env: JNIEnv,
    _class: JClass,
    cx: jdouble,
    cy: jdouble,
    cz: jdouble,
    max_sq: jdouble,
    xs: JDoubleArray,
    ys: JDoubleArray,
    zs: JDoubleArray,
    count: jint,
    k: jint,
    out: JIntArray,
) -> jint {
    let (Some(mut xs), Some(mut ys), Some(mut zs)) = (
        doubles(&mut env, &xs),
        doubles(&mut env, &ys),
        doubles(&mut env, &zs),
    ) else {
        return ERR;
    };
    let n = count.max(0) as usize;
    if n < xs.len() {
        xs.truncate(n);
        ys.truncate(n);
        zs.truncate(n);
    }
    let out_len = match env.get_array_length(&out) {
        Ok(len) => len as usize,
        Err(_) => return ERR,
    };
    let mut buf = vec![0i32; out_len];
    let kept = k::nearest_k(cx, cy, cz, max_sq, &xs, &ys, &zs, k.max(0) as usize, &mut buf);
    if out_len > 0 {
        let _ = env.set_int_array_region(&out, 0, &buf);
    }
    kept as jint
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_frustumMask(
    mut env: JNIEnv,
    _class: JClass,
    boxes: JFloatArray,
    planes: JFloatArray,
    mask: JLongArray,
) -> jint {
    let (Some(boxes), Some(planes)) = (floats(&mut env, &boxes), floats(&mut env, &planes)) else {
        return ERR;
    };
    let Some(mut words) = longs(&mut env, &mask) else {
        return ERR;
    };
    let kept = k::frustum_mask(&boxes, &planes, &mut words);
    write_mask(&mut env, &mask, &words);
    kept as jint
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_governor(
    _env: JNIEnv,
    _class: JClass,
    current: jdouble,
    observed_ms: jdouble,
    target_ms: jdouble,
    lo: jdouble,
    hi: jdouble,
    max_step: jdouble,
) -> jdouble {
    k::governor(current, observed_ms, target_ms, lo, hi, max_step)
}

#[no_mangle]
pub extern "system" fn Java_com_rustboost_nativebridge_NativeLib_nativeVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    match env.new_string(concat!("rustboost-native ", env!("CARGO_PKG_VERSION"))) {
        Ok(s) => s.into_raw(),
        Err(_) => std::ptr::null_mut(),
    }
}
````

### `native/rustboost/src/kernels.rs`

````rust
//! Pure computation kernels. No JNI here, so they are easy to test.

/// Fill `mask` with one bit per candidate: set when the candidate is inside
/// `max_sq` of the center point. Returns the number of kept candidates.
pub fn dist_mask(
    cx: f64,
    cy: f64,
    cz: f64,
    max_sq: f64,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    mask: &mut [i64],
) -> usize {
    let n = build_mask(mask);
    let n = n.min(xs.len()).min(ys.len()).min(zs.len());
    let mut kept = 0usize;
    for i in 0..n {
        let dx = xs[i] - cx;
        let dy = ys[i] - cy;
        let dz = zs[i] - cz;
        if dx * dx + dy * dy + dz * dz <= max_sq {
            mask[i >> 6] |= 1i64 << (i & 63);
            kept += 1;
        }
    }
    kept
}

/// Same as [`dist_mask`] but keeps only the `k` nearest candidates.
/// Writes candidate indices into `out` (sorted by distance) and returns the count.
pub fn nearest_k(
    cx: f64,
    cy: f64,
    cz: f64,
    max_sq: f64,
    xs: &[f64],
    ys: &[f64],
    zs: &[f64],
    k: usize,
    out: &mut [i32],
) -> usize {
    let n = xs.len().min(ys.len()).min(zs.len());
    let limit = k.min(out.len());
    if limit == 0 || n == 0 {
        return 0;
    }

    // Small sorted buffer, worst distance first.
    let mut best: Vec<(f64, i32)> = Vec::with_capacity(limit + 1);
    for i in 0..n {
        let dx = xs[i] - cx;
        let dy = ys[i] - cy;
        let dz = zs[i] - cz;
        let d = dx * dx + dy * dy + dz * dz;
        if d > max_sq {
            continue;
        }
        if best.len() == limit && d >= best[best.len() - 1].0 {
            continue;
        }
        let pos = best.iter().position(|(bd, _)| *bd > d).unwrap_or(best.len());
        best.insert(pos, (d, i as i32));
        if best.len() > limit {
            best.pop();
        }
    }

    for (slot, (_, idx)) in best.iter().enumerate() {
        out[slot] = *idx;
    }
    best.len()
}

/// Frustum cull for axis aligned boxes.
/// `boxes` holds 6 floats per box: min_x, min_y, min_z, max_x, max_y, max_z.
/// `planes` holds 4 floats per plane: a, b, c, d. Inside when `a*x+b*y+c*z+d >= 0`.
pub fn frustum_mask(boxes: &[f32], planes: &[f32], mask: &mut [i64]) -> usize {
    let box_count = boxes.len() / 6;
    let threshold = build_mask(mask).min(box_count);
    let plane_count = planes.len() / 4;
    let mut kept = 0usize;

    'outer: for i in 0..threshold {
        let b = &boxes[i * 6..i * 6 + 6];
        for p in 0..plane_count {
            let pl = &planes[p * 4..p * 4 + 4];
            // Pick the box corner that is most likely inside this plane.
            let x = if pl[0] >= 0.0 { b[3] } else { b[0] };
            let y = if pl[1] >= 0.0 { b[4] } else { b[1] };
            let z = if pl[2] >= 0.0 { b[5] } else { b[2] };
            if pl[0] * x + pl[1] * y + pl[2] * z + pl[3] < 0.0 {
                continue 'outer;
            }
        }
        mask[i >> 6] |= 1i64 << (i & 63);
        kept += 1;
    }
    kept
}

/// Live governor. Moves `current` toward `target_ms` from one sample.
/// The step is limited and damped so the value does not oscillate.
pub fn governor(
    current: f64,
    observed_ms: f64,
    target_ms: f64,
    lo: f64,
    hi: f64,
    max_step: f64,
) -> f64 {
    if !observed_ms.is_finite() || !target_ms.is_finite() || target_ms <= 0.0 {
        return current.clamp(lo, hi);
    }
    let error = 1.0 - (observed_ms / target_ms);
    let factor = (error * 0.18).clamp(-0.05, 0.09);
    let proposed = current * (1.0 + factor);
    let step = (proposed - current).clamp(-max_step, max_step);
    (current + step).clamp(lo, hi)
}

/// Clears the mask and returns how many candidate slots it can hold.
pub fn build_mask(mask: &mut [i64]) -> usize {
    for word in mask.iter_mut() {
        *word = 0;
    }
    mask.len() * 64
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn dist_mask_keeps_only_near_points() {
        let xs = [0.0, 3.0, 10.0, 1.0];
        let ys = [0.0, 4.0, 0.0, 1.0];
        let zs = [0.0, 0.0, 0.0, 1.0];
        let mut mask = [0i64; 1];
        let kept = dist_mask(0.0, 0.0, 0.0, 25.0, &xs, &ys, &zs, &mut mask);
        assert_eq!(kept, 3);
        assert_eq!(mask[0] & 0b1111, 0b1011);
    }

    #[test]
    fn dist_mask_clears_old_bits() {
        let xs = [100.0];
        let ys = [100.0];
        let zs = [100.0];
        let mut mask = [!0i64; 2];
        let kept = dist_mask(0.0, 0.0, 0.0, 1.0, &xs, &ys, &zs, &mut mask);
        assert_eq!(kept, 0);
        assert_eq!(mask, [0, 0]);
    }

    #[test]
    fn nearest_k_sorts_by_distance() {
        let xs = [5.0, 1.0, 9.0, 2.0];
        let ys = [0.0; 4];
        let zs = [0.0; 4];
        let mut out = [-1i32; 2];
        let count = nearest_k(0.0, 0.0, 0.0, 1e9, &xs, &ys, &zs, 2, &mut out);
        assert_eq!(count, 2);
        assert_eq!(out, [1, 3]);
    }

    #[test]
    fn nearest_k_respects_radius() {
        let xs = [5.0, 1.0];
        let ys = [0.0; 2];
        let zs = [0.0; 2];
        let mut out = [-1i32; 4];
        let count = nearest_k(0.0, 0.0, 0.0, 4.0, &xs, &ys, &zs, 4, &mut out);
        assert_eq!(count, 1);
        assert_eq!(out[0], 1);
    }

    #[test]
    fn frustum_mask_keeps_boxes_before_camera() {
        // Plane facing +Z: points with z >= -1 are inside.
        let planes = [0.0, 0.0, 1.0, 1.0];
        let boxes = [
            -1.0, -1.0, 0.0, 1.0, 1.0, 1.0, // inside
            -1.0, -1.0, -10.0, 1.0, 1.0, -5.0, // behind
        ];
        let mut mask = [0i64; 1];
        let kept = frustum_mask(&boxes, &planes, &mut mask);
        assert_eq!(kept, 1);
        assert_eq!(mask[0] & 0b11, 0b01);
    }

    #[test]
    fn governor_shrinks_on_overrun() {
        let next = governor(100.0, 30.0, 16.0, 10.0, 200.0, 8.0);
        assert!(next < 100.0);
        assert!(next >= 92.0);
    }

    #[test]
    fn governor_grows_when_idle() {
        let next = governor(100.0, 8.0, 16.0, 10.0, 200.0, 8.0);
        assert!(next > 100.0);
        assert!(next <= 108.0);
    }

    #[test]
    fn governor_clamps_to_bounds() {
        assert_eq!(governor(10.0, 500.0, 16.0, 10.0, 200.0, 8.0), 10.0);
        assert_eq!(governor(200.0, 1.0, 16.0, 10.0, 200.0, 8.0), 200.0);
    }
}
````

### `tools/BudgetCheck.java`

````java
import com.rustboost.opt.ParticleBudget;
import com.rustboost.opt.Profiles;
import com.rustboost.opt.ViewBudget;

/** Headless check of the FPS view budget, the particle budget and the profiles. */
public final class BudgetCheck {
    private static int checks;
    private static int failures;

    public static void main(String[] args) {
        double target = 1000.0 / 60.0; // 60 fps target

        ViewBudget.setBase(10);
        expect("base is set", 10, ViewBudget.base());
        expect("cap starts at base", 10, ViewBudget.cap());

        // Two seconds of 30 fps is not enough: the budget waits 3 seconds.
        slow(2, target);
        expect("no drop before 3 s", 10, ViewBudget.cap());
        slow(1, target);
        expect("one chunk dropped after 3 s", 9, ViewBudget.cap());

        // Good frames must not grow it back quickly.
        fast(7, target);
        expect("no grow before 8 s", 9, ViewBudget.cap());
        fast(1, target);
        expect("one chunk back after 8 s", 10, ViewBudget.cap());

        // Never above the base.
        fast(30, target);
        expect("never above base", 10, ViewBudget.cap());

        // Memory pressure wins over the FPS budget.
        expect("memory lower wins", 6, ViewBudget.effective(6));
        expect("base is the ceiling", 10, ViewBudget.effective(12));

        // FPS pressure wins when it is below the memory value.
        slow(3, target);
        expect("cap dropped under memory", 9, ViewBudget.effective(12));
        ViewBudget.setBase(10);

        // Off gives the memory value straight back.
        ViewBudget.setEnabled(false);
        expect("off ignores the cap", 12, ViewBudget.effective(12));
        ViewBudget.setEnabled(true);
        expect("on uses the cap again", 10, ViewBudget.effective(12));

        // Particle budget.
        ParticleBudget.setMaxPerSecond(100);
        int allowed = 0;
        for (int i = 0; i < 250; i++) {
            if (ParticleBudget.allow()) {
                allowed++;
            }
        }
        expect("particles capped at the budget", 100, allowed);
        expect("dropped particles counted", 150L, ParticleBudget.dropped());
        ParticleBudget.setEnabled(false);
        expect("off allows everything", true, ParticleBudget.allow());
        ParticleBudget.setEnabled(true);

        // Profiles.
        expect("leve is small", 5, Profiles.byName("leve").renderDistance());
        expect("medio keeps 8 chunks", 8, Profiles.byName("medio").renderDistance());
        expect("pesado keeps 12 chunks", 12, Profiles.byName("pesado").renderDistance());
        expect("unknown name is null", null, Profiles.byName("nada"));
        expect("auto picks a preset", true, Profiles.auto() != null);

        System.out.println(failures == 0
                ? "PASS: budgets and profiles (" + checks + " checks)"
                : "FAIL: " + failures + " of " + checks + " checks");
        if (failures != 0) {
            System.exit(1);
        }
    }

    private static void slow(int seconds, double target) {
        for (int i = 0; i < seconds; i++) {
            ViewBudget.tick(1.0, 1000.0 / 30.0, target);
        }
    }

    private static void fast(int seconds, double target) {
        for (int i = 0; i < seconds; i++) {
            ViewBudget.tick(1.0, 1000.0 / 60.0, target);
        }
    }

    private static void expect(String what, Object expected, Object actual) {
        checks++;
        if (expected == null ? actual == null : expected.equals(actual)) {
            System.out.println("ok   " + what);
        } else {
            failures++;
            System.out.println("FAIL " + what + ": expected " + expected + ", got " + actual);
        }
    }
}
````

### `tools/MemoryGovernorCheck.java`

````java
package com.rustboost.opt;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Developer check for the memory decision logic. Not part of the mod jar.
 *
 * <p>It drives the private state with reflection so the thresholds, the rate
 * limit and the restore path can be checked without a running game or a full
 * heap.</p>
 */
public final class MemoryGovernorCheck {
    private static int failures;

    public static void main(String[] args) throws Exception {
        MemoryGovernor.ensureBase(12);
        expect("base", MemoryGovernor.baseDistance(), 12);
        expect("initial target", MemoryGovernor.targetDistance(), 12);

        // Critical pressure: jump straight to the minimum.
        set("usage", 0.95);
        retune(System.nanoTime());
        expect("critical level", MemoryGovernor.level().ordinal(), MemoryGovernor.Level.CRITICAL.ordinal());
        expect("critical target", MemoryGovernor.targetDistance(), MemoryGovernor.minDistance());

        // High pressure: one chunk down per second, but not faster.
        set("usage", 0.85);
        set("targetDistance", 12);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("high shrink", MemoryGovernor.targetDistance(), 11);

        set("lastChangeNanos", System.nanoTime());
        retune(System.nanoTime());
        expect("high rate limit", MemoryGovernor.targetDistance(), 11);

        // Calm: grow one chunk every three seconds, never above the base.
        set("usage", 0.40);
        set("targetDistance", 11);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("calm grow", MemoryGovernor.targetDistance(), 12);

        set("usage", 0.40);
        set("targetDistance", 12);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("calm cap at base", MemoryGovernor.targetDistance(), 12);

        // Medium pressure: hold the current value.
        set("usage", 0.80);
        set("level", MemoryGovernor.Level.MEDIUM);
        set("targetDistance", 9);
        set("lastChangeNanos", System.nanoTime() - 5_000_000_000L);
        retune(System.nanoTime());
        expect("medium hold", MemoryGovernor.targetDistance(), 9);

        // Disabled control restores the base.
        set("usage", 0.95);
        set("targetDistance", 6);
        Field enabled = MemoryGovernor.class.getDeclaredField("enabled");
        enabled.setAccessible(true);
        enabled.setBoolean(null, false);
        retune(System.nanoTime());
        expect("disabled restore", MemoryGovernor.targetDistance(), 12);

        System.out.println(failures == 0 ? "PASS: memory governor logic" : "FAIL: " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void retune(long now) throws Exception {
        Method m = MemoryGovernor.class.getDeclaredMethod("retune", long.class);
        m.setAccessible(true);
        m.invoke(null, now);
    }

    private static void set(String name, Object value) throws Exception {
        Field f = MemoryGovernor.class.getDeclaredField(name);
        f.setAccessible(true);
        if (f.getType() == double.class) {
            f.setDouble(null, (Double) value);
        } else if (f.getType() == int.class) {
            f.setInt(null, (Integer) value);
        } else if (f.getType() == long.class) {
            f.setLong(null, (Long) value);
        } else {
            f.set(null, value);
        }
    }

    private static void expect(String label, int actual, int expected) {
        if (actual != expected) {
            System.out.println("FAIL: " + label + " actual=" + actual + " expected=" + expected);
            failures++;
        } else {
            System.out.println("ok: " + label + " = " + actual);
        }
    }
}
````

### `tools/JniSmokeTest.java`

````java
package com.rustboost.nativebridge;

/**
 * Developer smoke test for the JNI layer. Not part of the mod jar.
 *
 * <p>Run from the project root after {@code cargo build --release}:</p>
 * <pre>
 * javac -cp build/classes/java/main -d build/classes/smoke tools/JniSmokeTest.java
 * java -cp build/classes/java/main:build/classes/smoke:src/main/resources JniSmokeTest
 * </pre>
 * The file {@code src/main/resources/natives/<platform>/librustboost.so} must exist;
 * the Gradle task {@code bundleNatives} creates it in the build output.
 */
public final class JniSmokeTest {
    private static int failures;

    public static void main(String[] args) {
        System.out.println("native load: " + NativeLib.load() + " -> " + NativeLib.describe());
        if (!NativeLib.available()) {
            System.out.println("FAIL: native layer did not load");
            System.exit(1);
        }

        double[] xs = {0.0, 3.0, 10.0, 1.0};
        double[] ys = {0.0, 4.0, 0.0, 1.0};
        double[] zs = {0.0, 0.0, 0.0, 1.0};

        long[] nativeMask = new long[1];
        long[] javaMask = new long[1];
        int nativeKept = NativeLib.distMask(0, 0, 0, 25.0, xs, ys, zs, 4, nativeMask);
        int javaKept = Kernels.javaDistMask(0, 0, 0, 25.0, xs, ys, zs, 4, javaMask);
        check("distMask count", nativeKept, javaKept);
        check("distMask bits", nativeMask[0], javaMask[0]);

        int[] nativeOut = new int[2];
        int[] javaOut = new int[2];
        int nativeCount = NativeLib.nearestK(0, 0, 0, 1e9, xs, ys, zs, 4, 2, nativeOut);
        int javaCount = Kernels.javaNearestK(0, 0, 0, 1e9, xs, ys, zs, 4, 2, javaOut);
        check("nearestK count", nativeCount, javaCount);
        check("nearestK index 0", nativeOut[0], javaOut[0]);
        check("nearestK index 1", nativeOut[1], javaOut[1]);

        double nativeGov = NativeLib.governor(100.0, 30.0, 16.0, 10.0, 200.0, 8.0);
        double javaGov = Kernels.javaGovernor(100.0, 30.0, 16.0, 10.0, 200.0, 8.0);
        System.out.println("governor native=" + nativeGov + " java=" + javaGov);
        if (Math.abs(nativeGov - javaGov) > 1.0e-9) {
            System.out.println("FAIL: governor mismatch");
            failures++;
        }

        System.out.println(failures == 0 ? "PASS: native and java kernels agree" : "FAIL: " + failures + " mismatch(es)");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String label, long nativeValue, long javaValue) {
        if (nativeValue != javaValue) {
            System.out.println("FAIL: " + label + " native=" + nativeValue + " java=" + javaValue);
            failures++;
        } else {
            System.out.println("ok: " + label + " = " + nativeValue);
        }
    }
}
````

