# Roadmap de otimizações — RustBoost (para o autor)

Base: dissecação do jar 0.1.0 (`docs/02-analise-mod-do-amigo.md`).
Ordenado por **impacto no usuário de 6GB / pack de 500 mods ÷ esforço**.
Cada item ganha validação no protocolo `03-plano-diagnostico-6gb.md`.

## Descoberta do binário (correção rápida)

- O `.so` exporta `Java_..._NativeLib_frustumMask`, mas `NativeLib.java` **não
  declara esse método** — código nativo órfão. Ou liga o kernel de frustum
  (ganho real no culling batch) ou remove do build. Hoje é peso morto no jar.

## P0 — impacto imediato, risco baixo

### 1. Nativo para Windows (`x86_64-pc-windows-msvc`) e macOS (aarch64)
A maioria dos jogadores é Windows; hoje caem no fallback Java e o diferencial
Rust some. O carregador (`NativeLib.platformDir()`) já é multi-plataforma —
falta compilar + empacotar + CI (GitHub Actions, matrix de targets).

### 2. Governor de memória orientado a pausas de GC, não só a uso
Hoje `MemoryGovernor` olha `usage` vs limiares. Em heap apertado, o sintoma que
machuca é a **pausa de GC**. Ler `GarbageCollectorMXBean` (G1 Young/Old: tempo
e contagem) e antecipar o shrink quando as pausas sobem — reage antes do
limiar crítico, sem OOM.

### 3. Modo compatibilidade com EntityCulling (e Sodium)
Culling de entidade duplicado = trabalho dobrado e possível flicker.
Detectar a presença do mod (`FabricLoader`/`ModList.isLoaded`) e: ou desligar
nosso mixin de entidade, ou expor `/rustboost engine cull off`. Medir os
quatro cenários (ambos / só um / só outro / nenhum).

## P1 — os grandes ganhos de gameplay em packs pesados

### 4. Tick-throttling de block entities fora de vista
Em ATM10 o peso dominante não é render — são **máquinas tickando** (milhares de
block entities). Mixin em `BlockEntityTicker` com orçamento: entidades fora do
frustum/raio tickam a cada N ticks (adaptativo pelo tick ms EWMA que já existe
no `ServerGovernor`). Maior ganho de FPS/tick do roadmap.

### 5. Higiene de memória (a metade que falta no 0.1.0)
O governor reage à heap encolhendo distância; falta **reduzir o que a heap
guarda**: dedupe de strings/NBT repetidos (ex.: intern de componentes de item),
cache de `ItemStack` de UI, limpeza de caches de mods conhecidos via API
segura. Meta: mesma experiência com 3.5 GB que hoje precisa de 4 GB.

### 6. Orçamento de partículas por distância
`ParticleBudget` derruba globalmente (FIFO implícito). Priorizar partículas
**próximas e relevantes** (dano, crafting) e derrubar primeiro as distantes —
mesmo orçamento, percepção visual muito melhor.

## P2 — polimento

### 7. Config declarativa + tela
Hoje tudo é via comandos. `ModConfigSpec` + tela (mod menu) para perfis e
limiares; comandos ficam como atalho.

### 8. Etiqueta de servidor
O mod carrega em BOTH: em servidor de terceiros, o `ServerGovernor` tickando
ali pode não ser bem-vindo. Default: só client, a menos que o dono do servidor
ative explicitamente.

### 9. Persistência de métricas
O `Measure` já mede — gravar baseline/histórico em CSV/log para comparar
versões do mod (prova de que a otimização X melhorou Y%).

## Critério de aceite (para tudo)

Sessão de 30 min no ATM10 real, perfil 6GB: sem stutter >200 ms, sem OOM,
pausas de GC < 300 ms, e o número do `/rustboost measure` melhor que a
baseline — registrado antes/depois.
