# The Janitor · guia de continuidade até a 1.0

Esta entrega parte da `master` em `7506b80`. O código fica na raiz. A versão declarada do mod ainda é **0.2.2**, para Minecraft Java 1.21.1, NeoForge 21.1.268 e Java 21. A equipe pode continuar a partir desta branch antes do merge ou da `master` depois dele.

## Abrir o projeto e verificar o ambiente

```bash
git clone --branch feat/painel-janitor https://github.com/OTsugaX/mod-6gb.git
cd mod-6gb
java -version
cargo --version
./gradlew -I tools/developer-checks.gradle build developerChecks
cargo test --locked --manifest-path native/rustboost/Cargo.toml
./gradlew runClient
```

Use um JDK 21 e Cargo no PATH. No Windows, invoque o wrapper com `gradlew.bat`. A primeira compilação baixa dependências. O JAR local fica em `build/libs/rustboost-0.2.2.jar`. O Gradle compila e empacota a biblioteca nativa da máquina atual. O check JNI exige essa biblioteca. O fallback Java permite executar o mod quando a biblioteca do sistema está indisponível.

O script de verificação executa separadamente os checks de orçamentos e perfis, painel, memória, GC, telemetria, infraestrutura de pressão, pressão do SO, sonda de fornalha, paridade JNI, permissões dos comandos, limites de culling e recarga da configuração. Um erro em qualquer processo faz a tarefa falhar. [Executor dos checks](../tools/developer-checks.gradle)

## O que a equipe recebe

| Componente | Comportamento atual e ponto de entrada |
|---|---|
| Painel local | No menu inicial, **Mods → The Janitor → Configuração**. Dentro do mundo, **/janitor**. As opções incluem FPS, distância adaptativa, partículas, heap, GC, pressão do SO, CSV e perfis. Selecionar um perfil pede confirmação e altera as opções de vídeo do Minecraft. Os limites temporários de renderização são calculados separadamente da preferência salva. [Tela](../src/main/java/com/rustboost/client/JanitorScreen.java) |
| Chat | **/rustboost** mostra o resumo com atalhos para memória, contadores e motor. Os comandos existentes continuam registrados no servidor. Consultas são públicas. Alterações de configuração e operações compartilhadas exigem permissão de operador de nível 2. [Comandos](../src/main/java/com/rustboost/command/RustBoostCommand.java) |
| Configuração | As opções do mod ficam em `config/rustboost.properties`. A gravação usa arquivo temporário, serializa escritores e tenta substituição atômica. **/rustboost reload** relê esse arquivo na instância que executou o comando. [Persistência](../src/main/java/com/rustboost/opt/TuningConfig.java) |
| F2 · pressão do SO | O controlador lê o PSI do Linux no ciclo de um segundo. CPU usa 40/60/80%, memória usa 5/15/30%. A entrada em cada faixa exige 2 s e a saída exige 15 s. Os níveis reduzem partículas, renderização e simulação integrada. O teto de renderização respeita o limite remoto, e a simulação integrada usa a distância configurada pelo jogador como base. Sodium/Embeddium desativam o teto de renderização da F2, C2ME desativa seu ajuste de simulação. [Controlador](../src/main/java/com/rustboost/opt/OsPressure.java) |
| F1a · observação | O mixin observa somente instâncias exatas da fornalha vanilla. A sonda usa intervalos crescentes e um canário a cada 200 ticks. Quando prevê que um tick poderia ser pulado, compara o NBT antes e depois da execução real. **/rustboost stats** mostra previsões e divergências. **/rustboost reset** também zera esses contadores. O estado é por ticker. A supressão efetiva de ticks segue pendente. [Mixin](../src/main/java/com/rustboost/mixin/FurnaceProbeMixin.java) · [Agenda](../src/main/java/com/rustboost/opt/SleepProbe.java) |
| Java/Rust | O JNI copia apenas o prefixo ativo dos buffers de posição e inicializa uma máscara de saída limpa. O teste de paridade cobre buffers reutilizados e bits antigos. [JNI](../native/rustboost/src/lib.rs) · [Smoke test](../tools/JniSmokeTest.java) |

