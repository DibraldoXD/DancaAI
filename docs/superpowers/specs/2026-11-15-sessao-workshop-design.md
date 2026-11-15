# Sessão de demonstração do workshop — desenho

**Data:** 15/11/2026 · **Ramo base:** `feature/execucao-movimentos-main`

## Intenção

Em 16/11/2026 o projeto é apresentado num workshop e pessoas da plateia vão
dançar com o celular na mão. A sessão que elas vão fazer é a sessão normal do
app: 5 minutos, metrônomo tocando, modo Desafio, e um resultado no fim com os
quatro módulos de análise.

Hoje isso não é possível por três razões. A tela de Treino mostra o aparato de
coleta de dataset — rótulo de captura, gravação de movimento, registro avulso,
captura contínua — e encerra abrindo um painel de coordenadas cruas. O modo
Desafio cobra uma lista fixa de 6 passos e termina em "Sequência concluída",
bem antes dos 5 minutos. E o cartão "Movimentos" do resultado mostra `—`:
acertos e erros do Desafio nunca saem do `MovementViewModel`.

O porquê não é a apresentação em si. É que as três correções já estavam no
roteiro do TCC (`CLAUDE.md`, "Prioridades atuais": **Modo coleta** e **Execução
de movimentos**). A demonstração é a ocasião para fazê-las, não o motivo.

## Objetivos

1. A tela de Treino, por padrão, mostra só o que o praticante usa.
2. O Desafio dura o quanto a sessão durar, sorteando passos entre as transições
   que o forró admite.
3. Um erro nunca trava a sessão.
4. O resultado da sessão traz os quatro módulos preenchidos, movimentos
   incluído, e grava isso no histórico.
5. O modo (Livre ou Desafio) é escolhido antes de começar, não no meio da dança.

## Não-objetivos

- Pontuação de 0 a 100. Segue bloqueada até a calibração com praticantes; o
  resultado continua mostrando medições brutas.
- Modelo embarcado de postura. Ombros encurvados continua sem retorno.
- Guia de enquadramento. É o item seguinte do roteiro e ajudaria aqui, mas é
  trabalho próprio e não cabe hoje.
- Metrônomo automático ao iniciar e vibração no beat.
- Lembrar o modo escolhido entre uma sessão e outra.

## Anti-objetivos

O que faria isso falhar mesmo compilando e rodando:

- **Uma build de palco.** Se a versão de amanhã for um desvio descartável, o
  trabalho é feito duas vezes e o roteiro do TCC não andou.
- **Alguém travada num passo com a plateia olhando.** É o modo de falha mais
  provável e o mais caro.
- **Qualquer linha enviada à planilha durante a demonstração**, ou qualquer
  código de participante visível na tela. Não é só ruído: é dado de coleta
  misturado com gente que não consentiu com coleta.
- **Histórico de sessões apagado** pela mudança no banco.

## Restrições

- **Prazo é amanhã.** Escopo fechado; nenhuma refatoração oportunista.
- **O APK tem que sair desta máquina.** `movement_classifier.tflite` está no
  `.gitignore` e vive no repositório privado de modelos. Compilado de outro
  clone, o módulo de passos abre em "Modelo de movimentos não instalado" — que é
  exatamente o que se quer mostrar.
- **Room sobe de 1 para 2 com `ALTER TABLE ADD COLUMN`.** Migração destrutiva
  está descartada: apagaria o histórico do aparelho.
- **Sem injeção de dependência** (decisão de projeto, `CLAUDE.md` §6).
- **Nenhuma API de MediaPipe/Compose presumida.** Conferir contra
  `gradle/libs.versions.toml` antes de usar.
- **A decisão de passo chega com atraso.** A janela do classificador é de 4,5 s
  com salto de 0,5 s (`MovementWindow.WINDOW_MS`/`HOP_MS`), então nenhum passo é
  julgado nos primeiros 4,5 s em que a pessoa aparece no quadro, e cada veredito
  descreve os últimos 4,5 s. O desenho abaixo depende disso.

## Abordagens

