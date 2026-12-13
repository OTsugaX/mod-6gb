# Plano: controle de memória ao vivo

Objetivo: quando a RAM aperta, reduzir a distância de render e a carga de chunks. Quando a RAM
folga, voltar devagar ao valor normal. Mostrar tudo em um comando.

## 1. Como medir a pressão

- Ler o heap do Java: `usado = totalMemory - freeMemory`, `maximo = maxMemory`.
- Pressão = usado / máximo. É a mesma métrica que o Java usa para decidir quando coletar lixo.
- Amostra 1 vez por segundo, no tick do servidor e no frame do cliente.
- Nível com histerese (para não ficar subindo e descendo):
  - `CALM` abaixo de `memoryHigh - 0.05`
  - `MEDIUM` entre esse valor e `memoryHigh`
  - `HIGH` de `memoryHigh` até `memoryCritical`
  - `CRITICAL` a partir de `memoryCritical`
- Contar quedas grandes do heap (mais de 8% do máximo entre duas amostras). Cada queda é uma
  coleta de lixo. Muitas coletas com heap cheio = memória apertada de verdade.

## 2. O que mudar

- Um único alvo de distância de render, em chunks.
- `base` = valor do usuário no início (config ou o valor atual do jogo).
- Ações por nível:
  - `CALM`: +1 chunk a cada 3 s, até `base`.
  - `MEDIUM`: segura o valor.
  - `HIGH`: -1 chunk por segundo.
  - `CRITICAL`: cai direto para `minViewDistance`.
- Limites: `minViewDistance` (padrão 6) e `base`, nunca acima de 32.

## 3. Onde aplicar

- Servidor (single player e dedicado): `server.getPlayerList().setViewDistance(alvo)`. Isso muda a
  distância de chunks do servidor e envia o novo raio aos clientes.
- Cliente: `options.renderDistance().set(alvo)` e `levelRenderer.allChanged()`. Isso descarrega
  chunks do lado do cliente, que é onde o maior bloco de memória gráfica fica.

## 4. Controle e segurança

- O controle é ligado por padrão e separado do culling (`/rustboost on|off` não mexe nele).
- `/rustboost memory off` devolve a distância `base` na hora.
- Sempre aplicar só valores entre `min` e `base`. Nunca subir acima do que o usuário tinha.
- Se o heap não tiver leitura válida, não mexer em nada.

## 5. Comando

- `/rustboost memory` mostra: usado, reservado e máximo em MB, pressão %, nível, controle on/off,
  distância base -> alvo (mínimo), quedas de heap e há quanto tempo mudou.
- `/rustboost memory on|off` liga e desliga o controle.
- `/rustboost stats` passa a mostrar a linha de memória também.

## 6. Config

`config/rustboost.properties` ganha:

```
memoryControl=true
minViewDistance=6
memoryHigh=0.82
memoryCritical=0.90
```

## 7. Limites honestos

- Isso não cria RAM. Ele reduz o *uso*: menos chunks carregados e menos dados de render.
- Em 8 GB com 600 mods, o ganho depende do que domina a memória. Se forem texturas e modelos de
  mods, o ganho é pequeno. Se forem chunks carregados, o ganho é grande.
- Reduzir a distância derruba o FPS de longe, não o contrário. A troca é: menos memória, menos
  visão, menos travadas por coleta de lixo.
