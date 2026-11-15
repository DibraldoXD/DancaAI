# Sessão de demonstração do workshop — plano de implementação

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Deixar a tela de sessão com só o que o praticante usa, trocar o Desafio por um gerador sem fim guiado pela gramática do forró, e levar acertos e erros de movimento ao resultado e ao histórico.

**Architecture:** Duas classes puras novas em `analysis/movement` (`StepGrammar`, `ChallengeDirector`) substituem o `ChallengeSequence`; o `MovementViewModel` passa a costurá-las e ganha um portão que só julga depois que o metrônomo começa. O aparato de coleta na tela de Treino passa a depender de uma preferência (`collectModeEnabled`) exposta como interruptor no Perfil. O resultado ganha o quarto módulo, com três colunas novas no Room (versão 1 → 2).

**Tech Stack:** Kotlin 2.3.0, AGP 9.2.1, Compose, Room 2.8.4 (KSP), DataStore Preferences, MediaPipe Pose, TFLite. JUnit 4 para os testes de unidade.

**Spec:** `docs/superpowers/specs/2026-11-15-sessao-workshop-design.md`

## Global Constraints

- Prazo: apresentação em 16/11/2026. Escopo fechado; nenhuma refatoração oportunista.
- Ramo próprio `feature/sessao-workshop`, cortado de `feature/execucao-movimentos-main`. Sem commit direto na `main`.
- Conventional Commits (`feat:`, `fix:`, `refactor:`, `test:`). **Nunca** incluir linha `Co-Authored-By`.
- Sem injeção de dependência. ViewModel expõe `StateFlow`; lógica de domínio em classe pura e testável.
- Toda lógica de domínio nova tem teste JUnit antes de ser considerada pronta.
- Migração do Room é aditiva (`ALTER TABLE ADD COLUMN`). `fallbackToDestructiveMigration` está proibido: apagaria o histórico do aparelho.
- Nenhuma API de MediaPipe/AndroidX/Compose presumida — conferir contra `gradle/libs.versions.toml` e `app/build.gradle.kts`.
- Valores fixados pela especificação: primeiro passo pedido = Base 1; janela do classificador 4,5 s com salto 0,5 s (`MovementWindow.WINDOW_MS`/`HOP_MS`); contagem antes do metrônomo = 10 s (`COUNTDOWN_SECONDS`).
- Nomes de teste em português entre backticks, como o resto de `app/src/test`.
- Linha de base antes de começar: 156 testes, 0 falhas (`./gradlew testDebugUnitTest`).

## Review Focus

Classes de entrada que a especificação implica e que nenhum teste de tarefa
exerceria por conta própria. Cada linha tem o teste correspondente anexado à
tarefa que detém o código.

1. **Sessão em Desafio encerrada antes de o metrônomo começar** — nada foi julgado, acertos e erros são 0, mas o modo gravado é Desafio. O cartão tem de dizer que nenhum passo foi reconhecido, não `0%`, que se leria como desempenho péssimo. → teste na Tarefa 7.
2. **Sessão gravada antes da migração** — as três colunas novas vêm no valor padrão (`''`, 0, 0). O cartão tem de cair no `—`, e não inventar um `0%` retroativo para toda a história do aparelho. → teste na Tarefa 7.
3. **Primeira emissão do DataStore ainda em voo** — enquanto a preferência não chegou, o modo coleta é desconhecido. Tem de valer desligado, nunca piscar código de participante na tela. → teste na Tarefa 5.
4. **`.tflite` ausente em modo Desafio** — nenhuma decisão chega nunca. A tela tem de dizer que o modelo não está instalado, e não ficar pedindo Base 1 para sempre. → teste na Tarefa 4.
5. **Pessoa fora do quadro a sessão inteira** — `poseFrames` 0 e movimentos 0 em Desafio depois do metrônomo. O aviso de sessão vazia tem de aparecer em vez de quatro cartões zerados. → teste na Tarefa 7.

---

## Tarefa 0: Ramo de trabalho

- [ ] **Step 1: Criar o ramo a partir do estado atual**

```bash
git switch -c feature/sessao-workshop
```

- [ ] **Step 2: Confirmar que a linha de base está verde**

Run: `./gradlew testDebugUnitTest --console=plain`
Expected: BUILD SUCCESSFUL, 156 testes, 0 falhas.

- [ ] **Step 3: Commit do design**

```bash
git add docs/superpowers/specs/2026-11-15-sessao-workshop-design.md docs/superpowers/plans/2026-11-15-sessao-workshop.md
git commit -m "docs: desenho e plano da sessao de demonstracao do workshop"
```