**A — Gerador novo, `ChallengeSequence` aposentado. (escolhida)**
Duas classes puras: `StepGrammar`, que é a tabela de transições e o sorteio, e
`ChallengeDirector`, que mantém o passo pedido, o passo em que a pessoa está e o
placar. Do `ChallengeSequence` atual é carregada a única ideia que continua
valendo — contar só quando o passo decidido *muda*, senão uma execução de 3 s
contaria como seis acertos. Troca: as 100 linhas de teste existentes são
reescritas, não aproveitadas.

**B — Aproveitar o `ChallengeSequence`.** Gramática por cima, alimentando a
classe com um passo por vez. Diff menor, mas `position`, `isComplete` e `steps`
deixam de descrever qualquer coisa numa sequência sem fim, e a tela passaria a
contornar três campos mortos. Pior: os testes atuais continuariam verdes sem
cobrir o comportamento novo.

**C — Modo apresentação paralelo.** Um sinalizador que esconde as pílulas e roda
um Desafio separado, sem tocar no que existe. Menor risco hoje, maior amanhã:
duplica o estado do HUD e joga fora o **Modo coleta**, que teria de ser feito de
novo. Descartada contra o primeiro anti-objetivo.

Escolhida a **A**, pela convergência: o interruptor no Perfil, o modo na Nova
sessão e os movimentos no resultado são todos itens do roteiro. Amanhã se
apresenta o app, não uma build de demonstração.

### Consequência para o texto do TCC

O plano de trabalho descreve o Desafio como "uma sequência de passos
pré-definida". Uma sequência sorteada por gramática não é pré-definida — segue
sendo o app ditando e julgando, mas a redação de `04-objetivos.tex` e de
`05-materiais_e_metodos.tex` precisa acompanhar. Decisão consciente: mudar o
texto é mais honesto que manter dois modos de desafio na tela na véspera da
apresentação. **Não faz parte deste trabalho** — fica anotado para a próxima
revisão da escrita.

## O desenho

### Gramática dos passos

Vem do praticante, não do classificador.

"Começa sempre na Base 1" se lê ao pé da letra: a Base 1 é o primeiro passo
**pedido**, não um estado presumido. `current` nasce vazio e só passa a valer
quando a primeira execução é decidida. A leitura alternativa — `current` já em
Base 1, pedindo logo um sucessor — poderia abrir a sessão cobrando um giro
invertido de alguém que o app nunca viu parada em pé, e daria por ganho um passo
que a pessoa não executou.

| Estado | Sucessores legais |
|---|---|
| Base 1 | Base 2, Giro invertido, Balanço |
| Base 2 | Base 1, Abertura, Balanço |
| Abertura | Giro em linha, Base 2 |
| Giro invertido | Base 1 (único) |
| Giro em linha | Abertura (único) |
| Balanço | Base 1, Base 2 |

Duas propriedades que caem de graça e importam para a demonstração: nenhum
estado é sucessor de si mesmo, então o passo pedido é sempre diferente do que a
pessoa acabou de fazer; e os dois giros nunca se encadeiam, então sempre há uma
base entre duas figuras — um respiro para o classificador entre os passos que
ele separa pior.

### `ChallengeDirector`

Guarda `current` (onde a pessoa está) e `prompt` (o que está sendo pedido), mais
`hits`, `misses` e `lastCounted`. Recebe o passo que o voto majoritário decidiu:

- **Indecisão (`null`)** — solta a trava e não muda nada. É o caso normal na
  transição entre dois passos, e tratá-la como erro puniria toda transição.
- **Mesmo passo já contabilizado** — nada muda. É a mesma execução ainda dentro
  da janela de 4,5 s.
- **O passo pedido** — acerto. `current` passa a ser o passo pedido, e um novo
  `prompt` é sorteado entre os sucessores de `current`.
- **Outro passo** — erro contado, e `current` passa a ser o passo que ela fez de
  fato; o novo `prompt` é sorteado a partir dele. É o "segue o dançarino": como
  nenhum estado é sucessor de si mesmo, o passo pedido sempre muda, e a sessão
  nunca trava.

