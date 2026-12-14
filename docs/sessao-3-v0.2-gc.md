# Sessão 3 — v0.2.0 "The Janitor" (protocolo de teste GC)

Data prevista: 2025-12-15 · Servidor: Codespace 4 vCPU / 15 GB (ATM10SKY 2.5.0 + rustboost-0.2.0)
Cliente: mesmo PC 8 GB, `rustboost-0.2.0.jar` na Prism (0.1.0 removido) · Mundo novo

## O que a v0.2.0 trouxe

1. **GcPauseMonitor** — governador de memória agora reage a *pausas de GC*
   (duty-cycle ms/s + pior pausa individual de Old/Full), não só a % de heap
2. Kernel nativo `frustumMask` wired (paridade Rust↔Java provada no smoke)
3. Sombras/nametags de entidades culled já suprimidas (verificado: mesmo
   caminho do `shouldRender` — nenhum código novo necessário)
4. Rebrand: displayName **The Janitor**, logo 128px, descrição de marketing
5. Fix herdado: `Tuning.statusLine` (%d para long)

## Critério de aceite (a régua de amanhã)

| Métrica | Sessão 1 (antes de tudo) | Sessão 2 (v0.1) | Sessão 3 alvo |
|---|---|---|---|
| Pausa GC máx (30 min) | 475 ms | 324 ms | **≤ 300 ms, 0 acima** |
| FPS em combate (10 mobs) | queda a 24 | 63–78 estáveis | **≥ 63 sem regressão** |
| FPS geral | ~60 | 110–140 c/ perfil | sem regressão |
| Oscilação de view distance | — | — | < 6 mudanças/hora (anti-oscilação) |
| ms/tick | n/d | 2.1–3.0 | ≤ 5 |

## Roteiro (igual às sessões 1 e 2)

1. Reabrir o modpack (The Janitor 0.2.0 carrega — conferir em Mods)
2. Entrar em `cheerleader-brit.tun.ply.gg` → mundo NOVO
3. Explorar (spawn → ~4100 blocos como antes), quebrar, craftar, construir
4. Combate: 10 zumbis sumonados (RCON) + luta com escudo → F3: FPS
5. `/rustboost memory` → anotar `gcRate=` e `gcMax=` ao longo da sessão
6. Ao sair: coletar `gc.log` do servidor (mesmo parser das sessões 1-2)

## Observações de coleta

- `rustboost status`/`memory` agora mostram gcRate/gcMax (v0.2)
- O GcPauseMonitor só sinaliza com dados reais de GC — nos primeiros segundos
  de sessão os campos ficam em 0 (guard de zero-dados, comportamento v0.1)
- Comparação direta com sessão 2: mesmo mundo-skyblock recém-gerado,
  mesmo número de zumbis, mesma máquina — única variável é a versão do mod