---

## Tarefa 1: Gramática dos passos

**Files:**
- Create: `app/src/main/java/com/dancaai/app/analysis/movement/StepGrammar.kt`
- Test: `app/src/test/java/com/dancaai/app/analysis/movement/StepGrammarTest.kt`

**Interfaces:**
- Consumes: `DanceStep` de `analysis/movement/MovementVote.kt`.
- Produces:
  ```kotlin
  object StepGrammar {
      val FIRST: DanceStep = DanceStep.BASE_1
      fun successorsOf(step: DanceStep): List<DanceStep>
      fun draw(from: DanceStep, avoid: DanceStep? = null, random: Random = Random.Default): DanceStep
  }
  ```
  `draw` devolve um sucessor de `from`; havendo mais de um, nunca devolve `avoid`.

- [ ] **Step 1: Escrever os testes que falham**

```kotlin
class StepGrammarTest {

    private val semente = Random(20261116)

    @Test
    fun `nenhum passo e sucessor de si mesmo`() {
        // É isto que garante que o pedido sempre difere do passo que a pessoa
        // acabou de fazer, e é o que impede o Desafio de travar.
        for (passo in DanceStep.entries) {
            assertFalse(passo.name, StepGrammar.successorsOf(passo).contains(passo))
        }
    }

    @Test
    fun `a tabela de transicoes e a que o praticante descreveu`() {
        assertEquals(
            listOf(DanceStep.BASE_2, DanceStep.GIRO_INVERTIDO, DanceStep.BALANCO),
            StepGrammar.successorsOf(DanceStep.BASE_1),
        )
        assertEquals(
            listOf(DanceStep.BASE_1, DanceStep.ABERTURA, DanceStep.BALANCO),
            StepGrammar.successorsOf(DanceStep.BASE_2),
        )
        assertEquals(
            listOf(DanceStep.GIRO_LINHA, DanceStep.BASE_2),
            StepGrammar.successorsOf(DanceStep.ABERTURA),
        )
        assertEquals(listOf(DanceStep.BASE_1), StepGrammar.successorsOf(DanceStep.GIRO_INVERTIDO))
        assertEquals(listOf(DanceStep.ABERTURA), StepGrammar.successorsOf(DanceStep.GIRO_LINHA))
        assertEquals(
            listOf(DanceStep.BASE_1, DanceStep.BASE_2),
            StepGrammar.successorsOf(DanceStep.BALANCO),
        )
    }

    @Test
    fun `todo sorteio cai num sucessor legal`() {
        for (passo in DanceStep.entries) {
            repeat(200) {
                val sorteado = StepGrammar.draw(from = passo, random = semente)
                assertTrue(
                    "$passo -> $sorteado",
                    StepGrammar.successorsOf(passo).contains(sorteado),
                )
            }
        }
    }

    @Test
    fun `os dois giros nunca se encadeiam`() {
        // Sempre há uma base entre duas figuras: é o respiro que o classificador
        // precisa entre abertura e giro em linha, o par que ele separa pior.
        val figuras = setOf(DanceStep.GIRO_INVERTIDO, DanceStep.GIRO_LINHA)
        for (figura in figuras) {
            assertTrue(StepGrammar.successorsOf(figura).none { it in figuras })
        }
    }

    @Test
    fun `o sorteio evita o passo anterior quando ha alternativa`() {
        repeat(200) {
            val sorteado = StepGrammar.draw(
                from = DanceStep.BASE_1,
                avoid = DanceStep.BASE_2,
                random = semente,
            )
            assertNotEquals(DanceStep.BASE_2, sorteado)
        }
    }

    @Test
    fun `com sucessor unico o passo a evitar sai mesmo assim`() {
        // Do giro invertido só há a Base 1. Evitar aqui seria não ter saída.
        assertEquals(
            DanceStep.BASE_1,
            StepGrammar.draw(
                from = DanceStep.GIRO_INVERTIDO,
                avoid = DanceStep.BASE_1,
                random = semente,
            ),
        )
    }
}
```

- [ ] **Step 2: Rodar e confirmar que falha**

Run: `./gradlew testDebugUnitTest --tests "*StepGrammarTest*" --console=plain`
Expected: FAIL com erro de compilação — `StepGrammar` não existe.

- [ ] **Step 3: Implementar `StepGrammar` em `analysis/movement/StepGrammar.kt`**

A tabela é um `Map<DanceStep, List<DanceStep>>` privado, na ordem exata que o teste afirma. `draw` filtra `avoid` e, se a lista filtrada ficar vazia, sorteia sobre a lista completa.

