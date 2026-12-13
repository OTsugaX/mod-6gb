# Design: RustBoost 8GB/600mods — evolução incremental (v0.2)

Data: 2026-12-13 · Status: aprovado na abordagem A (evolução incremental) pelo dono do projeto
Repositório: `~/mod-6gb/rustboost/` (fonte do RustBoost v0.1.0, MIT)

## Intenção e porquê

Um único usuário (privado, só Linux) quer jogar um modpack de **~600 mods no
Minecraft 1.21.1 / NeoForge 21.1** num PC com **8 GB de RAM** (7,5 GB medidos,
Intel HD 520 integrada, 4 threads) a **~30 FPS estáveis** — "feio mas jogável"
é aceitável; travar não. O RustBoost v0.1 (do amigo) já traz governors de
frame/memória, culling de entidades em Rust e perfis. O próprio roadmap do
autor marca "8 GB, 600 mods" como *muito difícil*; este projeto empurra esse
limite com código novo em cima do código dele.

## Metas / não-metas / anti-metas

**Metas**
- Sessão de 30 min num pack de ~600 mods: média ~30 FPS, sem pausa de GC > 300 ms, sem OOM, sem crash
- Cada melhoria com medição A/B (`/rustboost measure` + `gc.log`) antes/depois
- Código, testes e docs no repositório do amigo (fork privado), estilo do código dele preservado

**Não-metas**
- Não substituir o renderizador (Embeddium cuida disso na composição do pack)
- Não portar para Windows/macOS (privado, Linux)
- Não criar UI/tela de config (comandos bastam)

**Anti-metas (falha mesmo funcionando)**
- Otimização placebo: opção que só faz o que o usuário já faria no options.txt
- Enfraquecer verificação ou "provar" ganho sem medição comparada no mesmo cenário
- Governador que oscila (derruba/sobe distância em ciclo curto)

## Restrições

- Máquina de teste é a própria máquina-alvo: 7,5 GB RAM total → build do
  NeoForge pede 4–6 GB livres na primeira descompilação (fechar o resto;
  `gradle.properties` já usa ModDevGradle)
- Rust toolchain 1.100 instalada; fallback Java do v0.1 não pode regredir
- Mixins em `1.21.1` com nomes oficiais (`remap=false`); qualquer mixin novo
  segue o padrão dele (seção client, `defaultRequire: 1`)
- Pack de teste: ~600 mods NeoForge 1.21.1 montados via API do Modrinth
  (ATM10 é CurseForge e o download direto está bloqueado); embeddium +
  modernfix + ferritecore entram no pack como linha de base da composição

## Abordagens consideradas

- **A) Evolução incremental no código dele (escolhida)** — manter arquitetura
  (governors + kernels Rust + mixins), adicionar alavancas por ordem de
  impacto. Trade-off: sem reestruturação, mas resultado rápido e risco baixo.
- **B) Refatoração agressiva** — rejeitada: semanas de trabalho e ganho
  estrutural sem valor para usuário único privado.
- **C) Só composição de mods existentes** — rejeitada: não cumpre o pedido
  (modificar/otimizar/adicionar) e não passa o limiar mapeado pelo autor.

## Escopo da v0.2 (o que será construído, em ordem)

### 1. Baseline antes de tudo (medição, não código)
Pack de ~600 mods montado do Modrinth; rodada com v0.1 atual; registrar FPS
médio, ms/frame, ms/tick, pausas de GC (`gc.log`), heap. Este número é a régua.

### 2. MemoryGovernor orientado a pausas de GC (arquivo: `MemoryGovernor.java`)
Hoje: thresholds de `usage` (82%/90%) + contagem de `gcDrops` só para exibição.
Mudança: amostrar `GarbageCollectorMXBean` (G1 Young/Old — tempo e contagem);
novo sinal `gcPressure` (taxa de pausa ms/s na janela); nível HIGH/CRITICAL
também dispara com pausas sustentadas mesmo com heap < 82% (antecipa antes do
OOM). Histerese existente e intervalos de shrink/grow preservados.
Config nova: `gcPauseTargetMs` (padrão 200) em `config/rustboost.properties`.

### 3. Tick-throttling de block entities fora de vista (novo mixin)
Em pack de máquinas, milhares de `BlockEntity` tickam sempre. Mixin no
ticker de block entity: entidades fora do frustum/raio tickam 1 a cada N
ticks, N adaptativo pelo tick-ms EWMA do `ServerGovernor` (single player).
Nunca throttlear: block entities com inventário aberto por jogador, os do
chunk do jogador. Exclusão por lista config (`neverThrottle`, IDs de mod).
Contadores: `throttled/s` em `/rustboost stats`.

### 4. Higiene de memória (novo pacote `opt.memory`)
O governor só reage encolhendo distância; falta reduzir o que a heap guarda:
- dedupe de strings/NBT repetidos em path quente (intern pool limitado, estilo FerriteCore)
- cache de componentes de item (`ItemStack` component patch) com teto LRU
- gatilho ligado ao `Level` do MemoryGovernor: em CRITICAL, soltar caches fríos
Regra de segurança: nada de tocar em dados vivos de mundo; só caches
reconstruíveis. Validar com heap dump antes/depois (`jcmd GC.class_histogram`).

### 5. Kernel `frustumMask` órfão ligado (Rust + `NativeLib.java`)
O `.so` exporta `frustumMask` mas o Java não declara. Ou integrar ao batch de
culling do `CullCache` (economiza o loop Java de distância) ou remover do
Rust. Decisão no build: medir; se não houver ganho, remover e documentar.

### 6. Culling visual barato (novo mixin, opcional se o tempo apertar)
Sombra e nametag de entidade distante cortados (o roadmap dele já lista).

## Critério de aceite (obrigatório, por item e no final)

- Pack 600 mods, 8 GB (`-Xmx4G` + flags G1), mesmo roteiro de jogo (spawn →
  explorar → base com máquinas), 3 repetições por lado
- Item só entra se melhorar ≥ 5% a métrica-alvo sem regredir as outras
- Final: média ≥ 30 FPS, pausas GC < 300 ms, zero OOM em 30 min — ou
  relatório honesto do que impede (o "não cabe" do autor documentado com números)

## Deixado para o builder (decisões de implementação)

- Implementação exata do adaptador de tick-throttling (qual mixin/call-site)
- Estrutura interna do dedupe (onde enganchar sem tocar dados de mundo)
- Se o pack de teste monta por categorias ou top-downloads do Modrinth
- Formato do log de decisões do governor para comparação A/B
