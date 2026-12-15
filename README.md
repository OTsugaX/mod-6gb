# RustBoost — The Janitor

[Guia de continuidade até a versão 1.0](docs/continuidade-1.0.md) · estado da implementação, painel, verificações e próximos marcos.

**Otimizador ao vivo para modpacks pesados** (NeoForge 1.21.1, Java 21, núcleo Rust).
*It cleans what you can't see.* · *Otimize. Jogue. Sem travar.*

Site: https://otsugax.github.io/the-janitor-site/

**Colaboradores: começam por [`CONTRIBUTING.md`](CONTRIBUTING.md)** — mapa do projeto,
roadmap até a 1.0, toolkit do time e fluxo de contribuição. Regras obrigatórias no [`AGENTS.md`](AGENTS.md).

O mod mede o tempo de frame e o tempo de tick em execução, e move o raio de culling de entidades
com um controlador escrito em Rust. A cada frame, o culling de entidades é calculado em lote
também em Rust (uma chamada JNI por frame, não por entidade).

## O que ele faz

| Peça | Onde | Função |
|------|------|--------|
| `native/rustboost` | Rust (cdylib) | Kernels de distância, k vizinhos mais próximos, plano de frustum e o governador adaptativo |
| `NativeLib` / `Kernels` | Java | Carrega a biblioteca do jar e cai para um fallback Java idêntico se ela falhar |
| `ClientGovernor` | Java | Mede o frame time e chama o governador a cada 16 frames |
| `ServerGovernor` | Java | Mede o tempo de tick do servidor (single player e dedicado) |
| `CullCache` | Java | Uma chamada nativa por frame marca as entidades dentro do raio vivo |
| `EntityRenderDispatcherMixin` | Mixin (cliente) | Pula o render de entidades fora do raio |

O raio começa em 96 blocos. Quando o frame time passa do alvo, o governador reduz o raio até 24 blocos.
Quando o frame time fica folgado, ele cresce de volta até 160 blocos. A mudança é suave (passo máximo
de 6 blocos por ajuste) para não alternar.

Entidades que nunca são removidas do render: a entidade da câmera, o jogador local, entidades com
nome customizado visível, entidades brilhando (`Glowing`) e veículos/passageiros.

## Comandos

```
/rustboost status             # estado vivo, raio atual, puladas/s, versão nativa
/rustboost stats              # contadores: puladas/s em 1s, 5s e 30s, total, fps
/rustboost reset              # zera os contadores
/rustboost measure [segundos] # mede uma janela (padrão 10 s): fps, ms/frame, ms/tick, puladas/s
/rustboost on|off             # liga/desliga
/rustboost target <fps>       # define o alvo (10 a 480)
/rustboost nearest <n>        # roda o kernel nativo de vizinhos mais próximos
/rustboost reload             # relê config/rustboost.properties
/rustboost memory             # pressão de memória e a distância de render em uso (alias: ram)
/rustboost memory on|off      # liga/desliga o controle de memória
/rustboost perfil             # mostra o perfil atual
/rustboost perfil <nome>      # aplica leve | medio | pesado | auto
/rustboost motor              # lista os mods de render instalados
/rustboost particulas         # limite de partículas por segundo
/rustboost particulas on|off  # liga/desliga o limite
```

## Perfis prontos

Um perfil aplica de uma vez as opções que mais pesam no FPS:

| Perfil | Distância | Simulação | Gráficos | Partículas | Nuvens | Mipmap | Alvo FPS |
|--------|-----------|-----------|----------|------------|--------|--------|----------|
| `leve` | 5 chunks | 4 chunks | rápidos | mínimas | off | 0 | 60 |
| `medio` | 8 chunks | 6 chunks | rápidos | reduzidas | rápidas | 2 | 75 |
| `pesado` | 12 chunks | 8 chunks | bonitos | todas | rápidas | 4 | 120 |

`auto` escolhe pelo heap do jogo: menos de 3,5 GB usa `leve`, menos de 6,5 GB usa `medio`.
Tudo isso é opção normal do jogo (`options.txt`), então dá para ajustar depois à mão.

## Controle de distância por FPS

Além da memória, o mod olha o FPS. Se o jogo fica abaixo de 70% do alvo por 3 segundos, ele tira
1 chunk da distância de render. Se fica acima de 95% por 8 segundos, ele devolve 1 chunk, até o valor
base do usuário. A distância usada é sempre a menor entre a pedida pela memória e a pedida pelo FPS.

## Limite de partículas

Acima de 4000 partículas por segundo (`maxParticles`), as novas são descartadas. As que já existem
continuam. Partículas sempre visíveis (fogos, confete) não são cortadas. É o ajuste mais visível:
chuva e fumaça ficam mais pobres.

## Trocar o motor de render

O RustBoost não troca o motor: um mod não substitui o renderizador do Minecraft. Para trocar o motor
use Embeddium (NeoForge 1.21.1), junto com ModernFix e FerriteCore. O RustBoost age em cima do motor
que estiver lá, reduzindo o que ele precisa desenhar. `/rustboost motor` mostra o que está instalado.

## Controle de memória ao vivo