- [ ] **Step 4: Rodar e confirmar que passa**

Run: `./gradlew testDebugUnitTest --tests "*StepGrammarTest*" --console=plain`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/dancaai/app/analysis/movement/StepGrammar.kt app/src/test/java/com/dancaai/app/analysis/movement/StepGrammarTest.kt
git commit -m "feat: gramatica de transicoes dos passos de forro"
```

---

## Tarefa 2: `ChallengeDirector`

**Files:**
- Create: `app/src/main/java/com/dancaai/app/analysis/movement/ChallengeDirector.kt`
- Test: `app/src/test/java/com/dancaai/app/analysis/movement/ChallengeDirectorTest.kt`
- Delete: `app/src/main/java/com/dancaai/app/analysis/movement/ChallengeSequence.kt`
- Delete: `app/src/test/java/com/dancaai/app/analysis/movement/ChallengeSequenceTest.kt`

**Interfaces:**
- Consumes: `StepGrammar` (Tarefa 1), `DanceStep`.
- Produces:
  ```kotlin
  class ChallengeDirector(private val random: Random = Random.Default) {
      val prompt: DanceStep        // começa em StepGrammar.FIRST
      val current: DanceStep?      // null até a primeira decisão contabilizada
      val hits: Int
      val misses: Int

      sealed interface Outcome {
          data object Waiting : Outcome
          data class Hit(val step: DanceStep) : Outcome
          data class Miss(val expected: DanceStep, val actual: DanceStep) : Outcome
      }

      fun onDecision(decided: DanceStep?): Outcome
      fun reset()
  }
  ```

A exclusão do `ChallengeSequence` faz parte desta tarefa: nada mais o usa depois que o `MovementViewModel` troca de motor na Tarefa 4, e deixá-lo no repositório deixaria dois modos de desafio, um deles morto.

- [ ] **Step 1: Escrever os testes que falham**

```kotlin
class ChallengeDirectorTest {

    private fun director() = ChallengeDirector(Random(20261116))

    @Test
    fun `o primeiro passo pedido e a base 1`() {
        // "Começa sempre na Base 1" ao pé da letra: a base é pedida, não presumida.
        val d = director()
        assertEquals(DanceStep.BASE_1, d.prompt)
        assertNull(d.current)
    }

    @Test
    fun `acerto conta e passa a pedir um sucessor do passo feito`() {
        val d = director()
        val r = d.onDecision(DanceStep.BASE_1)

        assertEquals(ChallengeDirector.Outcome.Hit(DanceStep.BASE_1), r)
        assertEquals(1, d.hits)
        assertEquals(DanceStep.BASE_1, d.current)
        assertTrue(StepGrammar.successorsOf(DanceStep.BASE_1).contains(d.prompt))
    }

    @Test
    fun `o mesmo passo repetido em janelas seguidas conta uma vez`() {
        // O classificador decide a cada 0,5 s e um passo leva 2,5 a 4,0 s.
        val d = director()
        d.onDecision(DanceStep.BASE_1)
        val pedido = d.prompt

        assertEquals(ChallengeDirector.Outcome.Waiting, d.onDecision(DanceStep.BASE_1))
        assertEquals(ChallengeDirector.Outcome.Waiting, d.onDecision(DanceStep.BASE_1))
        assertEquals(1, d.hits)
        assertEquals(0, d.misses)
        assertEquals(pedido, d.prompt)
    }

    @Test
    fun `indecisao nao conta como erro e solta a trava`() {
        val d = director()
        d.onDecision(DanceStep.BASE_1)
        val pedido = d.prompt

        assertEquals(ChallengeDirector.Outcome.Waiting, d.onDecision(null))
        assertEquals(0, d.misses)
        assertEquals(pedido, d.prompt)
        // trava solta: a mesma Base 1 de novo volta a ser tentativa
        assertTrue(d.onDecision(DanceStep.BASE_1) is ChallengeDirector.Outcome.Miss)
    }

    @Test
    fun `passo inesperado conta erro e o pedido passa a sair dele`() {
        // Segue o dançarino: re-sorteia a partir do que ela fez de fato.
        val d = director()
        val r = d.onDecision(DanceStep.ABERTURA)

        assertEquals(
            ChallengeDirector.Outcome.Miss(expected = DanceStep.BASE_1, actual = DanceStep.ABERTURA),
            r,
        )
        assertEquals(1, d.misses)
        assertEquals(DanceStep.ABERTURA, d.current)
        assertTrue(StepGrammar.successorsOf(DanceStep.ABERTURA).contains(d.prompt))
    }