Nunca termina. Não há `position` nem `isComplete`.

Consequência aceita: uma classificação errada move o estado da gramática junto
com ela. Se o modelo lê "giro em linha" quando a pessoa fez Base 2, o próximo
pedido será Abertura, que é a saída obrigatória do giro em linha. A sequência se
recompõe no passo seguinte, e a alternativa — manter o estado no último passo
legal — foi rejeitada por contrariar o que o praticante pediu: re-sortear a
partir do que ela fez de fato.

Segunda consequência, e esta precisa de resposta na tela: quem insiste no mesmo
passo congela o placar. Alguém que só sabe Base 1 erra uma vez, o pedido é
re-sorteado, e daí em diante toda decisão é igual à última contabilizada — a
trava segura, nada avança, e o bloco fica calado até a pessoa parar. O pedido
exibido continua certo, mas a tela não dá sinal de estar vendo ninguém, o que é o
anti-objetivo da pessoa travada com a plateia olhando.

**Escolha do construtor:** o bloco passa a mostrar, ao lado do passo pedido, o
passo que o app está lendo agora. A tela nunca fica morta e a divergência fica
visível — "faça Balanço / vendo Base 1" — sem o director precisar conhecer tempo.
Soltar a trava a cada pedido novo foi considerado e rejeitado: a 0,5 s por
decisão, uma única execução de 3 s viraria uma cascata de erros. Um tempo-limite
resolveria o placar, mas acrescenta uma constante que não há como calibrar até
amanhã — fica para depois da calibração com praticantes, junto da pontuação.

**Escolha do construtor:** o sorteio é uniforme entre os sucessores, com uma
exceção — quando há mais de uma opção, evita o estado imediatamente anterior,
para a sequência não ficar oscilando Base 1 ↔ Base 2 por azar.

### Quando o Desafio começa a julgar

Quatro relógios correm na tela de Treino e três deles começam antes de a pessoa
dançar: o cronômetro da sessão parte na entrada da tela, o metrônomo espera um ▶
seguido de 10 s de contagem, e o classificador recebe quadros desde o primeiro.
Sem portão, a primeira janela fecha 4,5 s depois de a tela abrir — descrevendo
alguém tocando no ▶ e andando de costas para caber no quadro — e o que ela
decidir entra como erro antes de a sessão ter começado. Cada participante abriria
com um ou dois erros fantasma, que é justamente o único número que o cartão
Movimentos vai mostrar.

**Escolha do construtor:** o Desafio só pede e só julga depois que o metrônomo
começa, ou seja, ao fim da contagem de 10 s. É o mesmo instante que o roteiro da
apresentação já usa ("daríamos play no BPM") e não exige inventar gatilho novo.
Antes disso o bloco diz que está esperando o metrônomo. O modo Livre não precisa
de portão: ele não pontua nada.

### Tela de Treino

Entra `collectModeEnabled` em `UserSettings` (DataStore), falso por padrão.
Desligado, somem da tela: a pílula de rótulo de captura, "Gravar movimento",
"Registrar", "Contínua" e o painel de coordenadas que hoje abre ao encerrar —
`finish()` encerra a sessão direto.

Esconder o aparato **não** é suficiente para nada sair do aparelho, e uma versão
anterior deste documento errou ao afirmar que era. O `endSession()` chama
`SheetsUploader.uploadDetached` com o resumo do `PerformanceMeter` em **toda**
sessão encerrada, independente de captura: na apresentação, cada participante
acrescentaria uma linha à planilha de coleta.

**Escolha do construtor:** o envio do resumo de desempenho passa a depender do
modo coleta, como o resto. Com o modo desligado, nada sai do aparelho — a frase
vira verdade em vez de asserção. A linha não contém dado corporal, só FPS e
latência, e é o critério de conclusão que falta à fase F.1; o preço desta escolha
é que medir FPS passa a exigir ligar o modo coleta e rodar uma sessão. Para a
apresentação, o lado seguro vale mais que a comodidade da medição.

