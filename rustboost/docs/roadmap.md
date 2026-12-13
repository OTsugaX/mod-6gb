# Roadmap: PC fraco, modpack pesado, "feio mas jogável"

Meta: fazer um pack pesado abrir e rodar em PC fraco, aceitando perda de beleza.
Regra: cada etapa precisa de medição antes e depois (`/rustboost measure`).

## O que já existe (v0.1)

- Culling de entidades por raio vivo, com a matemática no Rust.
- Controle de memória ao vivo: reduz a distância de render quando o heap aperta.
- Medição: puladas/s, fps, ms/frame, ms/tick, com janela de N segundos.
- Fallback Java quando a biblioteca nativa não carrega.

## Estado

- [x] Perfis prontos: `/rustboost perfil leve|medio|pesado|auto`
- [x] Simulation distance ao vivo pelo perfil (cliente e servidor)
- [x] Distância de render guiada pelo FPS ao vivo, combinada com a memória
- [x] Limite de partículas por segundo
- [ ] Culling de sombra e nome longe, animações distantes
- [ ] Memória além da distância (mipmap, atlas, caches de modelo)
- [ ] Perfil automático na primeira execução e log de decisões
- [ ] Validação em hardware real

## Ordem sugerida

### 1. Perfis prontos ("leve", "médio", "pesado")

Um comando aplica um conjunto de opções do jogo de uma vez. É o maior ganho por linha de código:

- distância de render 4 a 6
- simulation distance baixa (menos entidades ativas)
- gráficos rápidos, nuvens desligadas, sombras e partículas no mínimo
- mipmap 0, VSync desligado, limite de fps definido

### 2. Simulation distance ao vivo

O `PlayerList` também controla a simulation distance. Menos chunks simulados = menos entidades
tickando = muito menos CPU. É a maior alavanca depois da distância de render.

### 3. Culling além de entidades

- nome e sombra de entidade longe
- partículas acima de um limite por segundo
- animações de bloco distantes
- opcional: entidades congeladas por distância (só visual, sem tick)

Cada item é um mixin novo. Cada um precisa de teste com o jogo aberto.

### 4. Memória além da distância

- reduzir mipmap e atlas de textura quando a pressão sobe
- soltar caches de modelo que não estão em uso
- limitar o número de chunks carregados por jogador

### 5. Robustez e ajuste automático

- perfil automático por RAM detectada na primeira execução
- nunca quebrar o jogo: qualquer falha volta ao estado anterior
- log único por sessão com as decisões do governador, para comparar A/B depois

### 6. Validação em hardware real

Sem isso, nada acima é garantia. Precisa de:

- nome do pack, versão, número de mods
- RAM total, CPU e GPU
- log da sessão e dois resultados de `/rustboost measure` (mod ligado e desligado)

## Expectativa honesta

- 8 GB, 600 mods: muito difícil. Mesmo com tudo no mínimo, o pack provavelmente não cabe.
- 8 GB, 150 a 250 mods, tudo feio: viável. É a faixa realista para PC fraco.
- 16 GB, 400 a 600 mods, feio: viável.
- 32 GB: o limite passa a ser CPU, e aí o culling e a simulation distance valem mais.

O mod não cria RAM nem CPU. Ele decide o que gastar.