    @Test
    fun `mil decisoes aleatorias nunca produzem pedido ilegal nem travam`() {
        // O anti-objetivo é alguém travada com a plateia olhando. Esta é a prova
        // de que a sessão de 5 minutos não tem estado terminal.
        val d = director()
        val sorteio = Random(7)
        repeat(1000) {
            val anterior = d.current
            d.onDecision(DanceStep.entries.random(sorteio))
            assertNotEquals(d.current, d.prompt)
            d.current?.let { atual ->
                assertTrue(StepGrammar.successorsOf(atual).contains(d.prompt))
            }
            if (anterior != null) assertNotNull(d.current)
        }
    }

    @Test
    fun `reset volta a pedir a base 1`() {
        val d = director()
        d.onDecision(DanceStep.ABERTURA)
        d.reset()

        assertEquals(DanceStep.BASE_1, d.prompt)
        assertNull(d.current)
        assertEquals(0, d.hits)
        assertEquals(0, d.misses)
    }
}
```

- [ ] **Step 2: Rodar e confirmar que falha**

Run: `./gradlew testDebugUnitTest --tests "*ChallengeDirectorTest*" --console=plain`
Expected: FAIL com erro de compilação — `ChallengeDirector` não existe.

- [ ] **Step 3: Implementar `ChallengeDirector`**

Guarda `lastCounted: DanceStep?`. `onDecision`: decisão nula zera `lastCounted` e devolve `Waiting`; decisão igual a `lastCounted` devolve `Waiting`; nos outros casos grava `lastCounted`, incrementa acerto ou erro, move `current` para o passo decidido e re-sorteia `prompt` com `StepGrammar.draw(from = current, avoid = <o current anterior>, random = random)`. O `Miss` reporta o pedido de antes do re-sorteio.

- [ ] **Step 4: Rodar e confirmar que passa**

Run: `./gradlew testDebugUnitTest --tests "*ChallengeDirectorTest*" --console=plain`
Expected: PASS.

- [ ] **Step 5: Apagar o motor antigo e confirmar a suíte**

```bash
git rm app/src/main/java/com/dancaai/app/analysis/movement/ChallengeSequence.kt app/src/test/java/com/dancaai/app/analysis/movement/ChallengeSequenceTest.kt
```

Run: `./gradlew testDebugUnitTest --console=plain`
Expected: FAIL na compilação do `MovementViewModel`, que ainda usa `ChallengeSequence`. É esperado e some na Tarefa 4 — não remendar aqui.

- [ ] **Step 6: Commit**

```bash
git add -A app/src/main/java/com/dancaai/app/analysis/movement app/src/test/java/com/dancaai/app/analysis/movement
git commit -m "feat: ChallengeDirector com desafio sem fim e segue-o-dancarino"
```

---

## Tarefa 3: Modo de movimento na configuração da sessão

**Files:**
- Create: `app/src/main/java/com/dancaai/app/analysis/movement/MovementMode.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/movement/MovementViewModel.kt` (remove o `enum class MovementMode` do topo)
- Modify: `app/src/main/java/com/dancaai/app/data/model/SessionConfig.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/SessionScreen.kt:130` (nova seção depois de "Duração")
- Create (teste): `app/src/test/java/com/dancaai/app/data/model/SessionConfigTest.kt`

**Interfaces:**
- Produces: `enum class MovementMode { LIVRE, DESAFIO }` em `analysis.movement`; `SessionConfig.movementMode: MovementMode = MovementMode.LIVRE`.

O enum sai de `ui.movement` para `analysis.movement` porque `data.model.SessionConfig` passa a referenciá-lo, e `data` não deve depender de `ui`.

O padrão é **Livre**, de propósito: pontuar alguém que só queria experimentar é pior que um toque a mais na tela de Nova sessão, onde o operador já está escolhendo BPM e duração.

- [ ] **Step 1: Escrever o teste que falha**

```kotlin
@Test
fun `sessao nasce em modo livre`() {
    assertEquals(MovementMode.LIVRE, SessionConfig().movementMode)
}
```

- [ ] **Step 2: Rodar e confirmar que falha**

Run: `./gradlew testDebugUnitTest --tests "*SessionConfigTest*" --console=plain`
Expected: FAIL com erro de compilação.

- [ ] **Step 3: Mover o enum e acrescentar o campo**

Criar `MovementMode.kt` em `analysis.movement` com o enum e um `display: String` ("Livre", "Desafio"); apagar a declaração em `MovementViewModel.kt` e corrigir os imports em `MovementHud.kt` e `MovementViewModel.kt`. Acrescentar `movementMode` a `SessionConfig`.

- [ ] **Step 4: Acrescentar a seção "Modo" na Nova sessão**

Em `SessionScreen.kt`, depois do bloco "Duração" (linha ~130), um `SectionLabel("Modo")` e um `Row` com dois `DcaChip` — assinatura `DcaChip(label, active, onClick, modifier, leading)` — chamando `onConfigChange { it.copy(movementMode = …) }`. Uma linha de legenda abaixo diz o que cada modo faz, no estilo das outras seções.

- [ ] **Step 5: Rodar e confirmar que passa**

Run: `./gradlew testDebugUnitTest --tests "*SessionConfigTest*" --console=plain`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat: modo Livre ou Desafio escolhido na tela de Nova sessao"
```