![Painel no menu de mods antes de entrar no mundo](imagens/painel-janitor.png)

**Configuração inicial das funções experimentais.** `osPressureControl=false`, `osPressureShadow=false` e `furnaceShadow=false`. Para observar F2, escolha **Pressão do SO → Sombra**. Para aplicar seus ajustes, escolha **Ativa**. A sonda de fornalhas é independente, com intervalo máximo padrão de 16 ticks. Ajustar `maxSleepTicks=1` impede previsões de salto. Lithium e Radium desativam a sonda. O relatório NBT cobre o estado serializado da fornalha; efeitos em vizinhos, inventários externos e blocos do mundo precisam de verificações próprias.

## Próxima mudança recomendada · F1a

A referência de implementação é o resumo da etapa 2 do [roadmap](PROMPT-AVANCO-V1.0.md). O arquivo `pacote-outra-ia.md` registra uma versão anterior do código. O próximo PR pode começar pelos **GameTests**, mantendo a sonda observacional como referência.

1. Cobrir fornalha ociosa recebendo item no mesmo tick, transferência hopper → baú, descarregamento e recarga do chunk e equivalência com `maxSleepTicks=1`. O check atual testa a agenda em Java puro. Os GameTests ainda precisam exercitar o mundo real do jogo.
2. Implementar a seleção por custo, as exclusões por tipo e a invalidação por alteração de estado, vizinhança e interação. Preservar na thread do servidor toda leitura de bloco, inventário e mundo.
3. Acrescentar controle de 72.000 ticks de observação sem divergência e recomeço após divergência. Hoje os contadores são de sessão e não autorizam promoção automática. Garantir restauração imediata pelo kill-switch antes de introduzir o primeiro salto real.
4. Para cada tipo adicional de máquina, registrar quais entradas a acordam e quais efeitos o teste verifica. Começar com uma lista explícita de tipos aceitos.

## Sequência restante

| Marco | Entrega de engenharia que continua aberta |
|---|---|
| F6 e F3 | Identificar onde objetos frios ficam retidos antes de escolher o que pode ser liberado. Para iluminação, acompanhar a fila e integrar um orçamento com fallback e detecção de Starlight/ScalableLux. |
| v0.4 | Implementar opacificação distante com histerese e limite de reconstruções. Implementar campo de navegação compartilhado para grupos de seis ou mais mobs, com snapshots imutáveis e navegação vanilla de reserva. O fluxo manual de build nativo para Linux x64, Windows x64 e macOS ARM64 já está no repositório. [Workflow](../.github/workflows/native.yml) |
| v0.5 | Preparar versão, metadados, changelog, manual de instalação e distribuição. Conferir as páginas oficiais de Modrinth e CurseForge quando a equipe publicar a versão. |
| v0.6–v0.7 | Expor conflitos de mods ao jogador, permitir proteger conteúdo de outros mods, revisar controle de memória em servidor dedicado e definir comportamento para Nether, End e mobs distantes. |
| v0.8–v1.0 | Consolidar perfis para os 25 modpacks previstos, registrar compatibilidade por plataforma, fechar a documentação e verificar migração de configuração, fallback Java e recuperação por kill-switch antes de marcar a versão estável. |

## Verificação da entrega

No ambiente Linux x86_64, o cliente carregou o núcleo Rust e abriu a tela pela lista de mods antes de entrar em um mundo. O build, os doze checks Java e os oito testes Rust passaram. A captura acima registra a navegação no cliente. A execução em Windows e macOS, a interação com todos os controles em modpacks e os GameTests de mundo permanecem em aberto. O workflow multiplataforma é manual. [Regras do projeto](../AGENTS.md) · [Guia dos colaboradores](../CONTRIBUTING.md)
