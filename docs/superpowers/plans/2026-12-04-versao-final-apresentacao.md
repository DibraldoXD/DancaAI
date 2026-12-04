# Versão final de apresentação — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fechar o app DancaAI numa build de usuário final para a apresentação do TCC: nenhuma entrega escondida, nenhum controle falso, nenhum vazio inexplicado, zero código inalcançável.

**Architecture:** Caminho A do desenho — nada de navegação nova nem de seletor de foco por módulo. Sete frentes independentes sobre a estrutura existente (Home → Nova sessão → Treino → Resultado). A alavanca maior é uma única função de repositório (`moduleScores()`), que acende índice na Home, no Histórico, no Resultado e no Perfil de uma vez, retroativamente.

**Tech Stack:** Kotlin, Jetpack Compose, Room, DataStore, CameraX + MediaPipe Pose, TFLite, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-04-versao-final-apresentacao-design.md`

## Global Constraints

- `minSdk = 24`, `targetSdk = 35`. Vibração precisa de `VibratorManager` em API ≥ 31 e `Vibrator` abaixo.
- Sem injeção de dependência (Hilt/Koin). ViewModel + `StateFlow`, lógica de domínio em classes puras.
- Conventional Commits. Branch desta entrega: `feature/versao-final-apresentacao`. Sem commit direto na `main`.
- **Nunca** incluir `Co-Authored-By` nas mensagens de commit deste projeto.
- Nenhuma alteração em **como** os módulos medem (`PostureValidator`, `PostureAnalyzer`, `StepCounter`, `RhythmAnalyzer`, `WeightStateMachine`, `MovementClassifier`, `MovementVote`, `ChallengeDirector`). **Quando a sessão começa a medir** não está nessa proibição (Task 7).
- Índice de 0 a 100 é sempre reescala de proporção medida, nunca ponderação inventada. **Sem cor por limiar** em nenhum número de índice.
- Toda lógica de domínio nova tem teste JUnit antes de contar como pronta.
- Não criar arquivos novos de compilação LaTeX; o documento acadêmico está fora desta entrega.
- Pt-BR em toda a interface. Vírgula como separador decimal em texto para o usuário.

## Review Focus

Cinco modos de falha que o desenho implica e que nenhum teste existente exercita. Cada linha tem seu teste adicionado à task que possui o código.

1. **Sessão encerrada antes de a contagem regressiva terminar** — com a medição atrelada ao metrônomo, `onEnd` recebe `elapsed = 0` e métricas vazias; o Resultado precisa cair no `EmptyMetricsNotice` em vez de exibir `0%` como desempenho. → teste na Task 7.
2. **Contadores inconsistentes numa gravação antiga** (`goodPostureFrames > poseFrames`) — a reescala devolveria índice acima de 100. → teste na Task 1.
3. **Sessão em Desafio sem o `.tflite` nos assets** — `movementMode = DESAFIO` com 0 acertos e 0 erros; o índice de movimentos tem de ser **nulo**, não `0`, senão a Home anuncia desempenho péssimo onde não houve julgamento. → teste na Task 1.
4. **Landmark sem visibilidade preenchida** (`Optional` vazio) no guia de enquadramento — `orElse(0f)` reprova todos os critérios; a mensagem tem de ser a de corpo incompleto, sem exceção. → teste na Task 3.
5. **Dica de enquadramento com todos os critérios em zero** (resultado desconhecido, ninguém no quadro) — não pode devolver os `"--"` do `CameraGuideResult.unknown`. → teste na Task 4.

---

## Estrutura de arquivos

**Criados**
- `app/src/test/java/com/dancaai/app/data/ModuleScoresDerivationTest.kt` — derivação do índice.
- `app/src/test/java/com/dancaai/app/CameraGuideTest.kt` — limiares do guia, com os valores do dataset.
- `app/src/main/java/com/dancaai/app/ui/components/FramingHint.kt` — `framingHint()` puro + `FramingPill`.
- `app/src/test/java/com/dancaai/app/ui/components/FramingHintTest.kt`
- `app/src/main/java/com/dancaai/app/ui/screens/FramingScreen.kt` — tela de posicionamento.
- `app/src/main/java/com/dancaai/app/audio/BeatVibrator.kt` — pulso no beat.

**Modificados**
- `data/SessionRepository.kt:150` — `moduleScores()`.
- `ui/components/ScoreText.kt`, `ui/components/Charts.kt` (`CircleScore`), `ui/theme/Color.kt` (`scoreColor`).
- `ui/screens/ResultsScreen.kt`, `ui/screens/HistoryScreen.kt`, `ui/components/SessionMetrics.kt` (`ScorePendingNotice`).
- `dancaai/CameraGuide.kt` — métrica e janela de distância.
- `dancaai/OverlayView.kt` — sai o desenho dos ângulos.
- `camera/PoseCameraView.kt` — sai a chamada de ângulos; entra o guia.
- `ui/screens/TrainingScreen.kt` — dica de enquadramento, vibração, medição atrelada ao metrônomo.
- `ui/screens/SessionScreen.kt` — interruptor de metrônomo automático, entrada do guia.
- `ui/screens/ProfileScreen.kt`, `ui/profile/ProfileViewModel.kt`, `data/SessionRepository.kt`, `data/local/UserPreferences.kt`, `data/model/ProfileSummary.kt` — fim do feedback por voz, subtítulo honesto.
- `data/model/SessionConfig.kt`, `navigation/Routes.kt`, `navigation/DancaApp.kt`, `AndroidManifest.xml`, `ui/training/TrainingViewModel.kt`.

**Removidos**
- `dancaai/MainActivity.kt`, `dancaai/CameraGuideView.kt`, `res/layout/activity_main.xml`.

---

### Task 0: Branch de trabalho e desenho versionado

**Files:**
- Commit: `docs/superpowers/specs/2026-12-04-versao-final-apresentacao-design.md`, `docs/superpowers/plans/2026-12-04-versao-final-apresentacao.md`

- [ ] **Step 1: Criar a branch a partir da `main`**

```bash
git checkout main && git checkout -b feature/versao-final-apresentacao
```

- [ ] **Step 2: Confirmar que a árvore está limpa fora dos arquivos de IDE**

Run: `git status --short`
Expected: só `.idea/*` e `CONTEXTO_WORKSHOP.md` como não rastreados.

- [ ] **Step 3: Commit do desenho e do plano**

```bash
git add docs/superpowers
git commit -m "docs: desenho e plano da versao final de apresentacao"
```

---

### Task 1: Índice derivado das medições

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/data/SessionRepository.kt:145-150`
- Test: `app/src/test/java/com/dancaai/app/data/ModuleScoresDerivationTest.kt`

**Interfaces:**
- Consumes: `SessionEntity` (campos `poseFrames`, `goodPostureFrames`, `correctTransitions`, `errorTransitions`, `rhythmOnTime`, `rhythmEarly`, `rhythmLate`, `movementMode`, `movementHits`, `movementMisses`), `SessionEntity.sessionMetrics()`, `ModuleScores`.
- Produces: `internal fun SessionEntity.moduleScores(): ModuleScores` — passa de `private` para `internal` para ser testável no mesmo pacote. `averageScore()`, `toHistorySummary()`, `toHomeSummary()` e `toSession()` já a consomem e não mudam.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.dancaai.app.data

import com.dancaai.app.data.local.SessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModuleScoresDerivationTest {

    @Test
    fun `postura vira indice pela proporcao de frames conformes`() {
        assertEquals(62, entity(poseFrames = 100, goodPostureFrames = 62).moduleScores().posture)
    }

    @Test
    fun `sem frames avaliados a postura fica nula`() {
        assertNull(entity().moduleScores().posture)
    }

    @Test
    fun `peso vira indice pela proporcao de trocas corretas`() {
        assertEquals(75, entity(correctTransitions = 3, errorTransitions = 1).moduleScores().weight)
    }

    @Test
    fun `ritmo vira indice pela proporcao de transferencias na batida`() {
        val e = entity(rhythmOnTime = 2, rhythmEarly = 1, rhythmLate = 1)
        assertEquals(50, e.moduleScores().rhythm)
    }

    @Test
    fun `movimentos viram indice no desafio`() {
        val e = entity(movementMode = "DESAFIO", movementHits = 4, movementMisses = 1)
        assertEquals(80, e.moduleScores().movement)
    }

    @Test
    fun `modo livre nao tem indice de movimentos`() {
        assertNull(entity(movementMode = "LIVRE").moduleScores().movement)
    }

    // Review Focus 3: Desafio sem o .tflite nao julga nada; 0 de 0 e ausencia, nao zero.
    @Test
    fun `desafio sem nenhum passo julgado fica nulo em vez de zero`() {
        assertNull(entity(movementMode = "DESAFIO").moduleScores().movement)
    }

    @Test
    fun `arredondamento vai para o inteiro mais proximo`() {
        assertEquals(67, entity(poseFrames = 3, goodPostureFrames = 2).moduleScores().posture)
    }

    // Review Focus 2: gravacao com contadores inconsistentes nao passa de 100.
    @Test
    fun `indice nunca passa de cem`() {
        assertEquals(100, entity(poseFrames = 10, goodPostureFrames = 40).moduleScores().posture)
    }

    @Test
    fun `total e a media dos modulos medidos`() {
        val e = entity(
            poseFrames = 10, goodPostureFrames = 8,
            correctTransitions = 1, errorTransitions = 1,
        )
        assertEquals(65, e.moduleScores().total)
    }

    private fun entity(
        poseFrames: Int = 0,
        goodPostureFrames: Int = 0,
        correctTransitions: Int = 0,
        errorTransitions: Int = 0,
        rhythmOnTime: Int = 0,
        rhythmEarly: Int = 0,
        rhythmLate: Int = 0,
        movementMode: String = "",
        movementHits: Int = 0,
        movementMisses: Int = 0,
    ) = SessionEntity(
        styleId = DanceCatalog.FORRO_ID,
        startedAtEpochMs = 0L,
        plannedDurationSec = 300,
        actualDurationSec = 300,
        bpm = 120,
        poseFrames = poseFrames,
        goodPostureFrames = goodPostureFrames,
        correctTransitions = correctTransitions,
        errorTransitions = errorTransitions,
        rhythmOnTime = rhythmOnTime,
        rhythmEarly = rhythmEarly,
        rhythmLate = rhythmLate,
        movementMode = movementMode,
        movementHits = movementHits,
        movementMisses = movementMisses,
    )
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.data.ModuleScoresDerivationTest"`
Expected: FAIL — todos os índices voltam nulos, porque `moduleScores()` devolve `ModuleScores()` vazio.

- [ ] **Step 3: Implement `internal fun SessionEntity.moduleScores(): ModuleScores`**

Deriva de `sessionMetrics()`, e não dos campos crus, para não duplicar a decodificação: `posture` de `goodPostureRatio`, `weight` de `correctTransitionRatio`, `rhythm` de `rhythm.onTimeRatio`, `movement` de `movementHitRatio`. Cada um por um helper privado `Float.toScore(): Int` = `(this * 100).roundToInt().coerceIn(0, 100)`. Nulo propaga nulo. Substituir o KDoc atual, que diz que a função está vazia de propósito, pela explicação de que o número é reescala de proporção medida e que a ponderação final ainda será calibrada com praticantes.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.data.*"`
Expected: PASS, incluindo `SessionAggregationTest`. `averageScore()` passa a devolver número onde antes devolvia nulo; se algum teste existente afirmava esse nulo, ele descrevia a ausência da fórmula e deve ser atualizado para a nova verdade.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/dancaai/app/data/SessionRepository.kt app/src/test/java/com/dancaai/app/data/ModuleScoresDerivationTest.kt
git commit -m "feat: indice de sessao derivado das medicoes, valendo retroativamente"
```

---

### Task 2: Índice neutro e visível no Resultado

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/ui/components/ScoreText.kt:33`
- Modify: `app/src/main/java/com/dancaai/app/ui/components/Charts.kt` (`CircleScore`, linha ~147)
- Modify: `app/src/main/java/com/dancaai/app/ui/components/SessionMetrics.kt` (`ScorePendingNotice`, linha ~189)
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/ResultsScreen.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/HistoryScreen.kt:164-172`
- Modify: `app/src/main/java/com/dancaai/app/ui/theme/Color.kt` (`scoreColor`)

**Interfaces:**
- Consumes: `ModuleScores.total` (Task 1), `CircleScore(value: Int, modifier: Modifier, diameter: Int, content: @Composable () -> Unit)`.
- Produces: nada que outra task consuma.

Não há lógica de domínio nova aqui: é fiação de interface. A verificação é compilação, ausência de chamador de `scoreColor` e inspeção do preview.

- [ ] **Step 1: Tirar a cor por limiar dos números de índice**

Em `ScoreNumber`, trocar `color = if (value != null) scoreColor(value) else onSurfaceDim` por `onSurface` quando há valor e `onSurfaceDim` quando é nulo. Em `CircleScore`, o anel passa a usar `DcaTheme.colors.accent` em vez de `scoreColor(value)`. Comentar o porquê nos dois pontos, referenciando a razão já escrita no `ModuleCard`: sem fórmula calibrada não há limiar defensável para chamar 70 de bom ou ruim.

- [ ] **Step 2: Pôr o índice total na tela de Resultado**

Em `OutcomeContent`, acima do `ModuleMetricsGrid`, um `CircleScore` exibido **somente** quando `outcome.session.scores.total != null`; dentro dele, o número e a palavra "índice". Com total nulo a tela segue como hoje, sem anel.

- [ ] **Step 3: Reescrever o `ScorePendingNotice`**

Deixa de anunciar ausência de nota. Precisa comunicar três coisas: os índices são proporções medidas reescaladas de 0 a 100; o total é a média não ponderada dos módulos que mediram; a ponderação definitiva será calibrada com praticantes de forró.

- [ ] **Step 4: Tirar o rodapé que explicava a média ausente no Histórico**

O bloco `if (summary.average == null)` com "A média aparece quando as sessões tiverem pontuação" sai: a média agora existe. O caso de nulo que resta é "nenhuma sessão na janela", e aí o cartão já não aparece.

- [ ] **Step 5: Verificar que `scoreColor` ficou sem chamador**

Run: `grep -rn "scoreColor" app/src/main/java/`
Expected: nenhuma ocorrência fora da própria declaração em `ui/theme/Color.kt`. Se confirmado, remover a função — objetivo 4 do desenho. Se sobrar algum chamador legítimo, mantê-la e anotar onde.

- [ ] **Step 6: Compilar e rodar a suíte**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add app/src/main/java/com/dancaai/app/ui
git commit -m "feat: indice total no resultado, sem cor por limiar"
```

---

### Task 3: Guia de enquadramento com a janela tirada do dataset

**Files:**
- Modify: `app/src/main/java/com/dancaai/dancaai/CameraGuide.kt` (pacote `com.dancaai.app`)
- Test: `app/src/test/java/com/dancaai/app/CameraGuideTest.kt`

**Interfaces:**
- Consumes: `NormalizedLandmark`, `CameraGuideResult`.
- Produces: `CameraGuide.evaluate(landmarks: List<NormalizedLandmark>): CameraGuideResult`, assinatura inalterada. `distanceScore`/`distanceMessage` passam a medir o span ombro→tornozelo.

**Por que mudar a métrica:** medido sobre as 50 gravações de `app/src/androidTest/assets/movement_recordings.csv`, o span vertical ombro→tornozelo vai de 0,181 a 0,417 do quadro (mediana 0,261; decis 0,196 e 0,381). A janela atual, `BODY_HEIGHT_MIN = 0.50f` sobre nariz→pé, reprovaria **todas** as 50. O span ombro→tornozelo foi medido direto, sem fator de conversão, e não depende do nariz nem do `foot_index`, os dois landmarks menos confiáveis.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.dancaai.app

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Optional

class CameraGuideTest {

    @Test
    fun `span tipico do dataset e distancia ideal`() {
        val r = CameraGuide.evaluate(body(shoulderY = 0.30f, ankleY = 0.56f))
        assertEquals("✓ Distância ideal", r.distanceMessage)
        assertTrue(r.isIdeal)
    }

    // Regressao do defeito: com a janela antiga (minimo 0,50) nenhuma gravacao do
    // dataset passava, e o guia reclamaria em praticamente todo enquadramento.
    @Test
    fun `decil inferior do dataset nao e reprovado`() {
        assertTrue(CameraGuide.evaluate(body(shoulderY = 0.30f, ankleY = 0.496f)).isIdeal)
    }

    @Test
    fun `decil superior do dataset nao e reprovado`() {
        assertTrue(CameraGuide.evaluate(body(shoulderY = 0.10f, ankleY = 0.481f)).isIdeal)
    }

    @Test
    fun `span abaixo do minimo pede aproximar`() {
        val r = CameraGuide.evaluate(body(shoulderY = 0.40f, ankleY = 0.55f))
        assertEquals("Aproxime-se", r.distanceMessage)
        assertFalse(r.isIdeal)
    }

    @Test
    fun `span acima do maximo pede afastar`() {
        val r = CameraGuide.evaluate(body(shoulderY = 0.05f, ankleY = 0.60f))
        assertEquals("Afaste-se", r.distanceMessage)
        assertFalse(r.isIdeal)
    }

    @Test
    fun `corpo fora de centro pede mover a camera`() {
        val r = CameraGuide.evaluate(body(shoulderY = 0.30f, ankleY = 0.56f, midX = 0.15f))
        assertEquals("Mova a câmera para a esquerda", r.centerMessage)
        assertFalse(r.isIdeal)
    }

    // Review Focus 4: visibilidade ausente reprova por corpo incompleto, sem excecao.
    @Test
    fun `landmark sem visibilidade conta como faltando`() {
        val r = CameraGuide.evaluate(body(shoulderY = 0.30f, ankleY = 0.56f, visibility = null))
        assertTrue(r.bodyMessage.startsWith("Faltando"))
        assertFalse(r.isIdeal)
    }

    @Test
    fun `menos de 33 landmarks devolve desconhecido`() {
        val r = CameraGuide.evaluate(emptyList())
        assertEquals("Posicione-se na câmera", r.bodyMessage)
        assertFalse(r.isIdeal)
    }

    /**
     * 33 landmarks com ombros em [shoulderY], tornozelos em [ankleY] e o eixo do corpo
     * em [midX]. Os demais pontos recebem posição plausível entre esses; o que o guia
     * lê são os índices 0, 11-12, 23-24, 25-26, 27-28 e 31-32.
     *
     * Mesmo padrão do `body()` de `PostureValidatorTest:30`:
     * `NormalizedLandmark.create(x, y, z, Optional.of(v), Optional.of(v))`, e
     * `Optional.empty()` nos dois campos quando [visibility] é nulo. Nariz acima dos
     * ombros, quadris e joelhos interpolados entre ombro e tornozelo, pés logo abaixo
     * dos tornozelos, todos em [midX] deslocados por um semi-span de ombros fixo.
     */
    private fun body(
        shoulderY: Float,
        ankleY: Float,
        midX: Float = 0.5f,
        visibility: Float? = 0.9f,
    ): List<NormalizedLandmark>
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.CameraGuideTest"`
Expected: FAIL — a janela atual reprova os três casos de distância tirados do dataset (`span tipico`, `decil inferior`, `decil superior`), porque exige no mínimo 0,50 sobre uma métrica que o dataset nunca alcança.