---

## Tarefa 4: `MovementViewModel` com o motor novo e portão do metrônomo

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/ui/movement/MovementViewModel.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/movement/MovementHud.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/TrainingScreen.kt:280-281,503,595-601`
- Test: `app/src/test/java/com/dancaai/app/ui/movement/MovementUiStateTest.kt`

**Interfaces:**
- Consumes: `ChallengeDirector` (Tarefa 2), `MovementMode` (Tarefa 3).
- Produces:
  ```kotlin
  data class MovementUiState(
      val mode: MovementMode = MovementMode.LIVRE,
      val modelAvailable: Boolean = false,
      val judging: Boolean = false,       // false até o metrônomo começar
      val detectedStep: DanceStep? = null,
      val confidence: Float = 0f,
      val agreement: Float = 0f,
      val windowsSeen: Int = 0,
      val prompt: DanceStep? = null,      // só em Desafio
      val hits: Int = 0,
      val misses: Int = 0,
      val lastOutcome: Outcome? = null,
  )
  fun setMode(mode: MovementMode)
  fun setJudging(enabled: Boolean)
  fun onPose(sample: PoseSample)
  ```
  Saem de `MovementUiState`: `expectedStep`, `sequence`, `sequencePosition`, `challengeComplete`. Sai do ViewModel: `restartChallenge`.

- [ ] **Step 1: Escrever os testes que falham**

```kotlin
class MovementUiStateTest {

    @Test
    fun `antes do metronomo o pedido nao aparece mesmo ja sorteado`() {
        // As primeiras janelas descrevem alguém tocando no ▶ e andando de costas
        // para caber no quadro. Nada do que elas decidirem pode entrar no placar.
        val s = MovementUiState(
            mode = MovementMode.DESAFIO, modelAvailable = true,
            judging = false, prompt = DanceStep.BASE_1,
        )
        assertFalse(s.showsPrompt)
    }

    @Test
    fun `modo livre nunca mostra pedido`() {
        val s = MovementUiState(
            mode = MovementMode.LIVRE, modelAvailable = true,
            judging = true, prompt = DanceStep.BASE_1,
        )
        assertFalse(s.showsPrompt)
    }

    @Test
    fun `modelo ausente ganha precedencia sobre o pedido`() {
        // Sem .tflite nenhuma decisão chega nunca; a tela tem de dizer isso em
        // vez de pedir Base 1 para sempre.
        val s = MovementUiState(
            mode = MovementMode.DESAFIO, modelAvailable = false,
            judging = true, prompt = DanceStep.BASE_1,
        )
        assertFalse(s.showsPrompt)
    }

