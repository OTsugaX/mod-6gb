# CONTRIBUTING.md — Guia completo para colaboradores

Bem-vindo ao **The Janitor** (RustBoost). Este documento é o mapa completo:
o que já temos, o caminho até a 1.0, e o toolkit que o time usa. Leia o
`AGENTS.md` também — ele é lei aqui.

---

## 1. O PROJETO HOJE

**O que é:** otimizador ao vivo para modpacks pesados de Minecraft
(NeoForge 1.21.1, Java 21) com núcleo nativo em Rust (JNI). Mede frame
time, tick e memória a cada segundo e corta o que ninguém está olhando.

**Versão atual: v0.2.2** (no banco de testes)

| Camada | Onde | O que |
|---|---|---|
| Kernels Rust | `native/rustboost/` (cdylib) | `distMask`, `nearestK`, `governor`, `frustumMask` — lote, 1 JNI/frame, fallback Java sempre |
| Governors | `src/main/java/com/rustboost/opt/` | ClientGovernor, ServerGovernor, MemoryGovernor (GC-aware via GcPauseMonitor), ViewBudget, ParticleBudget, Profiles |
| Mixins | `src/main/java/com/rustboost/mixin/` | Culling de entidades no `shouldRender` (sombras/nametags seguem o mesmo gate) |
| Painel | `command/RustBoostCommand.java` + `Panel.java` | Dashboard com barras (seu design) em todos os comandos |
| Telemetria | `opt/Telemetry.java` | CSV por segundo em `logs/telemetry-*.csv` |
| Bot de bench | `bot/janitor-bot.js` | Mineflayer (pendente: NeoForge 21.1 rejeita cliente vanilla na negociação — ver §5) |
| Site | https://otsugax.github.io/the-janitor-site/ (repo `OTsugaX/the-janitor-site`) | Landing + bench + FAQ + roadmap |

**Comandos do mod:** `/rustboost` (painel) · `status` · `stats` ·
`memory on|off` · `perfil leve|medio|pesado|auto` · `particulas on|off` ·
`target <fps>` · `measure <s>` · `motor` · `on|off` · `reset` · `reload`

---

## 2. O QUE JÁ ESTÁ PROVADO (bench documentado)

Setup oficial: **Infinity Legacy II — Single Player** (também validado no
ATM10: To the Sky) · 8 GB de RAM, 6 GB alocados · GPU integrada · sessões
de 30 min · roteiro fixo · 3 medições por lado, sem o mod primeiro.

| Métrica | Sem o mod | Com o mod |
|---|---|---|
| FPS em combate (10 mobs) | 24 (oscilando) | 63–78 estáveis |
| Heap do servidor | 90% | 36–47% (CALMA) |
| Pior pausa de GC | 475 ms | 324 ms (alvo ≤300 na v0.3) |
| Tick do servidor | — | 2–3 ms de 50 ms |

Documentos: `docs/sessao-1-baseline.md`, `docs/sessao-2-rustboost.md`,
`docs/sessao-3-v0.2-gc.md`, `docs/sessao-1/2/3` capturas F3 em
`site/provas/`.

---

## 3. ROADMAP ATÉ A 1.0 (o que seguiremos)

Regra de ouro (do AGENTS.md e do autor): **cada versão entra com número
antes/depois. Sem número, não entra.** Features delicadas só com modo
sombra (1h sem divergência) e opt-in.

### v0.2.x — Painel + telemetria (em andamento)
- [x] Painel de chat com barras (todos os comandos)
- [x] Telemetria CSV automática
- [ ] Bench A/B com bot player (bloqueado: ver §5)

### v0.3 — Máquinas que dormem + pressão do S.O.
- [ ] **Sono de block entities (F1a)**: sondagem de pureza por fingerprint
      de NBT, backoff exponencial (2,4,8...), acordar por eventos
      (setChanged, vizinhança, interação, chunk), **modo sombra 1h sem
      divergência antes de virar padrão**, canário a cada 200 ticks,
      denylist fixa (hopper, spawner, beacon, sculk...) + regex
- [ ] **Pressão do S.O. (F2)**: PSI (/proc/pressure), /proc/meminfo,
      throttling térmico, prioridade de threads (nice em JIT/GC),
      P-cores/E-cores → alimenta PressureLevel (Fase 0 já pronta)
- [ ] **Caça à memória fria (F6)**: jcmd GC.class_histogram +
      NativeMemoryTracking primeiro; alvo só com redução medida
- ✅ Infra pronta: `PressureLevel` (histerese 2s/15s) +
      `FeatureGuard` (circuit breaker, 3 falhas → cooldown)

### v0.4 — Feio rápido
- [ ] Opacificação por distância (folhas/vidro → sólidos longe; backend
      vanilla + backend Sodium/Embeddium)
- [ ] Flow field em Rust para hordas (6+ mobs, Dijkstra compartilhado,
      orçamento 2ms/tick)
- [ ] Acelerador nativo Windows/macOS (CI multiplataforma)

### v0.5 — Lançamento público 🚀
- [ ] Modrinth + CurseForge
- [ ] Repositório público estável + docs completas
- [ ] Benchmarks públicos por versão

### v0.6 → v0.8 → 1.0
- v0.6: aviso de conflito de mods · proteção de mod da poda · servidor
  ganha a parte de memória
- v0.7: Nether/End mais leves · mobs longe gastam menos CPU · tabela
  pública de FPS por versão
- v0.8: 1h sem queda de FPS · 25 packs com perfil pronto · manual público
- **1.0**: estável, documentado, comprovado

### Além da 1.0 (visão)
- Absorver os papéis dos mods famosos em núcleos nativos próprios (só
  depois de provar que empata ou vence)