- [ ] **Step 3: Trocar a métrica e a janela em `CameraGuide`**

`bodyHeight` passa a ser `média(landmarks[27].y, landmarks[28].y) − média(landmarks[11].y, landmarks[12].y)`. Constantes novas, substituindo `BODY_HEIGHT_MIN`/`BODY_HEIGHT_MAX`, com comentário citando a origem (50 gravações do dataset) e a ressalva de que a faixa é fração da altura do quadro e vale para a orientação em que a coleta foi feita:

```kotlin
private const val SPAN_MIN       = 0.18f  // menor gravacao do dataset
private const val SPAN_IDEAL_MIN = 0.20f  // decil inferior
private const val SPAN_IDEAL_MAX = 0.38f  // decil superior
private const val SPAN_MAX       = 0.42f  // maior gravacao do dataset
```

A escada de mensagens fica: abaixo de `SPAN_MIN` "Aproxime-se"; acima de `SPAN_MAX` "Afaste-se"; entre `SPAN_MIN` e `SPAN_IDEAL_MIN` "Um pouco mais perto" com score 0,85; entre `SPAN_IDEAL_MAX` e `SPAN_MAX` "Um pouco mais longe" com score 0,85; no meio "✓ Distância ideal" com score 1. Os pesos do `overallScore`, o `IDEAL_THRESHOLD`, o critério de corpo completo e a centralização ficam como estão. `REQUIRED_LANDMARKS` continua exigindo nariz e pés visíveis — enquadrar o corpo inteiro segue sendo critério, só não é mais a régua de distância.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.CameraGuideTest"`
Expected: PASS (8 testes).

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/dancaai/dancaai/CameraGuide.kt app/src/test/java/com/dancaai/app/CameraGuideTest.kt
git commit -m "fix: janela de distancia do guia de enquadramento vinda do dataset"
```

---

### Task 4: Guia de enquadramento alcançável na interface

**Files:**
- Create: `app/src/main/java/com/dancaai/app/ui/components/FramingHint.kt`
- Create: `app/src/test/java/com/dancaai/app/ui/components/FramingHintTest.kt`
- Create: `app/src/main/java/com/dancaai/app/ui/screens/FramingScreen.kt`
- Modify: `app/src/main/java/com/dancaai/app/camera/PoseCameraView.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/TrainingScreen.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/SessionScreen.kt`
- Modify: `app/src/main/java/com/dancaai/app/navigation/Routes.kt`, `app/src/main/java/com/dancaai/app/navigation/DancaApp.kt`

**Interfaces:**
- Consumes: `CameraGuide.evaluate` (Task 3), `PoseCameraView.currentLandmarks`, `PoseCameraView.onPoseFrame`, `PoseCameraView.onPersonDetected`.
- Produces:
  - `internal fun framingHint(result: CameraGuideResult?): String?` — `null` quando o enquadramento está ideal; a mensagem do pior critério quando não; a de posicionar-se quando `result` é nulo ou desconhecido.
  - `@Composable fun FramingPill(hint: String?, modifier: Modifier = Modifier)` — não desenha nada com `hint` nulo.
  - `var onCameraGuide: ((CameraGuideResult) -> Unit)?` em `PoseCameraView`, disparado por frame com pose válida, depois de `currentLandmarks` já estar atualizado.
  - `Routes.FRAMING = "framing"` e `@Composable fun FramingScreen(onDone: () -> Unit, onBack: () -> Unit)`.

- [ ] **Step 1: Write the failing test**

```kotlin
package com.dancaai.app.ui.components