    @Test
    fun `pedido aparece com modelo presente e julgamento ligado`() {
        val s = MovementUiState(
            mode = MovementMode.DESAFIO, modelAvailable = true,
            judging = true, prompt = DanceStep.BASE_1,
        )
        assertTrue(s.showsPrompt)
    }
}
```

- [ ] **Step 2: Rodar e confirmar que falha**

Run: `./gradlew testDebugUnitTest --tests "*MovementUiStateTest*" --console=plain`
Expected: FAIL com erro de compilação.

- [ ] **Step 3: Reescrever o ViewModel sobre o `ChallengeDirector`**

Trocar `ChallengeSequence` por `ChallengeDirector`; `onPose` só alimenta janela e voto quando `judging` é verdadeiro e o modo é Desafio (em Livre segue reconhecendo sem pontuar); `setJudging(false)` zera voto, janela e director. `MovementUiState` ganha `showsPrompt: Boolean` derivado — `mode == DESAFIO && modelAvailable && judging && prompt != null`.

- [ ] **Step 4: Refazer o HUD**

Em `MovementHud.kt`: remover os dois `DcaChip` de modo, `SequenceDots` e o parâmetro `onRestart`. Em Desafio mostrar "FAÇA AGORA", o passo pedido em destaque, numa linha menor o passo que o app está lendo (`detectedStep`) e o placar `✓ n · ✗ n`; sem julgar, "Aguardando o metrônomo". A linha do passo lido é o que impede a tela de ficar morta quando alguém insiste no mesmo passo — ver a especificação.

- [ ] **Step 5: Ligar o portão na tela de Treino**

Em `TrainingScreen.kt`: `LaunchedEffect(config.movementMode) { movementViewModel.setMode(config.movementMode) }` e `LaunchedEffect(metronomePlaying) { movementViewModel.setJudging(metronomePlaying) }`; a chamada de `MovementHud` perde `onModeChange` e `onRestart`.

- [ ] **Step 6: Rodar a suíte inteira**

Run: `./gradlew testDebugUnitTest --console=plain`
Expected: BUILD SUCCESSFUL — a quebra deixada na Tarefa 2 desaparece aqui.

- [ ] **Step 7: Commit**

```bash
git add -A
git commit -m "feat: Desafio sem fim no HUD, julgado so depois do metronomo"
```

---

## Tarefa 5: Modo coleta — preferência, interruptor e selo de privacidade

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/data/local/UserPreferences.kt`
- Modify: `app/src/main/java/com/dancaai/app/data/SessionRepository.kt:103-110`
- Modify: `app/src/main/java/com/dancaai/app/data/model/ProfileSummary.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/profile/ProfileViewModel.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/ProfileScreen.kt:103-145`
- Test: `app/src/test/java/com/dancaai/app/ui/screens/ProfileFormattingTest.kt`

**Interfaces:**
- Produces: `UserSettings.collectModeEnabled: Boolean = false`; `UserPreferences.setCollectModeEnabled(enabled: Boolean)`; `SessionRepository.setCollectModeEnabled(enabled: Boolean)`; `ProfileSummary.collectModeEnabled`; `ProfileViewModel.setCollectModeEnabled`. E a função pura do selo:
  ```kotlin
  internal fun collectSealActive(uploaderEnabled: Boolean, collectMode: Boolean): Boolean
  ```

- [ ] **Step 1: Escrever os testes que falham**

```kotlin
@Test
fun `preferencia ausente vale modo coleta desligado`() {
    // Enquanto a primeira emissão do DataStore não chega, o padrão tem de ser
    // desligado: um default ligado piscaria código de participante na tela.
    assertFalse(UserSettings().collectModeEnabled)
}

@Test
fun `selo de coleta so acende com planilha configurada e modo ligado`() {
    assertTrue(collectSealActive(uploaderEnabled = true, collectMode = true))
    assertFalse(collectSealActive(uploaderEnabled = true, collectMode = false))
    assertFalse(collectSealActive(uploaderEnabled = false, collectMode = true))
    assertFalse(collectSealActive(uploaderEnabled = false, collectMode = false))
}
```

- [ ] **Step 2: Rodar e confirmar que falha**

Run: `./gradlew testDebugUnitTest --tests "*ProfileFormattingTest*" --console=plain`
Expected: FAIL com erro de compilação.

- [ ] **Step 3: Acrescentar a preferência**

`KEY_COLLECT_MODE = booleanPreferencesKey("collect_mode")`, campo em `UserSettings` com padrão `false`, `setCollectModeEnabled` no mesmo formato dos outros setters, e a travessia por `SessionRepository`, `ProfileSummary` e `ProfileViewModel`.

- [ ] **Step 4: Acrescentar o interruptor e corrigir o selo**

Em `ProfileScreen.kt`, um `Group("Coleta de dados")` com um `RowToggle` — assinatura `RowToggle(icon, label, sub, checked, onChange)` — rotulado "Modo coleta", explicando que mostra o aparato de captura na tela de Treino. O `if (SheetsUploader.enabled)` do grupo "Privacidade" e o rodapé de versão passam a usar `collectSealActive(...)`.

- [ ] **Step 5: Rodar e confirmar que passa**

