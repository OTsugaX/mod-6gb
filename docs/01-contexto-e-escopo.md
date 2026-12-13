# Contexto e escopo

Data: 2026-12-13 · Status: rascunho inicial (pré-análise do mod do amigo)

## Decisão 1 — Não reescrever o renderizador

**Contexto:** a ideia original era "um mod tipo o Sodium, com opções que
realmente melhorassem o FPS".

**Decisão:** não clonar o Sodium. O Sodium (0.6+) já é multi-loader, suporta
NeoForge e roda em 1.21.1 — a base do ATM10. Reescrever o pipeline de
renderização é anos de engenharia para duplicar o que o usuário já instala de
graça.

**Consequência:** o projeto nasce como camada de otimização/memória em cima do
Sodium (e dos amigos dele: EntityCulling, ImmediatelyFast, etc.), competindo
somente onde eles não atendem: o usuário de RAM baixa.

## Decisão 2 — O alvo é o gargalo de memória, não só FPS

**Contexto:** 6 GB de máquina deixa ~4 GB de heap pro jogo; ATM10 pede 8–12 GB
alocados. O sintoma dominante nesse cenário não é FPS baixo puro — é pausa de
GC, swap e OOM.

**Decisão:** metade do esforço vai para memória (perfis, escalonamento
dinâmico, higiene de caches), metade para os levers clássicos de FPS
(resolução, partículas, culling, sim distance).

**Consequência:** o sucesso se mede em "sessão de 30 min sem stutter nem
OOM", não em número de FPS no F3.

## Decisão 3 — Evidência antes de feature

**Contexto:** histórico do ecossistema: mods "otimizadores" com opções
placebo.

**Decisão:** nenhuma opção entra no mod sem medição antes/depois no protocolo
de `docs/03-plano-diagnostico-6gb.md`. O painel do mod deve mostrar ao usuário
o gargalo real em vez de vender falsa sensação de controle.

## Em aberto (aguardando o projeto do amigo)

- [ ] O que o mod do amigo já resolve (para não duplicar)
- [ ] Loader e versão alvo final: NeoForge 1.21.1 (ATM10 hoje) vs 26.x atual
- [ ] Contribuir com o projeto dele, construir em cima, ou fazer o nosso
      complementar