Os chips Livre/Desafio saem do HUD; o modo vem do `SessionConfig`. O que resta
no rodapé, de cima para baixo: passo pedido com o placar, veredito de ritmo,
veredito de postura, metrônomo, encerrar. O topo não muda: cronômetro, troca de
câmera, apoio com o placar de marcação.

O metrônomo fica na tela. O ▶ já dispara a contagem de 10 s que dá tempo de a
pessoa se afastar até caber no quadro; tirá-lo exigiria inventar outro gatilho.

Pelo `CLAUDE.md` §6, o estado do painel de coleta migra do `remember {}` para o
`TrainingViewModel`, onde o participante já mora.

### Perfil

Um grupo "Coleta de dados" com um interruptor "Modo coleta", explicando que ele
mostra o aparato de captura na tela de Treino.

O selo de privacidade da mesma tela passa a seguir o interruptor. Hoje ele diz
"Coleta de dados ativa" sempre que a URL da planilha está compilada, o que na
build de amanhã seria falso e estaria escrito na tela em que se flipa o
interruptor: só é "ativa" quando `SheetsUploader.enabled` **e** o modo coleta
está ligado.

### Nova sessão

Um seletor de modo — Livre ou Desafio — ao lado de BPM e duração, gravado em
`SessionConfig`.

### Resultado

`SessionMetrics` ganha acertos e erros de movimento; o `SessionAccumulator`
passa a recebê-los, e `SessionEntity` ganha as duas colunas (Room 2, com
`MIGRATION_1_2`). O cartão "Movimentos" do `ModuleMetricsGrid` deixa de mostrar
`—` e passa a mostrar a proporção de acertos e a contagem, no formato dos outros
três. `ModuleScores.movement` já existe e segue nulo — pontuação continua fora.

**Escolha do construtor:** entra também uma coluna de modo. Sem ela, quatro
sessões diferentes ficam indistinguíveis no histórico — uma em modo Livre, uma em
Desafio sem o `.tflite`, uma em Desafio sem nenhum passo reconhecido e toda
sessão gravada antes da migração — porque as quatro leem 0 acertos e 0 erros, e
o cartão mostraria `0%` como se fosse desempenho. Com o modo gravado, o cartão
mostra a proporção no Desafio e `—` com o motivo no Livre. A migração é de uma
vez só: decidir isso depois custaria uma segunda migração em aparelhos que já
tomaram a primeira. O objetivo 4 vale para a sessão da apresentação, que é em
Desafio; no Livre o módulo não mede, e o `—` diz isso.

### Testes

Lógica nova sem teste não está pronta (`CLAUDE.md` §6).

- `StepGrammarTest` — todo sucessor sorteado é legal; giro invertido só sai para
  Base 1 e giro em linha só para Abertura; balanço só para as duas bases; nenhum
  estado se sorteia a si mesmo.
- `ChallengeDirectorTest` — acerto avança e sorteia; a mesma decisão repetida não
  conta duas vezes; indecisão solta a trava e não conta erro; passo inesperado
  conta erro e re-sorteia a partir dele; e uma sequência longa de decisões
  aleatórias nunca produz um pedido ilegal nem repete o estado atual.
- `SessionAccumulatorTest` — acertos e erros de movimento chegam ao snapshot.

## Deixado ao construtor

Nomes de arquivos e de classes, a disposição exata dos elementos dentro de cada
bloco do HUD, onde o seletor de modo entra na Nova sessão, e as cores e a
tipografia — que seguem o design system já existente (`DcaTheme`), não valores
novos.

Também fora do escopo, por decisão: o seletor da Nova sessão **não** vai avisar
quando o `.tflite` está ausente. O classificador é carregado dentro do
`MovementViewModel`, escopado à rota de Treino, e a Nova sessão não tem como
saber sem içar essa verificação para fora — trabalho que não se paga hoje, já que
o modelo está presente nesta máquina, que é de onde o APK sai. Escolher Desafio
sem o modelo continua levando à tela que explica a ausência.