Run: `./gradlew testDebugUnitTest --console=plain`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat: interruptor de modo coleta no Perfil e selo de privacidade honesto"
```

---

## Tarefa 6: Tela de Treino sem o aparato de coleta

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/ui/training/TrainingViewModel.kt`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/TrainingScreen.kt` (`endSession`/`finish` ~257-290; rodapé ~595-650; overlays ~690-700)

**Interfaces:**
- Consumes: `SessionRepository.settings` (Tarefa 5).
- Produces: `TrainingViewModel.collectMode: StateFlow<Boolean>` — `false` enquanto a preferência não chegou.

- [ ] **Step 1: Expor o modo coleta no ViewModel**

`collectMode` por `repository.settings.map { it.collectModeEnabled }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)`. O valor inicial `false` é deliberado: ver a classe de entrada 3 do Review Focus.

- [ ] **Step 2: Esconder o aparato**

Com `collectMode` falso, não compor: `CaptureLabelPill`, `MovementRecordButton`, o `Row` com `RegisterButton` e `ContinuousCaptureButton`, e o `CaptureLabelPicker`. `finish()` passa a chamar `endSession()` direto quando o modo está desligado, sem abrir o `DebugResultsOverlay`.

- [ ] **Step 3: Reordenar o rodapé**

A especificação fixa a ordem, de cima para baixo: passo pedido com o placar,
veredito de ritmo, veredito de postura, metrônomo, encerrar. Hoje o
`MovementHud` vem em terceiro, depois de ritmo e postura — numa sessão de
Desafio o que a pessoa precisa ler primeiro é o que fazer agora.

- [ ] **Step 4: Fazer o envio de desempenho depender do modo coleta**

Em `endSession()`, o `SheetsUploader.uploadDetached(...)` do `PerformanceMeter` passa a acontecer só com o modo coleta ligado. O `Log.i("Desempenho", …)` continua incondicional — é o que permite ler FPS e latência pelo logcat sem ligar a coleta.

- [ ] **Step 5: Compilar**

Run: `./gradlew assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 6: Commit**

```bash
git add -A
git commit -m "feat: Treino sem aparato de coleta e sem envio fora do modo coleta"
```

---

## Tarefa 7: Movimentos no resultado e migração do Room

**Files:**
- Modify: `app/src/main/java/com/dancaai/app/data/model/SessionMetrics.kt`
- Modify: `app/src/main/java/com/dancaai/app/analysis/SessionAccumulator.kt`
- Modify: `app/src/main/java/com/dancaai/app/data/local/SessionEntity.kt`
- Modify: `app/src/main/java/com/dancaai/app/data/local/DancaDatabase.kt`
- Modify: `app/src/main/java/com/dancaai/app/data/SessionRepository.kt:59-84` e o `toSession()`
- Modify: `app/src/main/java/com/dancaai/app/ui/components/SessionMetrics.kt:128-136`
- Modify: `app/src/main/java/com/dancaai/app/ui/screens/TrainingScreen.kt` (alimentar o acumulador)
- Test: `app/src/test/java/com/dancaai/app/analysis/SessionAccumulatorTest.kt`

**Interfaces:**
- Consumes: `MovementMode` (Tarefa 3), estado do `MovementViewModel` (Tarefa 4).
- Produces:
  ```kotlin
  // SessionMetrics
  val movementMode: MovementMode? = null
  val movementHits: Int = 0
  val movementMisses: Int = 0
  val totalMovements: Int                 // hits + misses
  val movementHitRatio: Float?            // null quando totalMovements == 0
  // SessionAccumulator
  fun onMovement(mode: MovementMode, hits: Int, misses: Int)
  // SessionEntity
  val movementMode: String = ""
  val movementHits: Int = 0
  val movementMisses: Int = 0
  // DancaDatabase
  val MIGRATION_1_2: Migration
  ```
  `onMovement` substitui, não soma — o estado do Desafio já é acumulado, igual a `onWeight`.

- [ ] **Step 1: Escrever os testes que falham**

```kotlin
@Test
fun `movimentos chegam ao snapshot`() {
    accumulator.onMovement(MovementMode.DESAFIO, hits = 7, misses = 3)
    val m = accumulator.snapshot()

    assertEquals(MovementMode.DESAFIO, m.movementMode)
    assertEquals(10, m.totalMovements)
    assertEquals(0.7f, m.movementHitRatio!!, 0.0001f)
}

@Test
fun `onMovement substitui em vez de somar`() {
    // O director acumula; somar contaria a mesma sequência a cada frame.
    accumulator.onMovement(MovementMode.DESAFIO, hits = 1, misses = 0)
    accumulator.onMovement(MovementMode.DESAFIO, hits = 2, misses = 1)

    assertEquals(3, accumulator.snapshot().totalMovements)
}

@Test
fun `desafio encerrado antes do metronomo nao produz razao`() {
    // Review Focus 1: nada julgado não é 0% de acerto.
    accumulator.onMovement(MovementMode.DESAFIO, hits = 0, misses = 0)

    assertNull(accumulator.snapshot().movementHitRatio)
}

@Test
fun `sessao anterior a migracao nao produz razao de movimento`() {
    // Review Focus 2: as colunas novas vêm no padrão; o cartão tem de cair no "—".
    val m = SessionMetrics()

    assertNull(m.movementMode)
    assertNull(m.movementHitRatio)
}

@Test
fun `sessao sem pose e sem movimento continua vazia`() {
    // Review Focus 5: pessoa fora do quadro a sessão inteira.
    accumulator.onMovement(MovementMode.DESAFIO, hits = 0, misses = 0)

    assertTrue(accumulator.snapshot().isEmpty)
}
```

