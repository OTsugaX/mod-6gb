# BRIEFING COMPLETO — THE JANITOR (para o site)
*Documento de referência: tudo que o projeto é, tem e será. Cada seção pode virar uma seção do site. Fatos verificáveis marcados; planos marcados como planos.*

---

## 1. O QUE É (resumo para o topo do site)

O The Janitor é um **otimizador ao vivo** para modpacks pesados de Minecraft
(NeoForge 1.21.1, Java 21). Ele mede frame time, tick do servidor e pressão
de memória a cada segundo — e ajusta o jogo conforme o que o jogador está
vendo: corta entidades fora de vista, partículas em excesso e chunks
desnecessários; devolve tudo quando o jogo folga.

**Para quem:** jogadores com PCs de 2 a 4 núcleos, 4 a 8 GB de RAM e GPU
integrada que querem rodar modpacks pesados (500+ mods).

**Taglines oficiais:**
- EN: *It cleans what you can't see.*
- PT: *Otimize. Jogue. Sem travar.*
- Encerramento: *Porque cada FPS importa.*

---

## 2. ARQUITETURA (para a seção técnica)

**Linguagens:** Java 21 (mod) + Rust (núcleo nativo via JNI, cdylib).
Fallback Java completo para cada kernel nativo — sem a biblioteca, o mod
funciona igual (sem o turbo).

**Camadas:**

1. **Kernels Rust** (`librustboost.so`): cálculos quentes em lote, uma
   chamada JNI por frame — `distMask` (distância + frustum em bitmask),
   `nearestK` (k vizinhos mais próximos), `governor` (ajuste adaptativo de
   raio). Contadores `nativeCalls`/`javaCalls` provam qual caminho executou.

2. **Governors (Java)** — os termostatos:
   - `ClientGovernor`: mede frame time por evento de render (1 Hz), aplica
     perfis e a distância acordada pelos governors
   - `ServerGovernor`: mede o tick do servidor
   - `MemoryGovernor`: lê o heap 1×/s; pressão ≥82% reduz a distância de
     render 1 chunk/s; ≥90% cai direto ao mínimo; abaixo de 77% devolve
     (1 chunk a cada 3s, até o valor original)
   - **`GcPauseMonitor` (v0.2)**: além da % de heap, lê as pausas reais de GC
     (`GarbageCollectorMXBean`): duty-cycle ms/s + pior janela de Old/Full;
     nível CRITICAL decai após 15s sem evidência (nunca cola o jogo no mínimo)

3. **Mixins (cliente)**: `EntityRenderDispatcher#shouldRender` — cancela o
   render de entidades fora do raio vivo; sombras e nametags seguem o mesmo
   gate. Nunca corta: o jogador local, entidades nomeadas visíveis,
   brilhantes (Glowing) e veículos/passageiros.

4. **Telemetria (v0.2.2)**: CSV por segundo de jogo (`logs/telemetry-*.csv`):
   timestamp, fps, frame ms, tick ms, raio, entidades limpas, heap %,
   gcRate, gcMax. Medição sem interação humana.

**Segurança embutida:** todo gancho tem flag de config, kill-switch e
circuit breaker (após falhas repetidas a feature se desliga sozinha na
sessão e o jogo segue como vanilla). Config em `config/rustboost.properties`.

---

## 3. RECURSOS ATUAIS (v0.2.2) — lista completa

| Recurso | O que faz |
|---|---|
| **Raio de varredura dinâmico** | Entidades que ninguém está olhando param de ser renderizadas; raio começa em 96 blocos, encolhe até 24 quando o frame aperta e cresce até 160 quando folga (passo máximo 6 blocos por ajuste, sem alternância) |
| **Governador de memória GC-aware** | Lê o heap E as pausas de coleta de lixo; reduz a distância de render antes do engasgo e devolve quando folga, com histerese |
| **Governador de FPS** | Abaixo de 70% do alvo por 3s: -1 chunk de render. Acima de 95% por 8s: +1 chunk, até o valor base |
| **Orçamento de partículas** | Acima de 4000/s, as novas são descartadas (contador honesto de descartadas); fogos e efeitos sempre visíveis não são cortados |
| **Perfis de um clique** | `leve` (5 chunks, mínimos, 60 fps) · `medio` (8 chunks, 75 fps) · `pesado` (12 chunks, 120 fps) · `auto` (escolhe pela RAM: <3,5 GB leve; <6,5 GB médio) |
| **Painel de chat** | Dashboard com barras proporcionais e semáforos: seções Cliente, Mundo e Memória |
| **Telemetria CSV** | Uma linha por segundo: fps, frame, tick, raio, limpas, heap, GC |
| **Núcleo Rust** | 4 kernels nativos com gêmeo Java de fallback e contadores de chamadas |
| **Detecção de conflitos** | Detecta Sodium, Embeddium, ModernFix, FerriteCore, Lithium e ajusta o comportamento (compatível com todos) |