- Agente otimizador ao vivo (telemetria → ajuste em tempo real)
- 60% do modpack em Rust

---

## 4. TOOLKIT DO TIME (skills, MCPs, conectores)

### 4.1 Skills OpenCode (instaladas em ~/.config/opencode/skills/)

**Processo de desenvolvimento:**
- `superpowers` (plugin): brainstorming, writing-plans, executing-plans,
  test-driven-development, verification-before-completion,
  systematic-debugging, requesting-code-review, finishing-a-development-branch
- `intent-driven-development`, `incremental-implementation`

**Domínio Minecraft:**
- `minecraft-modding` — NeoForge 1.21.x, mixins, registro, datagen
- `minecraft-testing` — GameTests/JUnit
- `minecraft-modpack-performance` — protocolo de bench (spark, gc.log)
- `minecraft-server-admin` — operação de servidor, RCON
- `minecraft-datapack` — datapacks (quando precisar)

**Design/UX:**
- `taste-skill` (design-taste-frontend) — o padrão visual do site
- `design`, `canvas-design`, `ui-ux-pro-max`, `banner-design` — banners, ícones, identidade

**Marketing/copy:**
- `copywriting`, `copy-editing` — anúncios e páginas
- `skill-library` — biblioteca de skills sob demanda (`skillctl enable <nome>`)

### 4.2 MCPs (servidores em ~/.config/opencode/opencode.json)

| MCP | Para quê | Instalar |
|---|---|---|
| **context7** | Documentação viva de libs (NeoForge, Mixin) antes de escrever código | `opencode mcp add context7 --global -- npx -y @upstash/context7-mcp` |
| **minecraft-dev** | Fontes decompiladas do Minecraft (confirmar assinatura de mixin — F1a depende disso) | `opencode mcp add minecraft-dev --global -- npx -y @mcdxai/minecraft-dev-mcp@1.2.1` ⚠️ precisa Node 22/24 LTS (better-sqlite3 sem prebuild para Node 26) |
| **gitnexus** | Grafo de código | `opencode mcp add gitnexus --global -- npx -y gitnexus@1.6.12 mcp` |

### 4.3 Conectores e infra

| Ferramenta | Uso | Instalar |
|---|---|---|
| **gh CLI** + conta GitHub | Repos, Codespaces, Pages, PRs | `gh auth login` |
| **GitHub Codespace** `rustboost-test` | Servidor de bench (4 vCPU/15 GB, ~30h/mês free) | `gh cs create --repo OTsugaX/mod-6gb --machine standardLinux32gb` |
| **playit.gg** (no Codespace) | Túnel TCP para jogadores entrarem no servidor de teste | daemon em tmux com loop de supervisor |
| **agent-browser** | Automação de navegador (downloads do CurseForge, testes de site) | `npm i -g agent-browser && agent-browser install` |
| **Chrome for Testing** | Screenshots/verificação visual | incluído no agent-browser |
| **Rust toolchain** | Compilar os kernels | `rustup` (estável) |
| **Java 21 (Temurin)** | Build do mod | JDK igual ao do jogo |

### 4.4 Servidor de bench (receita completa)

```bash
gh cs start -c rustboost-test-x5v9q9p6vwv6cv7g9
gh cs ssh -c rustboost-test-x5v9q9p6vwv6cv7g9
# servidor: ~/atm10sky (ATM10SKY) ou ~/atm10puro (ATM10)
# startserver.sh (ATM10_RESTART=false), user_jvm_args.txt (-Xmx10G + flags G1 + gc.log)
# RCON local em 127.0.0.1:25575. Obtenha a credencial no cofre da equipe.
# túnel: tmux playit (supervisor) → cheerleader-brit.tun.ply.gg:25565
```

---

## 5. COMO CONTRIBUIR (o fluxo)

1. **Leia o `AGENTS.md`** — é lei (fallback Java, lote JNI, threads donas,
   detecção de conflitos, benchmark antes/depois).
2. **Uma feature por branch**: `git switch -c feat/<nome>`.
3. **TDD**: teste RED primeiro (tools/*Check.java, mesmo padrão), depois
   implementação, depois o suite inteiro verde.
4. **Modo sombra** para features de tick/comportamento: calcula sem agir,
   1h sem divergência antes de virar padrão. Opt-in na config.
5. **Benchmark antes/depois** com o protocolo da seção 2. Sem número, o PR
   não entra.
6. **PR com**: o que mudou, como testar, números, limitações conhecidas.
7. Commit: uma mudança lógica por commit, changelog atualizado.

**Checks que rodam em todo PR (VM do bench):**
```bash
javac -cp build/classes/java/main -d build/classes/check tools/PanelCheck.java tools/MemoryGovernorCheck.java tools/GcGovernorCheck.java tools/TelemetryCheck.java tools/JniSmokeTest.java
java -cp <cp completo> com.rustboost.command.PanelCheck  # etc — todos PASS
java -cp build/classes/java/main:build/classes/smoke:build/resources/main com.rustboost.nativebridge.JniSmokeTest
```

---

## 6. PENDENTES CONHECIDOS

- [ ] minecraft-dev MCP: precisa Node 22/24 LTS (better-sqlite3 sem
      prebuild para Node 26) — necessário para as assinaturas "(verificar)"
      da F1a
- [ ] Bot player: NeoForge 21.1 rejeita cliente vanilla na negociação de
      rede (mineflayer não fala o protocolo modded). Alternativas: cliente
      modded headless na VM (+ Baritone) ou implementar a negociação
- [ ] Acelerador nativo Windows/macOS (CI com matriz de runners)
- [ ] Parchment no build (nomes de parâmetros para os mixins novos)