A cada segundo o mod lê o heap do Java. Quando a pressão passa de 82% (`memoryHigh`), ele reduz a
distância de render em 1 chunk por segundo. Em 90% (`memoryCritical`), ele cai direto para
`minViewDistance`. Quando a pressão volta para baixo de 77%, ele sobe 1 chunk a cada 3 segundos, até
o valor original. O plano completo está em [docs/plano-memoria.md](docs/plano-memoria.md).

- No servidor ele usa `PlayerList#setViewDistance`. No cliente ele muda a opção de distância de
  render e recarrega os chunks.
- O controle é separado do culling. `/rustboost off` não mexe nele.
- `/rustboost memory off` devolve a distância original na hora.
- Config: `memoryControl`, `minViewDistance`, `memoryHigh`, `memoryCritical`, `baseViewDistance`.
  Use `baseViewDistance=0` para pegar o valor do jogo.

## Como medir o ganho

1. Fique parado em um lugar com muitos mobs e olhe sempre para a mesma direção.
2. Rode `/rustboost on` e depois `/rustboost measure 30`. Espere o resultado no chat.
3. Rode `/rustboost off` e `/rustboost measure 30` de novo, no mesmo lugar.
4. Compare os dois `fps` e os dois `ms/frame`.

O resultado aparece no chat e no `/rustboost stats`. Com o mod desligado o valor de `puladas/s` fica em 0.
O contador "puladas/s" conta chamadas de render de entidade que o mod pulou, não entidades únicas.

Config: `config/rustboost.properties` (`enabled`, `targetFps`, `cullRadius`, `profile`, `fpsControl`,
`particlesControl`, `maxParticles`).

## Como compilar

Requisitos: JDK 21, Gradle 8.9+ (use o wrapper) e Rust estável (`rustup`). O primeiro build
do NeoForge precisa de uns 4 a 6 GB de RAM livres, porque a ferramenta descompila o Minecraft.

```bash
./gradlew build        # compila o Rust, empacota a lib no jar e monta build/libs/rustboost-0.1.0.jar
./gradlew runClient    # roda o cliente em desenvolvimento
```

O Gradle roda `cargo build --release` e copia `librustboost.so` / `rustboost.dll` / `librustboost.dylib`
para `natives/<os>-<arch>/` dentro do jar. Para pular a parte nativa em um build só de Java:
`./gradlew build -PskipNative`.

Builds devem ser feitos em cada sistema operacional em que o mod vai rodar, ou as bibliotecas dos
outros sistemas precisam ser colocadas em `src/main/resources/natives/<os>-<arch>/` antes do `build`.
Se a biblioteca do sistema atual faltar, o mod continua funcionando com o fallback Java.

## Testes

```bash
cd native/rustboost && cargo test          # 8 testes dos kernels e do governador
```

`tools/JniSmokeTest.java` compara a camada nativa com o fallback Java. Ele carrega a `.so` do jar,
executa os mesmos três kernels e falha se os resultados divergirem.

Rode com a biblioteca já empacotada:

```bash
javac -cp build/classes/java/main -d build/classes/smoke tools/JniSmokeTest.java
java -cp build/classes/java/main:build/classes/smoke:src/main/resources com.rustboost.nativebridge.JniSmokeTest
```

## Notas

- NeoForge 21.1 roda com os nomes oficiais da Mojang em produção, então o mixin usa `remap = false`
  e o jar não leva refmap.
- O mixin é listado na seção `client` do `rustboost.mixins.json`: em servidor dedicado ele não carrega.
- Sem perfil e sem limite de partículas, o mod só decide o que é desenhado. Com perfil, ele muda
  opções reais do jogo; com limite de partículas, corta efeitos. Os dois podem ser desligados.

### Mudanças em desenvolvimento · F2

A pressão de CPU e memória do Linux pode ajustar o orçamento de partículas,
a distância efetiva de renderização e a simulação do servidor integrado.
Em `config/rustboost.properties`, `osPressureShadow=true` acompanha o nível
em `/rustboost memory` sem aplicar os limites. Para testar os ajustes, use
`osPressureShadow=false` e `osPressureControl=true`. Ambos começam desligados.
Use `/rustboost reload` após editar a configuração.

Os limiares padrão de PSI avg10 são `osCpuLevels=40,60,80` e
`osMemLevels=5,15,30`. Cada faixa precisa de 2 s para entrar e 15 s para
sair. A partir do nível 1, o orçamento de partículas cai em 25%. Nos níveis
2 e 3, o teto virtual de renderização diminui em 2 e 4 chunks, a um chunk
por 5 s. O nível 3 também reduz a simulação integrada em 2 chunks. A F2
preserva as opções salvas. Sodium e Embeddium desativam seu teto de
renderização, e C2ME desativa seu ajuste de simulação.

### Painel do The Janitor

No menu principal, abra **Mods → The Janitor → Configurar**. No mundo, use
`/janitor` para abrir as configurações do cliente. As mudanças individuais
são salvas ao selecionar o valor. Os quatro perfis de vídeo pedem confirmação
antes de substituir as preferências do Minecraft. Em multiplayer, o painel
edita a instância local; comandos de servidor continuam disponíveis em
`/rustboost`.

A sonda experimental de fornalhas inicia desligada. No servidor integrado,
habilite **Sonda de fornalhas** e consulte `/rustboost stats`. Cada previsão
compara o NBT antes e depois do tick de uma fornalha vanilla ociosa. O tick
original sempre roda. Os contadores mostram as previsões e divergências da sessão.
