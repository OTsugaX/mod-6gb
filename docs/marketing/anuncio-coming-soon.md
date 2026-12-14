# 🧹 THE JANITOR — *It cleans what you can't see.*

**Em breve** no Modrinth e no CurseForge · NeoForge 1.21.1 (Java 21) · v0.5 · open source (MIT)

---

## O problema que ninguém resolveu

Você conhece o filme: 500+ mods, PC comum, e o jogo funciona — até você
ligar uma base, entrar numa floresta ou dar de cara com cinco mobs. Os mods
de renderização aceleram o desenho. Nenhum deles **observa o jogo em tempo
real e decide o que cortar**. O The Janitor faz exatamente isso.

## O que ele é

Um **otimizador ao vivo** para máquinas reais (2 a 4 núcleos, 4 a 8 GB de
RAM, GPU integrada). A cada segundo ele mede frame time, tick do servidor e
pressão de memória — e ajusta o jogo conforme o que você está vendo:

- **Raio de varredura dinâmico** — entidades que ninguém está olhando param
  de ser renderizadas; o raio encolhe quando o frame aperta e cresce quando
  folga, sem piscadas
- **Governador de memória** — lê o heap *e* as pausas de coleta de lixo;
  quando a RAM aperta, reduz a distância de render antes do engasgo, e
  devolve quando folga
- **Orçamento de partículas** — acima do limite, as novas são descartadas
  (com contador honesto), as que já existem continuam
- **Perfis de um clique** — leve, médio, pesado e **auto** (escolhe pela RAM
  da sua máquina)
- **Núcleo de matemática em Rust** — os cálculos quentes rodam em lote, uma
  chamada por frame. Não carregou? Um gêmeo em Java assume e nada quebra

## Composição, não competição

O The Janitor **não substitui** Sodium/Embeddium, ModernFix ou FerriteCore —
ele foi feito para trabalhar **em cima deles**, governando o que os
otimizadores estáticos não veem: o momento a momento da sua sessão.

## Números do nosso banco de testes

Hardware: Intel i5-6300U (4 threads), 8 GB de RAM, Intel HD 520 (integrada),
modpack de ~330 mods (NeoForge 1.21.1), sessões de 30 min:

- Combate contra 10 mobs: quedas a **24 fps** → **63–78 fps estáveis**
- Heap do servidor: picos de 90% → 47% em sessão equivalente
- Tick do servidor: 2–3 ms de 50 ms de orçamento

*(medições próprias com profiler e log de GC; hardware e método documentados
no repositório)*

## O que ele NÃO faz

- ❌ Não substitui Sodium/Embeddium — compõe com eles
- ❌ Não cria RAM — nenhuma otimização cria; o Janitor gerencia a que existe
- ❌ Não é milagre para 2 GB de RAM — o foco é 4 a 8 GB
- ❌ Não mexe nas suas máquinas e farms — as features de tick dormem só com
  validação por modo sombra (o mod prova por uma hora que não mudou nada
  antes de otimizar de verdade) e são opt-in

## Perguntas que você já está pensando

**"Rust dentro de um mod Java? Sério?"**
Sério — e é o mesmo padrão do próprio Minecraft (LWJGL é código nativo via
JNI). O Rust acelera a matemática pesada; o resto é Java. Se a biblioteca
nativa não carregar no seu sistema, o fallback Java entrega as mesmas
funções. Nada quebra.

**"Outro mod de FPS?"**
Não. Sodium acelera o desenho. O Janitor **governa o jogo**: mede, decide e
corta o que não precisa existir na sua tela agora.

**"Funciona no meu sistema operacional?"**
A v0.5 traz o acelerador nativo para Linux; em outros sistemas o mod roda
com o núcleo Java (mesmos recursos, sem o turbo). Suporte nativo
multiplataforma está no roadmap.

**"E se der erro?"**
Todo gancho tem kill-switch e circuit breaker: após falhas repetidas a
feature se desliga sozinha na sessão e o jogo segue como vanilla.

## 🧹 Em breve

Sem data prometida — quando as provas fecharem. Siga o repositório para ver
o código, os benchmarks e cada decisão documentada.

*The Janitor. Seu modpack pesado, sem engasgo — ou com o mínimo de feiura
possível.*
