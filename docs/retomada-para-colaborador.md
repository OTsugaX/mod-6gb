# Retomada do projeto — resposta às perguntas do colaborador

*Documento gerado a partir do estado real do repositório e da VM de bench
(14/12/2026). Verificável: cada afirmação tem o comando ou o caminho.*

---

## 1. Branch e commit do último .jar testado

- **Branch:** `master`
- **HEAD no momento desta resposta:** `64b6ae8` (reestruturação: fonte na raiz)
- O jar testado (`rustboost-0.2.2.jar`) foi gerado da árvore cujo conteúdo é
  **idêntico ao `master` atual** — a única diferença histórica era o
  `Cargo.lock`, agora versionado (`8f298f8` → `64b6ae8` movem apenas
  arquivos, não conteúdo).
- Prova: `git clone https://github.com/OTsugaX/mod-6gb && ./gradlew build`
  → `build/libs/rustboost-0.2.2.jar` (executado em clone fresco hoje).

## 2. Mudanças só na máquina de alguém?

**Nenhuma.** Verificado por hash de conteúdo (md5 de todos os arquivos de
`src/` e `native/`, independente de caminho): local e VM de bench eram
idênticos, exceto `native/rustboost/Cargo.lock` — **que agora está
versionado no repo** (exigência do guia do autor, §5). Tudo que existia na
VM de bench está no `master`.

## 3. Comandos de compilação

```bash
# Java 21 + Rust estável no PATH
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$HOME/.cargo/bin:$PATH"

# Núcleo Rust (opcional fazer na mão: o build do Gradle já roda cargo build --release
# e empacota a .so em build/resources/main/natives/linux-x86_64/)
cd native/rustboost && cargo build --release && cd ../..

# Mod completo (Java + Rust + empacotamento da .so)
./gradlew build --no-daemon
# → build/libs/rustboost-0.2.2.jar
# pular o nativo: ./gradlew build -PskipNative (o mod roda com fallback Java)

# testes unitários dos kernels em Rust:
cd native/rustboost && cargo test
```

**Dependências:** JDK 21 (Temurin), Rust estável (rustup), Gradle via
wrapper (`./gradlew`). O primeiro build descompila o Minecraft (pede ~4-6 GB
livres).

## 4. Como verificamos que o .jar carregou o núcleo nativo

Quatro verificações independentes:

1. **Log de inicialização** (aparece uma vez no boot do jogo/servidor):
   ```
   [RustBoost] Native layer: rustboost-native 0.1.0 [linux-x86_64]
   ```
2. **Comando `/rustboost`** — painel mostra a linha de estado:
   `● LIGADO · Motor Rust: ATIVO` (quando a .so não carrega, mostra
   `MODO JAVA`)
3. **`/rustboost nearest 5`** — roda o kernel nativo sobre as entidades do
   mundo e reporta o caminho usado: `(native path)` vs `(java path)`
4. **Smoke test JNI** (compara Rust vs Java, bit a bit):
   ```bash
   javac -cp build/classes/java/main -d build/classes/smoke tools/JniSmokeTest.java
   java -cp build/classes/java/main:build/classes/smoke:build/resources/main \
     com.rustboost.nativebridge.JniSmokeTest
   # → PASS: native and java kernels agree
   ```

## 5. Último teste que passou (completo)

Executado hoje na VM de bench (todos verdes):

```
PASS: panel logic            (PanelCheck — barras e semáforos do painel)
PASS: memory governor logic  (MemoryGovernorCheck — histerese e níveis)
PASS: gc governor logic      (GcGovernorCheck — decaimento CRITICAL, tabelas de beans)
PASS: telemetry format       (TelemetryCheck — CSV)
PASS: fase 0 infra           (Fase0Check — PressureLevel + FeatureGuard, 14 checks)
PASS: native and java kernels agree (JniSmokeTest — paridade JNI)
```

**Atenção ao classpath dos checks Java:** os checks em `com.rustboost.opt`
tocam classes do jogo (via `RustBoost.LOGGER`) — rodar com as libraries do
servidor no classpath:
`CP=$(find <servidor>/libraries -name '*.jar' | tr '\n' ':')build/classes/java/main:build/classes/check`

## 6. O que está em andamento (retome aqui)

1. **F2 — pressão do S.O.** (`src/main/java/com/rustboost/opt/OsPressure.java`):
   parser de PSI + meminfo implementado e testado
   (`tools/OsPressureCheck.java` — os testes existem; a execução formal e a
   integração com `PressureLevel`/governors são o próximo passo)
2. **F1a — sono de block entities:** spec completo no doc do autor
   (`docs/pacote-outra-ia.md`, seção F1a); código não iniciado. Requer
   confirmar assinaturas nos fontes (mixin em
   `LevelChunk$BoundTickingBlockEntity#tick` — usar MCP de fontes ou
   `genSources`)
3. **Fase 0 pronta** (infra que F1a/F2 usam): `PressureLevel` (histerese
   2s/15s) + `FeatureGuard` (circuit breaker) — ver
   `tools/Fase0Check.java`

## 7. Divergências em relação ao CONTRIBUTING.md

1. **Layout do repositório mudou** (commit `64b6ae8`): o código-fonte está
   na **raiz** (`src/`, `native/`, `tools/`, `build.gradle`) — o
   CONTRIBUTING ainda não reflete o novo mapa (a tabela da seção 1 já
   bate, os caminhos de teste na seção 5 também)
2. **Seção 4.4 (servidor de bench via Codespace)**: infra do mantenedor —
   colaboradores podem usar qualquer máquina; a receita geral (server pack
   + flags + gc.log) vale
3. **Cargo.lock agora é versionado** (não estava quando o guia foi escrito
   — o guia pedia, o repo não tinha)

## 8. Estado do servidor de bench (para continuidade)

- Codespace `rustboost-test` (mantenedor) com dois servidores prontos:
  `~/atm10sky` (ATM10: To the Sky, 326 mods) e `~/atm10puro` (ATM10, 468
  mods) — ambos com o jar v0.2.2 em `mods/`, flags G1 + `-Xlog:gc*`, RCON
  na 25575 (script `~/rcon.py`), túnel playit → 25565
- Telemetria do client: `logs/telemetry-*.csv` (v0.2.2)
- Últimos resultados: ATM10SKY sessão 2 — combate 24 → 63-78 fps, GC
  475 → 324 ms; ATM10 puro — 103 fps parado, 20 fps (1% low 3) carregado
  (o pior caso que a v0.3 ataca)