- [ ] **Step 2: Rodar e confirmar que falha**

Run: `./gradlew testDebugUnitTest --tests "*SessionAccumulatorTest*" --console=plain`
Expected: FAIL com erro de compilação.

- [ ] **Step 3: Acrescentar os campos e o acumulador**

`SessionMetrics` ganha os três campos e os dois derivados; `isEmpty` continua a não considerar movimento zerado como medição. `SessionAccumulator.onMovement` guarda modo, acertos e erros por substituição, e `reset()` os limpa.

- [ ] **Step 4: Subir o banco para a versão 2**

`SessionEntity` ganha as três colunas com padrão. `DancaDatabase` vai a `version = 2` e o `databaseBuilder` recebe `.addMigrations(MIGRATION_1_2)`, com a migração fazendo três `ALTER TABLE sessions ADD COLUMN` — `movementMode TEXT NOT NULL DEFAULT ''`, `movementHits INTEGER NOT NULL DEFAULT 0`, `movementMisses INTEGER NOT NULL DEFAULT 0`. Nada de `fallbackToDestructiveMigration`.

- [ ] **Step 5: Ligar as duas pontas**

`SessionRepository.saveSession` grava as três colunas; o `toSession()` as lê de volta para `SessionMetrics`, com `movementMode` nulo quando a string está vazia. Em `TrainingScreen`, o estado do `MovementViewModel` alimenta `accumulator.onMovement(...)` no mesmo lugar em que a postura e o peso alimentam o seu.

- [ ] **Step 6: Preencher o cartão Movimentos**

Em `ui/components/SessionMetrics.kt`, o `ModuleCard` de Movimentos deixa `value = "—"` fixo e passa a mostrar `metrics.movementHitRatio.asPercent()` com `detail` de `"<hits> de <total> passos"`. Quando a razão é nula, `—` com o motivo: modo Livre, ou nenhum passo reconhecido. O `deltaPp` usa `pointsDelta(metrics.movementHitRatio, previous?.movementHitRatio)`, como os outros três.

- [ ] **Step 7: Rodar a suíte e compilar**

Run: `./gradlew testDebugUnitTest assembleDebug --console=plain`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 8: Commit**

```bash
git add -A
git commit -m "feat: acertos e erros de movimento no resultado e no historico"
```

---

## Tarefa 8: Validação no aparelho

Nenhum teste de unidade cobre o que importa aqui: a demonstração acontece com um corpo na frente de uma câmera.

- [ ] **Step 1: Instalar no aparelho físico**

Run: `./gradlew installDebug --console=plain`
Expected: BUILD SUCCESSFUL. Pose estimation não roda em emulador — o aviso "Detecção de pose indisponível" significa aparelho errado, não defeito.

- [ ] **Step 2: Conferir a tela limpa**

Com o modo coleta desligado, a tela de Treino não mostra pílula de rótulo, "Gravar movimento", "Registrar" nem "Contínua", e encerrar vai direto ao Resultado, sem o painel de coordenadas.

- [ ] **Step 3: Conferir o Desafio de ponta a ponta**

Sessão de 5 min em Desafio: antes do ▶, "Aguardando o metrônomo" e nenhum pedido. Depois da contagem de 10 s, o primeiro pedido é Base 1. Executar Base 1, Base 2, Abertura, Giro em linha e confirmar que o pedido seguinte respeita a gramática. Fazer deliberadamente um passo errado e confirmar que o pedido re-sorteia a partir dele em vez de insistir.

- [ ] **Step 4: Conferir o resultado**

O cartão Movimentos mostra proporção e contagem, e os outros três continuam preenchidos. Repetir em modo Livre e confirmar que o cartão mostra `—` com o motivo, não `0%`.

- [ ] **Step 5: Conferir que o histórico sobreviveu**

O Perfil mostra a mesma contagem de sessões de antes da migração, e abrir uma sessão antiga no Histórico não quebra.

- [ ] **Step 6: Commit de qualquer correção encontrada**

```bash
git add -A
git commit -m "fix: <o que o aparelho mostrou>"
```
