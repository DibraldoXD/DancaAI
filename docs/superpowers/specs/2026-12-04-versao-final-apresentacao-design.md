# Versão final de apresentação — desenho

**Data:** 04/12/2026 · **Branch de partida:** `main` (`f3049fe`) · **Caminho escolhido:** A

---

## 1. Intenção e o porquê

A apresentação final do TCC precisa mostrar **o que foi entregue do que foi planejado**. O uso do app na banca
será livre — sem roteiro de navegação, sem sequência combinada. Isso muda o critério de pronto: não basta que
cada módulo funcione quando chamado pelo caminho certo; **tudo o que foi entregue tem de estar alcançável pela
interface, e nada na tela pode parecer quebrado, falso ou pela metade**.

A ideia original do projeto é um app de usuário final, não um instrumento de laboratório. A versão de
apresentação deve ler como produto: alguém que pega o celular sem explicação nenhuma encontra um app coerente.

---

## 2. Objetivos

1. **Nenhuma entrega escondida.** O que existe no código e foi entregue aparece na interface.
2. **Nenhum controle falso.** Todo interruptor, rótulo e número na tela corresponde a algo real.
3. **Nenhum vazio inexplicado.** Onde não há medição, a tela diz por que — não mostra um travessão sozinho.
4. **Zero código inalcançável** na build instalada. *(Formulação revisada: ver §7.6. A leitura "zero View
   system" seria incompatível com manter a `OverlayView`, que é a camada de desenho do app atual.)*
5. **Honestidade científica preservada.** Nenhum número exibido como calibrado sem estar.

## 3. Não-objetivos

- Reestruturar navegação ou criar seletor de foco de treino por módulo (era o caminho B, descartado).
- Tela de vitrine com os números do TCC (caminho C — esse conteúdo rende mais nos slides).
- DTW (A.2.3), benchmark de latência/FPS (A.1.4), templates de instrutor.
- Calibração de score com praticantes, retreino de modelos, mudanças no aparato de coleta.
- Qualquer alteração em **como** os módulos medem (postura, peso, ritmo, movimentos). Os números já medidos e
  citados na monografia valem para o código como está; mexer na medição invalidaria a rastreabilidade.
  **Quando a sessão começa a medir** não está nesse conjunto — ver §7.5.

## 4. Anti-objetivos

Coisas que, se acontecerem, tornam esta entrega um fracasso mesmo que tudo compile:

- **Inventar uma fórmula de pontuação e exibi-la como calibrada.** Contraria uma decisão de engenharia
  documentada do projeto. Se houver número, ele tem de ser rastreável a uma proporção medida e rotulado como tal.
  Isso inclui **cor por limiar**: pintar 62 de amarelo é ponderação embutida sem fórmula atrás (§7.1).
- **Esconder o aparato de coleta a ponto de inutilizá-lo.** O modo coleta continua existindo, atrás do
  interruptor do Perfil, como está hoje.
- **Trocar silêncio por alarme falso.** Vale para o guia de enquadramento: um guia que reclama durante a sessão
  inteira é pior que guia nenhum — e com os limiares de hoje é exatamente isso que aconteceria (§7.2).

---

## 5. Restrições

- `xelatex`/Overleaf e o documento acadêmico ficam fora desta entrega (é só app).
- `minSdk 24`, `targetSdk 35`. Vibração precisa do caminho pré-API 31 e do `VibratorManager` acima dele.
- Sem injeção de dependência (decisão de projeto).
- `postura.tflite` e `movement_classifier.tflite` são ignorados pelo git e **existem só nesta máquina**. A APK da
  apresentação depende deles. Fora desta máquina, o app roda sem os módulos correspondentes — não quebra, mas
  não demonstra.
- **A APK da apresentação é compilada sem `SHEETS_WEBHOOK_URL`** (decisão do autor, 04/12). Numa apresentação
  pública ninguém da plateia consentiu com coleta, então nada sai do aparelho. Consequência a tratar: com a URL
  ausente, `SheetsUploader.enabled` é falso e o interruptor de modo coleta passaria a ligar um aparato que grava
  local e não envia — o subtítulo do interruptor tem de dizer isso, senão vira controle falso (objetivo 2).
- Toda lógica de domínio nova precisa de teste JUnit antes de contar como pronta (CLAUDE.md §6).

---

## 6. Abordagens consideradas

| | Abordagem | Troca |
|---|---|---|
| **A** | **Polir sem mexer na estrutura** (escolhida) | Mantém Home → Nova sessão → Treino → Resultado e fecha as pontas soltas. Risco baixo, não desperdiça o que já funciona. Em troca, cada módulo só se demonstra dentro de uma sessão rodando: se a câmera não colaborar na hora, não há caminho curto para mostrar postura ou ritmo isoladamente. |
| B | Seletor de foco de treino (Postura · Peso · Ritmo · Passos · Completo) | Daria dois toques para demonstrar cada entrega e leria como app de treino por objetivo. Custaria `SessionConfig`, `SessionScreen`, `ResultsScreen` e a migração de parte do `TrainingScreen` (1249 linhas) para o `TrainingViewModel`, a dias da apresentação. |
| C | Modo vitrine com os números do TCC | Vira peça de apresentação, mas é superfície que não é produto e contraria a regra do próprio projeto de não ter tela sem função. |

**Escolhida: A**, por decisão do autor. O risco aceito está registrado acima e no §10.

---

## 7. O que entra

### 7.1 Pontuação provisória derivada das medições

**O problema:** "Score médio" na Home e "Últimos 30 dias" no Histórico mostram `—`. Os cartões de sessão mostram
`P —` e `R —`. Num app de usuário final isso lê como quebrado. A causa é uma única função:
`SessionRepository.moduleScores()`, que hoje devolve `ModuleScores()` vazio.

**O que fazer:** implementar `moduleScores()` como reescala direta das proporções já medidas, por módulo:

| Módulo | Fonte | Nulo quando |
|---|---|---|
| Postura | `goodPostureRatio × 100` | nenhum frame avaliado |
| Peso | `correctTransitionRatio × 100` | nenhuma transferência |
| Ritmo | `rhythm.onTimeRatio × 100` | nenhuma transferência julgada |
| Movimentos | `movementHitRatio × 100` | modo Livre, ou nenhum passo julgado |

Nenhuma ponderação nova é inventada: cada número é a proporção medida reescalada de 0 a 100, e continua nulo
onde a medição não aconteceu. Como a derivação é na leitura, **vale retroativamente** para as sessões já
gravadas — exatamente como o projeto já previa.

O único valor arbitrário é o `total`, média não ponderada dos módulos medidos, que já está implementado em
`ModuleScores.total`. A interface tem de dizer isso: o `ScorePendingNotice` deixa de anunciar ausência de nota e
passa a explicar que os índices são **proporções medidas** e que a ponderação final será calibrada com
praticantes. O gráfico de 30 dias e a linha semanal passam a ter dados; o texto "A média aparece quando as
sessões tiverem pontuação" sai.

**Sem cor por limiar.** `ScoreNumber`/`ScoreInline` pintam o número por `scoreColor(value)` (<50 / 50–75 / >75).
Isso nunca apareceu porque tudo era nulo; com esta seção, passaria a aparecer. Os limiares são ponderação sem
fórmula atrás, e o `ModuleCard` da tela de Resultado já se recusa a fazer isso, com a razão escrita no código.
O número fica neutro nesta build. Se `scoreColor` ficar sem uso, entra na limpeza de §7.6.

**A tela de Resultado também ganha o índice.** Sem isso, encerrar a sessão levaria a uma tela só de porcentagens
enquanto a Home, atrás dela, mostraria um índice total da mesma sessão. O `CircleScore` já existe em
`Charts.kt`, documentado para essa tela e hoje sem nenhum chamador.

**Testes:** derivação por módulo, incluindo os quatro casos de nulo e o modo Livre.

### 7.2 Guia de enquadramento acessível — e com a janela tirada do dataset

**O problema:** `CameraGuide` está implementado mas só é chamado pela `MainActivity` de protótipo —
inalcançável na build instalada. É uma entrega invisível. E tem peso técnico: a distância da câmera é a variável
livre que inviabilizou limiar fixo no eixo z da postura; controlar enquadramento estreita a faixa que o modelo
precisa cobrir.

**O que fazer:**

1. Chamar `CameraGuide.evaluate` a partir do Compose, no `onPoseFrame` que o `PoseCameraView` já expõe.
2. **Na tela de Treino:** indicação discreta (pílula no HUD) com a mensagem do pior critério, visível durante a
   contagem regressiva e enquanto o enquadramento não estiver ideal. Ela **não** é modal e **não** bloqueia a
   sessão — ver anti-objetivo. Desaparece quando `isIdeal` passa a verdadeiro.
3. **Entrada explícita:** a tela de Nova sessão ganha um caminho "Ajustar enquadramento" que abre a câmera com os
   três critérios (corpo completo, distância, centralização) e um botão de pronto. É o que se demonstra na banca
   sem precisar iniciar uma sessão.

**A janela de distância está errada, e por um fator grande.** `BODY_HEIGHT_MIN = 0.50f` e
`BODY_HEIGHT_MAX = 0.60f`, com um comentário ao lado dizendo "no máximo 92%" — a constante não bate com a
intenção escrita. Mas corrigir o máximo para 0,92 não resolve: medido sobre as **50 gravações** de
`app/src/androidTest/assets/movement_recordings.csv`, o span vertical ombro→tornozelo vai de **0,181 a 0,417**
do quadro, mediana 0,261, decis 0,196 e 0,381. Convertido para a métrica nariz→pé que o `CameraGuide` usa
(fator anatômico ≈ 1,19 — **inferência, não medição**), isso dá 0,22 a 0,50: **nenhuma das 50 gravações passaria
pelo mínimo atual.** A janela inteira está deslocada, não só o máximo.

Correção, em duas partes:

- **Trocar a métrica de distância** de nariz→pé para o **span ombro→tornozelo**. É o que foi medido direto no
  dataset, sem fator de conversão inferido, e não depende do nariz nem do `foot_index`, os dois landmarks menos
  confiáveis. O critério de corpo completo continua exigindo todos os pontos visíveis, como hoje.
- **Tirar a janela do dataset:** aceitável 0,18–0,42, ideal no intervalo interdecil 0,196–0,381, com as
  mensagens "aproxime-se" / "afaste-se" nos dois lados. Assim o guia passa a estreitar exatamente a faixa em que
  o modelo de postura foi treinado, que é o que justifica expô-lo.
- **Ressalva a registrar no código:** a janela é fração da altura do quadro, logo depende da orientação usada na
  coleta. Vale para o enquadramento em que o dataset foi gravado; se a demonstração for deitada, revalidar.
- O cartão "Posicionamento" da Nova sessão diz "~2 m"; conferir se continua coerente com a janela nova.

**Testes:** limiares de `CameraGuide` (corpo incompleto, perto, longe, fora de centro, ideal), com os valores do
dataset como casos.

### 7.3 Vibração no beat

**O problema:** o Perfil tem um interruptor "Vibração · Pulsos no beat". A preferência é persistida e **nada a
consome**. É um controle falso, na tela que mais parece configuração de produto.

**O que fazer:** consumir `vibrationEnabled` no `onBeat` do metrônomo — que já reporta o instante audível, não o
instante do callback. Pulso curto (~30 ms). Caminho duplo de API: `VibratorManager` em API ≥ 31, `Vibrator`
abaixo. Adicionar `android.permission.VIBRATE` ao manifesto.

**Ressalva que fica registrada:** no cenário que o próprio app prescreve — celular num suporte a ~2 m — ninguém
sente o pulso. A vibração serve ao treino parado perto do aparelho, e o subtítulo do interruptor precisa dizer
isso em vez de prometer "pulsos no beat" genericamente. Ela entra porque o CLAUDE.md a pede explicitamente como
prioridade, não porque resolva o caso de uso principal.

### 7.4 Feedback por voz: remover o interruptor

**O problema:** mesmo caso do anterior — "Feedback por voz · Dicas faladas durante o treino" persiste a
preferência e nada a consome. Mas aqui não há implementação atrás: TTS não existe no projeto, não está no plano
de trabalho e não é entrega do TCC.

**Decisão (minha, corrigível):** **remover a linha do Perfil** e a preferência. A regra do próprio projeto é que
ícone falso é pior que ausência; anunciar na banca um recurso de voz que não existe é o risco maior. A
alternativa — implementar TTS mínimo anunciando os vereditos — é viável mas é recurso novo a dias da
apresentação, e o caminho A é explicitamente de fechamento, não de expansão.

### 7.5 Metrônomo automático, e a sessão passa a medir a partir dele

**O problema:** quem treina sozinho inicia a sessão, se afasta do celular, e só então descobre que precisa voltar
para tocar ▶ no metrônomo. A contagem regressiva de 5 s existe justamente por isso, mas alguém tem de disparar.

**O que fazer:** campo em `SessionConfig` (`autoStartMetronome`, padrão ligado) com interruptor na tela de Nova
sessão. Ligado, a sessão entra já na contagem regressiva.

**E a medição passa a começar no fim da contagem** (decisão do autor, 04/12). Hoje o cronômetro e o
`SessionAccumulator` começam no instante em que a tela de Treino é composta, e a contagem só atrasa o metrônomo
— então toda sessão gastaria os primeiros 5 s medindo alguém andando até o suporte, com frames fora de postura e
trocas de apoio espúrias entrando em `goodPostureRatio` e `correctTransitionRatio`, que são justamente os dois
números que §7.1 põe na Home. Não é mudança em **como** se mede, e sim em **quando a sessão começa**; o
pipeline de análise fica intacto.

**Consequência a declarar:** "duração da sessão" passa a significar tempo de treino, não tempo de tela. As
sessões já gravadas incluem a caminhada até o suporte e ficam ligeiramente piores que as novas. Não há migração
possível, e inventar uma seria pior — o histórico é de medições reais.

**Fora do escopo desta entrega:** tolerância de ritmo configurável e gravada na sessão. É botão de calibração de
pesquisa, não de usuário final — e mexer na tolerância mexe em como se mede (ver não-objetivos).

### 7.6 Remoção do código inalcançável — e o que fica

**Correção ao desenho original.** `OverlayView` **não** é resíduo de protótipo: o `PoseCameraView` a instancia e
a alimenta por `setResults`, `updateAngles` e `updatePosture`. É a camada que desenha esqueleto e rótulos
ancorados no corpo dentro da tela de Treino em Compose. Ela fica. Reescrevê-la em `Canvas` do Compose é um ou
dois dias de trabalho com risco visual direto na tela mais vista da apresentação — não cabe nesta entrega.

**Saem:** `MainActivity`, `CameraGuideView`, o layout XML da activity de protótipo e a entrada correspondente do
`AndroidManifest.xml`. `MainActivity` já está `exported="false"`, então não aparece no launcher, mas continua na
build e é hoje a única consumidora de `CameraGuide` — o que explica o guia estar inalcançável.

**Ficam:** `OverlayView` (viva, e vale mover de `java/com/dancaai/dancaai/` para junto da câmera),
`CameraGuide`, `PostureValidator`, `AngleCalculator` e `StepCounter` — domínio puro, consumidos pelo app em
Compose e cobertos por testes.

**Os ângulos em graus saem da tela** (decisão do autor, 04/12). A `OverlayView` escreve oito valores em graus
sobre os landmarks durante a sessão; é instrumentação de laboratório na tela que a banca mais vê, e contraria o
critério que §7.7 aplica a todas as outras. Fica só o esqueleto e o feedback. O cálculo permanece no código —
sai o desenho, não a medição.

Conferir antes de apagar: `ExampleInstrumentedTest` e referências de layout XML.

### 7.7 Revisão de tela a tela

Passagem final por Onboarding, Home, Nova sessão, Treino, Resultado, Histórico, Detalhe de sessão e Perfil,
procurando: texto que revela vocabulário interno, estado vazio sem explicação, número sem unidade, controle sem
efeito, e a linha de versão do Perfil. A revisão vale também para o que a `OverlayView` desenha, não só para as
telas em Compose.

Ajustes de redação e de estado vazio entram direto. **Achado que exija mudança de comportamento volta como
decisão para o autor nesta sessão, antes de ser implementado** — não entra calado, e também não trava a entrega:
o que não for respondido fica listado e não implementado.

---

## 8. O que fica para quem implementa

- Redação exata dos textos de interface (o desenho fixa o que cada um precisa comunicar, não as palavras).
- Forma visual da indicação de enquadramento (pílula, cartão, posição no HUD) e se a tela de ajuste é rota nova
  ou overlay da Nova sessão.
- Se `autoStartMetronome` é persistido entre sessões ou vive só na `SessionConfig`.
- Se a migração de parte do `TrainingScreen` para o `TrainingViewModel` entra agora ou fica para depois: só é
  obrigatória na medida em que §7.2 e §7.5 exijam estado não trivial.
- Tratamento do caso "ninguém no quadro" para o guia, dado que `onPoseFrame` só dispara com pessoa detectada.
- Ordem de execução e granularidade dos commits (Conventional Commits, uma branch por frente).

## 9. Verificação

- `./gradlew testDebugUnitTest` — os 201 testes existentes continuam passando, mais os novos de §7.1 e §7.2.
- `./gradlew assembleDebug` — APK gera.
- **Em aparelho, por você:** caminho `PostureFeatures → PostureModel → PostureAnalyzer` com o `postura.tflite`
  real (os testes JVM não carregam TFLite), guia de enquadramento com a janela nova, vibração no beat e
  metrônomo automático. Nada disso se verifica da minha parte.

## 10. Riscos registrados

1. **Os dois `.tflite` só existem nesta máquina.** Se a APK da apresentação for compilada em outro computador,
   postura embarcada e reconhecimento de passos somem da demonstração sem nenhum erro visível. Publicar em
   `FelipeMDR/DancaAI-modelos` continua pendente.
2. **O modelo de postura nunca rodou em aparelho.** Opera em limiar 0,25, com precisão 0,383 e recall 0,790 — vai
   gerar alarme falso em cerca de 6 de cada 10 avisos de ombros encurvados. É escolha consciente (o piso de
   comparação é silêncio), mas convém saber antes da banca perguntar.
3. **Caminho A aceita** não ter rota curta por módulo. Se a câmera falhar na apresentação, o histórico gravado é
   o plano B — o que torna §7.1 mais importante do que parece.
4. **A janela do guia de enquadramento vem de 50 gravações de 7 participantes**, todas frontais. É a melhor
   referência disponível, não uma faixa validada com praticantes novos.