import com.dancaai.app.CameraGuideResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FramingHintTest {

    @Test
    fun `enquadramento ideal nao gera dica`() {
        assertNull(framingHint(result(ideal = true)))
    }

    @Test
    fun `sem resultado pede posicionar`() {
        assertEquals("Posicione-se na câmera", framingHint(null))
    }

    // Review Focus 5: o resultado desconhecido tem "--" nos outros dois criterios;
    // a dica nao pode ser um travessao.
    @Test
    fun `resultado desconhecido pede posicionar em vez de travessao`() {
        assertEquals("Posicione-se na câmera", framingHint(CameraGuideResult.unknown()))
    }

    @Test
    fun `pior critério e o que aparece`() {
        val r = result(bodyScore = 1f, distanceScore = 0.3f, centerScore = 0.9f)
        assertEquals("Afaste-se", framingHint(r))
    }

    @Test
    fun `empate favorece corpo completo`() {
        val r = result(bodyScore = 0.5f, distanceScore = 0.5f, centerScore = 1f)
        assertEquals("Faltando: pés", framingHint(r))
    }

    private fun result(
        bodyScore: Float = 1f,
        distanceScore: Float = 1f,
        centerScore: Float = 1f,
        ideal: Boolean = false,
    ) = CameraGuideResult(
        bodyScore = bodyScore, bodyMessage = "Faltando: pés",
        distanceScore = distanceScore, distanceMessage = "Afaste-se",
        centerScore = centerScore, centerMessage = "Centralize um pouco mais",
        overallScore = 0f, isIdeal = ideal,
    )
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.ui.components.FramingHintTest"`
Expected: FAIL com "unresolved reference: framingHint".

- [ ] **Step 3: Implement `framingHint` e `FramingPill` em `FramingHint.kt`**

`framingHint` escolhe o critério de menor score, com desempate na ordem corpo → distância → centralização (a mesma ordem de peso do `overallScore`); devolve a mensagem de posicionar quando `result` é nulo ou quando os três scores são zero, que é o caso do `CameraGuideResult.unknown()`. `FramingPill` é a mesma pílula escura translúcida do `PostureBadge` de `TrainingScreen.kt:819`, com `Icons.Rounded.PersonSearch`.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.ui.components.FramingHintTest"`
Expected: PASS (5 testes).

- [ ] **Step 5: Expor o guia no `PoseCameraView`**

Adicionar `onCameraGuide` e invocá-lo em `onResults`, no mesmo ponto em que `onPoseFrame` dispara (depois de `currentLandmarks` atualizado), com `CameraGuide.evaluate(landmarks[0])`. Sem pessoa no quadro não dispara — quem consome trata o nulo, e é por isso que `framingHint(null)` tem resposta própria.

- [ ] **Step 6: Mostrar a dica na tela de Treino**

`var guide by remember { mutableStateOf<CameraGuideResult?>(null) }`, alimentado por `onCameraGuide` e zerado por `onPersonDetected(false)`. A `FramingPill` entra no bloco `feedbackBlocks`, acima do `MovementHud`, e só aparece enquanto `framingHint(guide) != null`. Não é modal e não bloqueia nada.

- [ ] **Step 7: Criar a tela de posicionamento e a rota**

`FramingScreen` reaproveita o `PoseCameraView` por `AndroidView`, como o Treino faz, e mostra os três critérios (`bodyMessage`, `distanceMessage`, `centerMessage`) em linhas com ✓/✗, mais um `DcaFilledButton("Pronto")` que chama `onDone`. Rota `Routes.FRAMING` de nível superior em `DancaApp`, fora do subgrafo da sessão (não depende de `SessionConfig`). O cartão "Posicionamento" da `SessionScreen` ganha um `DcaOutlinedButton("Ajustar enquadramento")` que navega para lá, e `SessionScreen` recebe um parâmetro `onOpenFraming: () -> Unit`.

- [ ] **Step 8: Conferir o texto do cartão de posicionamento**

O cartão diz "a ~2 m de distância". Confirmar que continua coerente com a janela de span 0,20–0,38 do Task 3; se não for possível afirmar a distância em metros, trocar por descrição de enquadramento ("sua figura inteira no quadro, dos pés à cabeça") em vez de um número que o guia não mede.

- [ ] **Step 9: Compilar e rodar a suíte**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 10: Commit**

```bash
git add app/src/main/java/com/dancaai/app app/src/test/java/com/dancaai/app/ui/components/FramingHintTest.kt
git commit -m "feat: guia de enquadramento no treino e em tela de posicionamento"
```

---

### Task 5: Vibração no beat

**Files:**
- Create: `app/src/main/java/com/dancaai/app/audio/BeatVibrator.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/training/TrainingViewModel.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/TrainingScreen.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/ProfileScreen.kt:88-95`
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: `Metronome.onBeat: ((beatIndexInBar: Int, audibleAtUptimeMs: Long) -> Unit)?`, `UserSettings.vibrationEnabled`.
- Produces:
  - `class BeatVibrator(context: Context)` com `fun pulse()` e `fun release()`.
  - `TrainingViewModel.vibrationEnabled: StateFlow<Boolean>`, mesmo padrão de `collectMode` (valor inicial `false`, `SharingStarted.WhileSubscribed(5_000)`).

Sem lógica pura nova: `pulse()` é chamada de API da plataforma. A verificação é compilação, o `grep` do consumo da preferência e o teste em aparelho.

- [ ] **Step 1: Declarar a permissão**

`<uses-permission android:name="android.permission.VIBRATE" />` no `AndroidManifest.xml`. Sem ela a chamada falha em silêncio — e falha silenciosa é a categoria de erro que este projeto trata como a mais perigosa.

- [ ] **Step 2: Implementar `BeatVibrator`**

`pulse()` dispara `VibrationEffect.createOneShot(30L, VibrationEffect.DEFAULT_AMPLITUDE)`. O `Vibrator` vem de `context.getSystemService(VibratorManager::class.java).defaultVibrator` em API ≥ 31 e de `getSystemService(Vibrator::class.java)` abaixo (`Build.VERSION.SDK_INT`, com `minSdk 24`). Aparelho sem vibrador (`hasVibrator()` falso) é no-op.

- [ ] **Step 3: Ligar no `onBeat` do metrônomo**

Expor `vibrationEnabled` no `TrainingViewModel` e consumi-lo no bloco que já trata `onBeat` em `TrainingScreen` (linha ~380, onde `accumulator.onBeat` é chamado). Pulsa só quando a preferência está ligada e a sessão não está pausada. O `BeatVibrator` é criado por `remember` e liberado no `DisposableEffect` que já existe para a câmera.

- [ ] **Step 4: Corrigir o subtítulo do interruptor no Perfil**

"Pulsos no beat" promete algo que ninguém sente com o celular num suporte a 2 m. Trocar por texto que diz quando serve — pulso no beat para treinar perto do aparelho.

- [ ] **Step 5: Verificar que a preferência saiu do limbo**

Run: `grep -rn "vibrationEnabled" app/src/main/java/`
Expected: além da declaração, do mapeamento e da tela, pelo menos uma ocorrência no caminho `TrainingViewModel` → `TrainingScreen`.

- [ ] **Step 6: Compilar e rodar a suíte**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add app/src/main
git commit -m "feat: vibracao no beat consumindo a preferencia do perfil"
```

---

### Task 6: Fim do feedback por voz

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/ProfileScreen.kt:96-103`
- Modify: `app/src/main/java/com/dancaai/app/ui/profile/ProfileViewModel.kt:26-28`
- Modify: `app/src/main/java/com/dancaai/app/data/SessionRepository.kt:298`
- Modify: `app/src/main/java/com/dancaai/app/data/local/UserPreferences.kt` (campo, leitura, setter, `KEY_VOICE`)
- Modify: `app/src/main/java/com/dancaai/app/data/model/ProfileSummary.kt:18`

**Interfaces:**
- Produces: `UserSettings` e `ProfileSummary` sem `voiceFeedbackEnabled`; `ProfileViewModel` sem `setVoiceFeedbackEnabled`.

- [ ] **Step 1: Remover o interruptor e tudo atrás dele**

A linha "Feedback por voz" do grupo Feedback, o setter do ViewModel e do repositório, o campo em `UserSettings` e em `ProfileSummary`, e a chave `KEY_VOICE` do DataStore. A chave já gravada em aparelhos existentes fica órfã e ignorada, o que é o comportamento correto: não há migração a fazer para uma preferência que nunca teve efeito.

- [ ] **Step 2: Verificar que não sobrou referência**

Run: `grep -rn "voiceFeedback\|KEY_VOICE" app/src/`
Expected: nenhuma ocorrência.

- [ ] **Step 3: Rodar a suíte**

Run: `./gradlew testDebugUnitTest`
Expected: PASS. Se `ProfileFormattingTest` construía `UserSettings` com o campo, atualizar a construção.

- [ ] **Step 4: Commit**

```bash
git add app/src/main/java/com/dancaai/app app/src/test/java/com/dancaai/app
git commit -m "refactor: remove o interruptor de feedback por voz, que nao tinha efeito"
```

---

### Task 7: Metrônomo automático e medição a partir dele

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/data/model/SessionConfig.kt`
- Modify: `app/src/test/java/com/dancaai/app/data/model/SessionConfigTest.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/SessionScreen.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/TrainingScreen.kt:247,287,326,335-341,418-436,507-560`
- Modify: `app/src/test/java/com/dancaai/app/analysis/SessionAccumulatorTest.kt`

**Interfaces:**
- Consumes: `SessionAccumulator`, `SessionMetrics.isEmpty`.
- Produces: `SessionConfig.autoStartMetronome: Boolean = true`.

**Regra da medição, para não abrir buraco:** com `autoStartMetronome` ligado, a tela de Treino entra direto na contagem regressiva e a sessão **começa a medir quando a contagem termina** — os segundos da caminhada até o suporte ficam fora. Com o interruptor desligado, a medição começa na entrada da tela, exatamente como hoje: quem não usa o início automático já está posicionado. Assim nenhuma configuração resulta numa sessão que nunca mede.

- [ ] **Step 1: Write the failing tests**

```kotlin
// em SessionConfigTest
@Test
fun `metronomo automatico vem ligado por padrao`() {
    assertTrue(SessionConfig().autoStartMetronome)
}

// em SessionAccumulatorTest — Review Focus 1
@Test
fun `sessao encerrada antes de medir entrega metricas vazias`() {
    assertTrue(SessionAccumulator().snapshot().isEmpty)
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.data.model.SessionConfigTest" --tests "com.dancaai.app.analysis.SessionAccumulatorTest"`
Expected: FAIL com "unresolved reference: autoStartMetronome".

- [ ] **Step 3: Adicionar o campo à `SessionConfig`**

`val autoStartMetronome: Boolean = true`, com KDoc explicando o motivo (quem treina sozinho se afasta do celular antes de o metrônomo começar) e que ele é o que define quando a sessão passa a medir.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.data.model.SessionConfigTest" --tests "com.dancaai.app.analysis.SessionAccumulatorTest"`
Expected: PASS.

- [ ] **Step 5: Interruptor na tela de Nova sessão**

No cartão do Metrônomo (`BpmCard`), um `DcaSwitch` rotulado para o início automático, ligado em `config.autoStartMetronome` por `onConfigChange`. O subtítulo precisa dizer a consequência: a sessão começa a contar quando a contagem regressiva termina.

- [ ] **Step 6: Atrelar o relógio e o acumulador à contagem**

Em `TrainingScreen`: `var measuring by remember { mutableStateOf(!config.autoStartMetronome) }`; `LaunchedEffect(Unit) { if (config.autoStartMetronome) countingDown = true }`; no fim do `LaunchedEffect(countingDown)` que zera `countdownLeft`, `measuring = true`. O laço do cronômetro passa a `LaunchedEffect(paused, measuring)` com `while (!paused && measuring && elapsed < totalSeconds)`. As chamadas `accumulator.onPosture/onWeight/onMovement/onStep` dentro dos callbacks da câmera ganham a guarda de `measuring` pelo mesmo padrão de `pausedState` já usado ali (`rememberUpdatedState`), porque os callbacks são atribuídos uma só vez na criação da View.

- [ ] **Step 7: Conferir o caminho de encerrar antes da contagem terminar**

Encerrar com `measuring` falso entrega `elapsed = 0` e `snapshot().isEmpty` verdadeiro; a tela de Resultado cai no `EmptyMetricsNotice` e nenhum `0%` aparece como desempenho. Confirmar lendo `ResultsScreen.OutcomeContent` e, se o caminho não estiver coberto, cobri-lo.

- [ ] **Step 8: Compilar e rodar a suíte**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 9: Commit**

```bash
git add app/src/main/java/com/dancaai/app app/src/test/java/com/dancaai/app
git commit -m "feat: metronomo automatico e medicao a partir do fim da contagem"
```

---

### Task 8: Limpeza do código inalcançável

**Files:**
- Delete: `app/src/main/java/com/dancaai/dancaai/MainActivity.kt`, `app/src/main/java/com/dancaai/dancaai/CameraGuideView.kt`, `app/src/main/res/layout/activity_main.xml`
- Modify: `app/src/main/AndroidManifest.xml` (entrada da `MainActivity`)
- Modify: `app/src/main/java/com/dancaai/dancaai/OverlayView.kt:27,31,51,85-88,147-176`
- Modify: `app/src/main/java/com/dancaai/app/camera/PoseCameraView.kt:14,242`
- Modify: `app/src/androidTest/java/com/dancaai/dancaai/ExampleInstrumentedTest.kt`

**Interfaces:**
- Produces: `OverlayView` sem `showAngles`, `angles`, `updateAngles`, `anglePaint` e `drawAngle`. `setResults` e `updatePosture` ficam.

**A `OverlayView` não sai.** Ela é instanciada pelo `PoseCameraView` (`:48`) e desenha esqueleto e rótulo de postura ancorados no corpo dentro da tela de Treino em Compose — é camada viva do app atual, não resíduo. Reescrevê-la em `Canvas` do Compose fica fora desta entrega.

- [ ] **Step 1: Tirar o desenho dos ângulos da `OverlayView`**

Sai o bloco `angles?.takeIf { showAngles }` do `onDraw`, o campo `angles`, a flag `showAngles: Boolean = BuildConfig.DEBUG`, o `anglePaint` e o `drawAngle`. Sai também o `updateAngles` e, com ele, a chamada `AngleCalculator.compute(first)?.let { overlayView.updateAngles(it) }` em `PoseCameraView:242`. Oito valores em graus sobre o corpo são instrumentação de laboratório na tela que a banca mais vê.

- [ ] **Step 2: Decidir o destino do `AngleCalculator` e registrar**

Depois do Step 1 ele fica sem chamador. **Mantê-lo**, com uma linha de KDoc dizendo que é a implementação de referência do cálculo de ângulos citada na monografia e que não alimenta mais a interface ao vivo. É um desvio consciente do objetivo 4, e por isso fica escrito no arquivo e no relatório final da Task 10, em vez de desaparecer calado. Se o autor preferir removê-lo, a remoção é de um arquivo e de um import.

- [ ] **Step 3: Apagar a activity de protótipo**

Remover `MainActivity.kt`, `CameraGuideView.kt`, `res/layout/activity_main.xml` e o bloco `<activity android:name=".MainActivity" ...>` do manifesto. A `MainActivity` já era `exported="false"` e era a única consumidora do `CameraGuide` — o que explica o guia estar inalcançável antes da Task 4.

- [ ] **Step 4: Corrigir o teste instrumentado de fachada**

`ExampleInstrumentedTest` afirma `assertEquals("com.dancaai.dancaai", appContext.packageName)`, mas o `applicationId` é `com.dancaai.app`: o teste está errado desde a renomeação do pacote. Corrigir a expectativa para `com.dancaai.app`.

- [ ] **Step 5: Verificar que nada ficou pendurado**

Run: `grep -rn "MainActivity\|CameraGuideView\|showAngles\|updateAngles" app/src/`
Expected: nenhuma ocorrência.

- [ ] **Step 6: Compilar e rodar a suíte**

Run: `./gradlew assembleDebug testDebugUnitTest`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 7: Commit**

```bash
git add -A app/src/main app/src/androidTest
git commit -m "refactor: remove a activity de prototipo e os angulos desenhados na tela"
```

---

### Task 9: Modo coleta honesto numa build sem webhook

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/ProfileScreen.kt:102-111,400-401`
- Modify: `app/src/test/java/com/dancaai/app/ui/screens/ProfileFormattingTest.kt`

**Interfaces:**
- Consumes: `SheetsUploader.enabled`, `collectSealActive(uploaderEnabled: Boolean, collectMode: Boolean): Boolean`.
- Produces: `internal fun collectModeSubtitle(uploaderEnabled: Boolean): String`.

A APK da apresentação é compilada sem `SHEETS_WEBHOOK_URL` (restrição do desenho). Nessa build o interruptor de modo coleta liga um aparato que grava local e não envia nada. O subtítulo atual — "Mostra o aparato de captura na tela de Treino" — não é falso, mas também não diz isso, e o objetivo 2 exige que o controle não prometa o que não faz.

- [ ] **Step 1: Write the failing test**

```kotlin
// em ProfileFormattingTest
@Test
fun `sem webhook o subtitulo diz que as capturas ficam no aparelho`() {
    assertTrue(collectModeSubtitle(uploaderEnabled = false).contains("no aparelho"))
}

@Test
fun `com webhook o subtitulo diz que as capturas sao enviadas`() {
    assertTrue(collectModeSubtitle(uploaderEnabled = true).contains("planilha"))
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.ui.screens.ProfileFormattingTest"`
Expected: FAIL com "unresolved reference: collectModeSubtitle".

- [ ] **Step 3: Implement `collectModeSubtitle` e usá-la no `RowToggle` do modo coleta**

Ao lado de `collectSealActive`, no fim de `ProfileScreen.kt`. Com uploader ligado, o texto diz que as capturas vão para a planilha de treino dos modelos; desligado, que o aparato aparece e as capturas ficam no aparelho.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest --tests "com.dancaai.app.ui.screens.ProfileFormattingTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/dancaai/app/ui/screens/ProfileScreen.kt app/src/test/java/com/dancaai/app/ui/screens/ProfileFormattingTest.kt
git commit -m "fix: subtitulo do modo coleta diz o que a build faz com as capturas"
```

---

### Task 10: Revisão de tela a tela e fechamento

**Files:**
- Modify: textos de interface nas telas, conforme os achados
- Modify: `CLAUDE.md` (seção de prioridades, que está defasada)
- Create: `docs/superpowers/plans/2026-12-04-revisao-telas.md` — lista de achados

- [ ] **Step 1: Passar tela por tela com critério escrito**

Onboarding, Home, Nova sessão, Treino (incluindo o que a `OverlayView` desenha), Resultado, Histórico, Detalhe de sessão e Perfil. Procurar: texto que revela vocabulário interno, estado vazio sem explicação, número sem unidade, controle sem efeito, rótulo que promete o que o app não faz, e a linha de versão do Perfil.

- [ ] **Step 2: Registrar os achados em duas listas**

`docs/superpowers/plans/2026-12-04-revisao-telas.md` com duas seções: **aplicados** (redação e estado vazio, que entram direto) e **decisões para o autor** (mudança de comportamento, que não entra sem resposta). A segunda lista já começa com o destino do `AngleCalculator` (Task 8, Step 2).

- [ ] **Step 3: Aplicar os ajustes de redação**

Só o que é texto e estado vazio. Nada de comportamento novo nesta task.

- [ ] **Step 4: Atualizar as prioridades do `CLAUDE.md`**

A seção está defasada: o modo coleta já tem interruptor no Perfil, execução de movimentos já está integrada com Livre e Desafio, o modelo de postura já está embarcado. Reescrever o estado real e o que sobrou: verificação em aparelho, publicação dos `.tflite` em `FelipeMDR/DancaAI-modelos`, pontuação calibrada com praticantes, benchmark de latência (A.1.4) e DTW (A.2.3).

- [ ] **Step 5: Suíte completa e APK**

Run: `./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL, todos os testes passando.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "docs: revisao de telas da versao final e estado real das prioridades"
```

---

## Verificação final

- `./gradlew testDebugUnitTest` — os 201 testes existentes mais os novos (≈ 25) passando.
- `./gradlew assembleDebug` — APK gerada, com os dois `.tflite` presentes em `app/src/main/assets/`.
- **Em aparelho, pelo autor:** `PostureFeatures → PostureModel → PostureAnalyzer` com o `postura.tflite` real (os testes JVM não carregam TFLite), guia de enquadramento com a janela nova, vibração no beat, metrônomo automático e o caminho de encerrar a sessão antes de a contagem terminar.
