# Análise do mod do amigo — RustBoost 0.1.0

Analisado em 2026-12-13 por dissecação do jar (`/home/novalaos/Projetos/rustboost-0.1.0.jar`):
estrutura, `neoforge.mods.toml`, `javap` das classes, strings do `.so`.

## Identificação

- **Nome:** RustBoost · **versão:** 0.1.0 · **licença:** MIT
- **Loader:** NeoForge (`javafml`, loader 4+) · **Minecraft:** [1.21.1, 1.22) — **exatamente a base do ATM10**
- **Dependência:** NeoForge ≥ 21.1.0, ambos os lados (client + server)
- **Autor:** "RustBoost" · issue tracker placeholder (`example.invalid`) → estágio inicial
- **Diferencial técnico:** camada nativa em **Rust** (`natives/linux-x86_64/librustboost.so`,
  `rustc` + cargo, rustc-demangle/gimli nos symbols) com **fallback Java completo**

## O que ele realmente faz (verificado por assinatura/bytecode, não pelo README)

| Módulo | Classe(s) | O que faz de fato |
|---|---|---|
| **Culling de entidades vivo** | `EntityRenderDispatcherMixin`, `Tuning`, `CullCache` | injeta em `shouldRender`: raio de cull **dinâmico** movido por EWMA de frame/tick time (tiers, `targetFrameMs`, contador `CULLED_ENTITIES`) |
| **Governor client** | `ClientGovernor`, `ViewBudget` | mede frame time via `RenderFrameEvent.Pre/Post`; ajusta render distance dentro de faixas (MIN/MAX_CHUNKS, razões 0.7/0.95, janelas lenta/rápida de 3–8 s) |
| **Governor de memória** | `MemoryGovernor` + `Level` | amostra uso de heap (`Runtime.maxMemory`), limiares high/critical, **encolhe render distance quando a RAM aperta** e devolve depois (janelas de shrink/grow, margem de liberação) |
| **Governor server** | `ServerGovernor` | mede tick time no `ServerTickEvent` |
| **Orçamento de partículas** | `ClientLevelParticleMixin`, `ParticleBudget` | limite máx/partículas-segundo com contador `dropped` (telemetria honesta) |
| **Perfis** | `Profiles` + `Preset` | LEVE/MEDIO/PESADO/**auto** — render/sim distance, graphics, particles, clouds, mipmap, fpsLimit, entityShadows, biomeBlend; `auto` escolhe por `maxMemory`; aceita nomes em PT (baixo/medio/pesado/automatico) |
| **Kernels Rust** | `NativeLib` (JNI), `Kernels` | `distMask` (frustum+distância em bitmask), `nearestK` (k-vizinhos), `governor` (ajuste de raio) — **todos com gêmeo Java** (`javaDistMask`, `javaNearestK`, `javaGovernor`) e contadores `nativeCalls`/`fallbackCalls` |
| **Medição embutida** | `Measure` | `/rustboost measure <s>`: frame/tick ms agregados, resultado entregue no chat — cultura de evidência dentro do próprio mod |
| **Comandos** | `RustBoostCommand` | status, stats, profile, engine (nativo vs fallback), particles on/off, memory on/off, reset, target, nearest, reload |

## Veredicto

### Resolve melhor que todos
- **O buraco exato que mapeamos**: governança por memória (`MemoryGovernor`) +
  escalonamento dinâmico por frame time + perfis de um clique. É o "Sodium
  Companion / Modo 6GB" que descrevemos — o amigo já construiu o núcleo.
- **Engenharia honesta**: fallback Java para cada kernel nativo, contadores de
  quantas chamadas caíram no fallback, contador de partículas descartadas,
  medição embutida. Nada de placebo à primeira vista.

### Limites e riscos (adversarial)
1. **Só `linux-x86_64` nativo** — a maioria dos jogadores é Windows: cairão no
   fallback Java (funciona, mas o diferencial Rust some). Precisa de `.dll`/macOS.
2. **Não toca no pipeline de chunks** — território do Sodium; correto, mas
   confirma que é *complemento*, não substituto.
3. **Conflito potencial com EntityCulling** — culling de entidade duplicado;
   precisa de teste de compatibilidade (desligar um dos dois e medir).
4. **Higiene de memória rasa** — reage à heap encolhendo distância, mas não
   ataca caches/NBT/dedupe (nossa metade restante do plano).
5. **0.1.0 nunca provado em 500 mods** — e o governor de memória altera
   `renderDistance` do options.txt? (verificar se aplica ao vivo ou só
   gravado; impacto em ATM10 precisa de medição).
6. Server-side também ativo (BOTH) — em servidor dedicado de terceiros, o
   governor de tick roda lá; checar comportamento/etiqueta.

### Estratégia recomendada
**Construir com ele, não competir.** Contribuições de maior valor na ordem:
1. Validar no protocolo `03-plano-diagnostico-6gb.md` (ATM10 real, spark + gc.log)
2. Build nativo para **Windows** (dll) e CI
3. Módulo de higiene de memória (caches/NBT/dedupe) — o pedaço que falta
4. Painel/diagnóstico para o usuário leigo (onde está o gargalo)
5. Testes de compatibilidade (Sodium, EntityCulling, ImmediatelyFast)

## Riscos

- Manutenção: projeto pessoal 0.1.0, tracker placeholder — bus factor baixo
- Licença MIT: reuso/com贡献 liberado ✅
- Mixins com `defaultRequire: 1`: atualização de MC pode quebrar até remapeio
