# Sessão 1 — BASELINE (sem RustBoost)

Data: 2026-12-14 · Servidor: Codespace 4 vCPU / 15 GB (ATM10SKY 2.5.0, 325 mods)
Cliente: PC 8 GB do usuário (HD 520 iGPU, Java 21, Prism)

## Números do cliente (informados pelo usuário)

| Momento | FPS |
|---|---|
| Ao entrar no mundo (primeiro spawn) | 40 — **limitado pelo pack (maxFps=40)**, não é o real |
| Usuário aumentou o limite para 160 | a coletar |
| Lutando com mob (FPS base 60) | **24 (pico de queda)** — oscilação em combate |

## Números do servidor (coletados)

- Boot limpo: Done em 8.3s (após cache de kubejs/mundo; primeiro boot ~20 min com crash-loop de EuphoriaPatcher — mod de cliente que veio no server pack)
- Profiler spark: iniciado 01:58, janela 10 min
- Heap: -Xmx10G, flags G1, gc.log em logs/gc.log
- Join do jogador: 01:58:11 (OPsyrnnO), loading terrain longo no first join (mundo novo)

## Observações

- FPS 40 no entrar é o pior-caso imediato (world gen + sincronização); coletar
  FPS em: andando, minerando, na base com máquinas — antes de sair da sessão
- Faltam números do usuário antes de encerrar a sessão 1

## Consertos durante a sessão

- EuphoriaPatcher → mods_disabled (client-only no server pack)
- playit daemon morreu 01:40 (sem OOM claro) → religado com supervisor loop no tmux
- pkill -f casando com o próprio comando remoto: usar truque [b]racket