**Comandos:** `/rustboost` (painel) · `status` · `stats` · `memory on|off` ·
`perfil leve|medio|pesado|auto` · `particulas on|off` · `target <fps>` ·
`measure <segundos>` (A/B: o número é seu, não é promessa nossa) ·
`motor` (lista mods de render instalados) · `on|off` · `reset` · `reload`

**Compatibilidade:** compõe com Sodium/Embeddium, ModernFix, FerriteCore,
Lithium, EntityCulling — não substitui nenhum, trabalha em cima deles.

---

## 4. NÚMEROS DO BANCO DE TESTES (verificáveis)

**Setup:** modpack de teste oficial **Infinity Legacy II — Single Player**
(tecnologia, RPG e exploração) · máquina de 8 GB com **6 GB alocados ao
jogo** · GPU integrada · sessões de 30 min · roteiro fixo (spawn → explorar
longe → base com máquinas → combate forçado com 10 mobs) · 3 medições por
lado, sempre sem o mod primeiro · instrumentos: profiler spark, `-Xlog:gc*`
e a telemetria do próprio mod.

| Métrica | Sem o mod | Com o mod |
|---|---|---|
| FPS em combate (10 mobs) | 24 (oscilando) | **63–78 estáveis** |
| Heap do servidor | 90% de pressão | **36–47% (CALMA)** |
| Pior pausa de GC | 475 ms | **324 ms** (alvo v0.3: ≤300) |
| Tick do servidor | — | **2–3 ms de 50 ms** |

*Resultados variam conforme hardware, modpack e cenário. Método, dados e
capturas F3 originais documentados no repositório.*

**Provas ao vivo:** F3 real do jogador em combate — 25 fps sem o mod vs
63 fps (e 78 no pico) com o mod, mesmo mundo, mesmos 10 mobs.

---

## 5. ROADMAP COMPLETO (o que existe, o que vem)

**v0.2.1 — O núcleo vivo** (atual, no banco de testes)
- Culling dinâmico por frame time
- Governador de memória GC-aware
- Orçamento de partículas
- Perfis leve/médio/pesado/auto
- Painel de chat com barras
- Telemetria CSV

**v0.2.2 — Painel + telemetria** (em andamento)
- Painel de chat com barras proporcionais (design do dono)
- Telemetria automática (sem F3 manual)
- Bench A/B com bot player

**v0.3 — Máquinas que dormem**
- **Sono de block entities com sondagem de pureza**: o mod aprende em jogo
  quais máquinas estão estáveis e pula seus ticks com backoff exponencial
  (2, 4, 8 ticks...), acordando por eventos (setChanged, vizinhança,
  interação do jogador, mudança de chunk)
- **Modo sombra obrigatório**: a feature roda 1h calculando o que teria
  feito sem fazer nada; sem divergência por 72.000 ticks, ela vira padrão
- Canário a cada 200 ticks; denylist fixa (hopper, spawner, beacon,
  sculk...) + regex configurável
- **Pressão do S.O.**: /proc/pressure (PSI cpu/memory/io), /proc/meminfo,
  throttling térmico, prioridade de threads (nice em JIT/GC), CPU híbrida
  (P-cores/E-cores)
- **Caça à memória fria**: medição com jcmd/histograma primeiro, alvos só
  com redução medida

**v0.4 — Feio rápido**
- Opacificação por distância: folhas/vidro/translúcidos viram sólidos
  longe do jogador (corta vértices e overdraw), com backend vanilla e
  backend Sodium/Embeddium
- Flow field compartilhado em Rust: 6+ mobs perseguindo o mesmo alvo
  descem o gradiente de um mapa de distâncias (um Dijkstra para todos,
  em vez de um A* por mob)
- Acelerador nativo Windows/macOS (build multiplataforma)

**v0.5 — Lançamento público 🚀**
- Publicação no Modrinth e CurseForge
- Repositório público com documentação completa
- Benchmarks públicos por versão

**v0.6 — Modpack grande**
- Aviso de conflito entre mods de desempenho
- Proteção de mod da poda (allowlist)
- Servidor ganha a parte de memória

**v0.7 — Se adapta ao lugar**
- Nether e End mais leves
- Mobs longe gastam menos CPU
- Tabela pública de FPS por versão

**v0.8 — Quase pronto**
- 1h de jogo sem queda de FPS
- 25 modpacks com perfil pronto
- Manual completo e comparativo público

**Além da 1.0 (visão de longo prazo):**
- Todos os famosos, em um só: absorver os papéis dos mods de otimização
  em núcleos nativos próprios — cada função só substitui a original depois
  de provar que empata ou vence
