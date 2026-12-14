# Sessão 2 — COM RustBoost 0.1.0 (fix status)

Data: 2026-12-14 · Servidor: Codespace 4 vCPU / 15 GB (ATM10SKY 2.5.0, 325 mods + rustboost)
Cliente: mesmo PC da sessão 1, com rustboost-0.1.0.jar (md5 829ecd10) na Prism
Mundo: NOVO (início idêntico à sessão 1) · Jogador: OPsyrnnO (com OP)

## Números do cliente (informados pelo usuário)

| Momento | Sessão 1 (antes) | Sessão 2 (depois) |
|---|---|---|
| Geral com `perfil leve` | ~60 fps (limite 40→160) | **110–140 fps** 🚀 |
| Combate com mob | queda a **24 fps** | a medir |

## Servidor ao vivo (via RCON)

- rustboost status: enabled, tier=0, native=yes, raio=96
- memory: pressão 46% CALM (sessão 1 chegou a 9/10 GB com engasgos de 475 ms)

## Correções aplicadas nesta sessão

- FIX: Tuning.statusLine `%.0f` → `%d` (perSecond retorna long) — crash no comando status
- EuphoriaPatcher em quarentena (client-only no server pack)
- playit daemon com supervisor loop (morria silenciosamente)
- pkill -f suicida: usar padrão [b]racket em comandos remotos

## Resultado final da sessão 2

| Métrica | Antes | Depois | Delta |
|---|---|---|---|
| FPS em combate (10 zumbis, escudo, savanna_plateau) | 24 | **63–78 estáveis** | ~2.6× |
| FPS geral c/ perfil leve | ~60 | 110–140 | 🚀 |
| ms/tick servidor | n/d | 2.1–3.0 | 🟢 |
| Heap servidor | 9/10 GB (90%) | 3.7/10 GB (36%) CALM | 🟢 |
| Pausa GC máx | 475 ms | 324 ms | ⚠️ ainda >300 (alvo v0.2) |

## Notas honestas

- Ganho do cliente inclui efeito do `perfil leve` (render 5, partículas mín);
  teste cirúrgico do culling puro: `/rustboost off` → brigar → comparar
- MemoryGovernor não foi estressado (pressão máx 47%, nunca chegou ao limiar 82%)
- Pausas de 324 ms persistem → confirma o item 1 da v0.2: governor orientado a
  pausas de GC (G1 Young com alta alocação), não só a % de heap

