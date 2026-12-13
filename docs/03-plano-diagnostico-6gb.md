# Plano de diagnóstico — perfil 6GB rodando ATM10 (~500 mods)

Protocolo baseado na skill `minecraft-modpack-performance`.
Regra de ouro: **uma variável por teste; todo ganho com medição antes/depois.**

## Alvo de sucesso

- Sessão de 30 min de jogo normal: sem stutter (>200 ms), sem OOM, sem crash
- FPS estável 30–60 (não é meta de 144; máquina de 6 GB não dá)
- RAM sem colar no `Xmx`; pausas de GC < 300 ms

## Fase 1 — Inventário (coletar, não adivinhar)

```bash
# hardware
lscpu | grep -E 'Model name|^CPU\(s\)|Thread'
free -h
lspci | grep -Ei 'vga|3d|display'

# java realmente usado pelo launcher
"$JAVA" -version

# instância (PrismLauncher como exemplo)
grep -E '^(JavaPath|MaxMemAlloc|MinMemAlloc|JvmArgs)' \
  ~/.local/share/PrismLauncher/instances/<atm10>/instance.cfg

# mods e opções
ls <instância>/minecraft/mods/*.jar | wc -l
grep -E '^(renderDistance|simulationDistance|graphicsMode|particles|maxFps|mipmapLevels)' \
  <instância>/minecraft/options.txt
```

- [ ] Duplicatas de mods (`scripts/find_duplicate_mods.py` da skill)
- [ ] Java correto (1.21.x → Java 21, Temurin/Zulu/Liberica)

## Fase 2 — Baseline (antes de mexer em qualquer coisa)

- [ ] Perfil 6GB: `-Xmx4G` (teto realista; 6 GB de máquina = deixar 2 GB pro SO/iGPU)
- [ ] Flags G1 (Aikar) da skill — **sem** `Xms=Xmx` em máquina de pouca RAM
- [ ] Sessão de 10 min num roteiro fixo (spawn → explorar → base com máquinas)
- [ ] F3: FPS, memória, chunk updates (anotar por etapa do roteiro)
- [ ] `/spark profiler start --timeout 120` durante o roteiro
- [ ] Conferir `logs/gc.log`: pausas > 300 ms? heap colada no máximo?
- [ ] Conferir `logs/latest.log` / `debug.log`: OOM, Watchdog, "Can't keep up"

**Resultado esperado:** um único gargalo dominante identificado (GC, chunk,
entidade, GPU, disco). Esse número define a primeira feature do mod.

## Fase 3 — Levers, em ordem de impacto (um por teste)

1. Resolução 1080p → 720p (maior ganho único em iGPU)
2. JVM: Temurin + flags G1 (se ainda não estiver)
3. Heap: 4G teto; se swap, 3.5G
4. Simulation distance 5 → 4
5. Render distance 5–6, cap de FPS no refresh do monitor
6. Partículas: minimal
7. Duplicatas/quarentena de mods suspeitos

## Fase 4 — Verificação e registro

- [ ] Repetir o mesmo roteiro da Fase 2 após cada mudança
- [ ] Anotar antes/depois de cada lever na tabela abaixo
- [ ] O que sobrar como "não resolvível por config" vira feature do mod

| # | Mudança | FPS antes | FPS depois | Pausa GC máx antes | depois | Observação |
|---|---------|-----------|------------|--------------------|--------|------------|
| 1 |         |           |            |                    |        |            |
| 2 |         |           |            |                    |        |            |

## Rollback

`instance.cfg.bak`, `options.txt.bak`, `mods_disabled/<data>/` — restaurar é
sempre permitido e mais rápido que debugar "otimização" ruim.