- Agente otimizador ao vivo: um agente que lê a telemetria da sessão e
  ajusta perfis/thresholds/kernels em tempo real
- 60% do modpack em Rust: mover os caminhos quentes (hash de NBT,
  pathfinding, luz, partículas, tick) para kernels nativos

---

## 6. FAQ COMPLETO (pronto para copiar)

**"Outro mod de FPS?"** — Sodium e Embeddium aceleram o desenho. O Janitor
governa o jogo: mede, decide e corta o que não precisa existir na sua tela
agora. Juntos, cada um cuida do seu turno.

**"Rust dentro de um mod Java? Sério?"** — Sério: o próprio Minecraft roda
sobre código nativo (LWJGL é JNI). O Rust acelera a matemática pesada; o
resto é Java. Sem a biblioteca nativa, o fallback Java entrega as mesmas
funções. Nada quebra.

**"Funciona no meu sistema operacional?"** — A v0.5 traz o acelerador
nativo para Linux; em outros sistemas o mod roda com o núcleo Java (mesmos
recursos, sem o turbo). Multiplataforma está no roadmap.

**"Vai quebrar minhas máquinas e farms?"** — As features de tick dormem só
com validação por modo sombra: o mod prova por uma hora de jogo que não
mudou nada antes de otimizar de verdade. E são opt-in na config.

**"Preciso configurar alguma coisa antes de jogar?"** — Não. Na primeira
vez, o The Janitor olha a sua RAM, os seus núcleos e a sua placa, e escolhe
sozinho entre leve, médio e pesado. Se quiser mexer, um comando troca tudo
de uma vez — e ele lembra da sua escolha no próximo login.

**"Meus shaders e pacotes de textura continuam funcionando?"** — Continuam.
O mod não toca textura, não desliga shader e não mexe na sua pasta de
recursos. Ele só decide quando o mundo deve ser desenhado por vez. Se a sua
placa for o limite, o ganho é menor — e o mod avisa.

**"O que é o tal 'modo sombra'?"** — O portão de segurança das features
mais delicadas: antes de uma otimização de tick virar padrão, ela roda em
modo sombra — calcula o que teria feito, sem fazer nada, e compara. Uma
hora de jogo real em modpacks pesados sem divergência é o critério para ela
sair da sombra.

**"Como eu sei que está funcionando de verdade?"** — Com o comando
`/rustboost measure`: roda 30 segundos e mostra o FPS médio, o pior quadro
e quantas entidades foram puladas por segundo. Rode uma vez ligado e uma
vez desligado: o número é seu, não é promessa nossa.

**"E se eu tiver um modpack pesado?"** — O The Janitor foi testado no
Infinity Legacy II — Single Player, um modpack grande com tecnologia, RPG
e exploração. Ele funciona com modpacks pesados — mas sempre avisa se algo
estiver brigando na sua configuração.

**"E se der erro?"** — Todo gancho tem kill-switch e circuit breaker: após
falhas repetidas, a feature se desliga sozinha na sessão e o jogo segue
como vanilla.

**"Cria RAM do nada?"** — Nenhuma otimização cria RAM. O Janitor gerencia a
que existe: menos chunks carregados, menos entidades desenhadas, menos
partículas — nos momentos em que você não está olhando.

---

## 7. CREDENCIAIS DO PROJETO (para a seção "quem faz")

- **~90% do código criado por um humano**: o autor desenhou a arquitetura,
  escreveu os kernels Rust, os governors e o roadmap. Um agente de IA atua
  como bancada de implementação (implementa o planejado, mede, corrige e
  revisa), sempre sob direção humana e com benchmark antes/depois.
- **Design gerado por IA** sob direção do time, seguindo a identidade
  aprovada pelo autor.
- **O compromisso:** o humano manda, a IA ajuda e o benchmark decide. Cada
  feature prova seu valor — ou volta para a bancada.
- Licença MIT · open source · NeoForge 1.21.1 · feito para o PC que você
  tem, não o que os influencers têm.

---

## 8. FRASES PRONTAS (quotes e um-liners)

- *It cleans what you can't see.*
- *Otimize. Jogue. Sem travar.*
- *Porque cada FPS importa.*
- *"Mais FPS, menos engasgos, e uma experiência melhor em qualquer máquina!"*
- *Rodar feio é aceitável. Travando, não.*
- *Sem número, não entra.*
- *Um mod que prova que pode otimizar — e só então age.*

---

## 9. REGRAS PARA O SITE (integridade)

- Números do bench apenas com o setup citado (seção 4) — sem generalizar
- Planos marcados como planos (v0.3+ não é lançado)
- Não prometer data de lançamento: "em breve, quando as provas fecharem"
- Não citar URLs de Modrinth/CurseForge antes da publicação real
- Modpack de teste: Infinity Legacy II — Single Player (oficial)
