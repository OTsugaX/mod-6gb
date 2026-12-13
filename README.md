# Mod 6GB — Otimização para modpacks pesados em PCs fracos

**Missão:** permitir que um usuário com ~6 GB de RAM rode modpacks de ~500 mods
(escala ATM10) de forma **estável** — alvo realista: 30–60 FPS, sem engasgos de
GC, sem `OutOfMemoryError`. Rodar "um pouco feio" é aceitável; travar não é.

## Posicionamento

- **Não** é um clone do Sodium — o Sodium já suporta NeoForge e já existe no
  ecossistema. Este projeto é um **companheiro de otimização + memória** em
  cima dele.
- Diferencial: ninguém trata bem o usuário de **RAM baixa**. Foco em perfis de
  um clique, escalonamento dinâmico conforme heap/FPS, culling extra e higiene
  de memória.

## Pilares do produto (rascunho, sujeito à análise do mod do amigo)

1. **Perfis de um clique** — "Modo 6GB": render/sim distance, partículas,
   resolução, cap de FPS, mipmap — um conjunto validado, não chute.
2. **Escalonamento dinâmico** — FPS caindo ou heap subindo → reduz
   automaticamente partículas/chunks; volta quando há folga.
3. **Culling extra** — partículas distantes, drops fora de vista, entidades
   inativas.
4. **Higiene de memória** — dedupe de caches (NBT/strings), descarregamento
   agressivo do que não está em uso.
5. **Diagnóstico embutido** — painel mostrando o gargalo real: GC, chunks,
   entidades ou GPU.

## Regras do projeto

- **Evidência antes de tweak:** cada ganho precisa de medição antes/depois
  (spark, `gc.log`, F3). Nada de otimização placebo.
- **Mod não cria RAM.** Gerenciar o que existe é o único jogo.
- Uma variável por teste; rollback sempre disponível.

## Estrutura

```
docs/
  01-contexto-e-escopo.md      # decisões e porquês
  02-analise-mod-do-amigo.md   # avaliação do projeto de referência
  03-plano-diagnostico-6gb.md  # protocolo de medição no ATM10
```
