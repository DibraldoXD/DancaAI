package com.dancaai.app.movement

import android.app.Application
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dancaai.app.analysis.movement.DanceStep
import com.dancaai.app.analysis.movement.MovementClassifier
import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.analysis.movement.Point3
import com.dancaai.app.analysis.movement.PoseSample
import com.dancaai.app.analysis.movement.StepGrammar
import com.dancaai.app.ui.movement.MovementViewModel
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.InputStream

/**
 * Uma pessoa simulada dançando na frente do app.
 *
 * Reproduz as gravações reais da planilha de coleta dentro do pipeline embarcado
 * de verdade: o [MovementViewModel] que a tela de Treino usa, com a janela de
 * 4,5 s, o classificador TFLite, o voto majoritário e o `ChallengeDirector`. O que
 * falta em relação a uma sessão real é só a câmera e o MediaPipe — as trajetórias
 * entram já como pontos corporais, na cadência de 10 Hz em que foram gravadas.
 *
 * Por que é instrumentado
 * ───────────────────────
 * O interpretador TFLite só existe em Android. Um teste de JVM teria de trocar o
 * modelo por um dublê, e aí não estaria testando o que o praticante encontra.
 *
 * O que este teste NÃO prova
 * ──────────────────────────
 * O modelo foi treinado sobre estas mesmas gravações, então a taxa de acerto
 * medida aqui é teto, não estimativa de campo — a validação honesta entre
 * participantes está em `training/movement_classifier/` (0,941). O que o teste
 * mede é o comportamento do modo Desafio em cima de um classificador que acerta:
 * se a sessão anda, quanto demora cada pedido, e o que acontece nas transições
 * entre um passo e outro, que nenhuma gravação isolada contém.
 *
 * A troca de passo é instantânea: a pessoa simulada sai do fim de uma gravação
 * para o começo de outra, sem o passo de ligação que um corpo faria. A janela que
 * atravessa a emenda vê um salto, e isso é pessimista para a transição.
 *
 * Fixture e modelo fora do repositório
 * ────────────────────────────────────
 * `movement_recordings.csv` é gerado por
 * `training/movement_classifier/export_test_fixture.py` e, como o `.tflite`, não
 * é versionado: são pontos corporais de participantes num repositório público.
 * Sem um dos dois o teste se declara pulado.
 */
@RunWith(AndroidJUnit4::class)
class DesafioReplayTest {

    private data class Recording(
        val id: String,
        val participant: String,
        val step: DanceStep,
        /** `timeMs` aqui é o tempo decorrido dentro da gravação. */
        val samples: List<PoseSample>,
    )

    private data class Attempt(
        val prompt: DanceStep,
        val hit: Boolean,
        val read: DanceStep?,
        val tookMs: Long,
    )

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var recordings: List<Recording>

    /** Participantes que gravaram os 6 passos — só eles conseguem seguir qualquer pedido. */
    private val completeParticipants: List<String>
        get() = recordings.groupBy { it.participant }
            .filterValues { recs -> recs.map { it.step }.toSet().size == DanceStep.entries.size }
            .keys.sorted()

    @Before
    fun carregar() {
        val appAssets = instrumentation.targetContext.assets
        assumeTrue(
            "movement_classifier.tflite ausente dos assets do app",
            appAssets.list("").orEmpty().contains(MovementClassifier.ASSET_NAME),
        )
        val testAssets = instrumentation.context.assets
        assumeTrue(
            "$FIXTURE ausente — gere com training/movement_classifier/export_test_fixture.py",
            testAssets.list("").orEmpty().contains(FIXTURE),
        )
        recordings = testAssets.open(FIXTURE).use(::parse)
    }

    @Test
    fun cada_gravacao_sozinha_e_lida_como_o_passo_gravado() {
        // Linha de base: se o pipeline embarcado não reconhece nem a gravação
        // isolada, nada do que o Desafio fizer em cima dele significa alguma coisa.
        val vm = newViewModel(MovementMode.LIVRE)
        val dancer = SimulatedDancer(vm)
        val porPasso = mutableMapOf<DanceStep, MutableList<Boolean>>()

        for (rec in recordings) {
            // trocar de modo e voltar zera janela e voto entre uma gravação e outra
            vm.setMode(MovementMode.DESAFIO)
            vm.setMode(MovementMode.LIVRE)
            val votos = mutableMapOf<DanceStep, Int>()
            dancer.performOnce(rec) {
                vm.state.value.detectedStep?.let { votos[it] = (votos[it] ?: 0) + 1 }
            }
            val lido = votos.maxByOrNull { it.value }?.key
            porPasso.getOrPut(rec.step) { mutableListOf() } += (lido == rec.step)
            if (lido != rec.step) report("  ${rec.id}: lido como ${lido?.display ?: "nada"}")
        }

        report("LINHA DE BASE — gravação isolada, modo Livre")
        for (step in DanceStep.entries) {
            val r = porPasso[step].orEmpty()
            report("  %-16s %d de %d".format(step.display, r.count { it }, r.size))
        }
        val acertos = porPasso.values.sumOf { l -> l.count { it } }
        report("  total: $acertos de ${recordings.size}")

        assertTrue(
            "pipeline embarcado leu só $acertos de ${recordings.size} gravações",
            acertos >= recordings.size * MIN_BASELINE_ACCURACY,
        )
    }

    @Test
    fun quem_segue_o_pedido_danca_cinco_minutos_sem_travar() {
        report("DESAFIO — pessoa que executa o passo pedido, 5 min por participante")
        var totalHits = 0
        var totalMisses = 0
        var longestStallMs = 0L
        var skips = 0
        val confusoes = mutableMapOf<Pair<DanceStep, DanceStep?>, Int>()

        for (participant in completeParticipants) {
            val porPasso = recordings.filter { it.participant == participant }.associateBy { it.step }
            val vm = newViewModel(MovementMode.DESAFIO)
            val dancer = SimulatedDancer(vm)
            val fim = dancer.clockMs + SESSION_MS
            val tentativas = mutableListOf<Attempt>()

            while (dancer.clockMs < fim) {
                val antes = vm.state.value
                val pedido = checkNotNull(antes.prompt)
                val contados = antes.hits + antes.misses
                val levou = dancer.performLooping(porPasso.getValue(pedido), fim - dancer.clockMs) {
                    // reage a veredito OU a pedido trocado por tempo-limite: quem
                    // dança olha a tela, não o placar
                    vm.state.value.let { it.hits + it.misses != contados || it.prompt != pedido }
                }
                val depois = vm.state.value
                if (depois.hits + depois.misses == contados && depois.prompt != pedido) {
                    skips++
                    longestStallMs = maxOf(longestStallMs, levou)
                    describeStall(participant, pedido, depois.detectedStep, levou, tentativas)
                    continue
                }
                if (depois.hits + depois.misses == contados) {
                    // a sessão acabou no meio deste pedido: não é tentativa julgada
                    longestStallMs = maxOf(longestStallMs, levou)
                    if (levou > SLOW_MS) describeStall(participant, pedido, depois.detectedStep, levou, tentativas)
                    break
                }
                // O pedido novo tem de ser legal a partir do passo que o app leu.
                val lido = depois.detectedStep
                if (lido != null) {
                    assertTrue(
                        "pedido ilegal: ${depois.prompt} depois de $lido",
                        StepGrammar.successorsOf(lido).contains(depois.prompt),
                    )
                }
                val acertou = depois.hits > antes.hits
                tentativas += Attempt(pedido, acertou, lido, levou)
                if (levou > SLOW_MS) describeStall(participant, pedido, lido, levou, tentativas.dropLast(1))
                longestStallMs = maxOf(longestStallMs, levou)
                if (!acertou) confusoes.merge(pedido to lido, 1, Int::plus)
            }

            val hits = tentativas.count { it.hit }
            val misses = tentativas.size - hits
            totalHits += hits
            totalMisses += misses
            val tempos = tentativas.map { it.tookMs }.sorted()
            report(
                "  %-10s ✓ %2d  ✗ %2d  mediana %.1f s  pior %.1f s".format(
                    participant, hits, misses,
                    tempos.getOrElse(tempos.size / 2) { 0L } / 1000f,
                    (tempos.lastOrNull() ?: 0L) / 1000f,
                ),
            )
        }

        report("  TOTAL ✓ $totalHits  ✗ $totalMisses  trocas por tempo $skips  pior espera ${longestStallMs / 1000} s")
        report("  erros (pedido → lido):")
        confusoes.entries.sortedByDescending { it.value }.forEach { (par, n) ->
            report("    ${par.first.display} → ${par.second?.display ?: "nada"}: $n")
        }

        assertTrue("ninguém foi julgado", totalHits + totalMisses > 0)
        assertTrue(
            "quem executa o passo pedido acertou menos de 80%: ✓ $totalHits ✗ $totalMisses",
            totalHits >= 4 * totalMisses,
        )
        assertTrue(
            "um pedido ficou ${longestStallMs / 1000} s sem veredito",
            longestStallMs <= MAX_STALL_MS,
        )
    }

    @Test
    fun quem_so_sabe_a_base_1_nao_gera_cascata_de_erros() {
        // A limitação conhecida do ChallengeDirector: insistir no mesmo passo
        // congela o placar. O que não pode acontecer é o oposto — cada janela de
        // 0,5 s virar um erro novo.
        report("DESAFIO — pessoa que só faz Base 1, 2 min por participante")
        var piorMisses = 0
        for (participant in completeParticipants) {
            val base1 = recordings.first { it.participant == participant && it.step == DanceStep.BASE_1 }
            val vm = newViewModel(MovementMode.DESAFIO)
            SimulatedDancer(vm).performLooping(base1, STUBBORN_MS) { false }
            val s = vm.state.value
            piorMisses = maxOf(piorMisses, s.misses)
            report(
                "  %-10s ✓ %d  ✗ %d  pedido final: %s  lendo: %s".format(
                    participant, s.hits, s.misses, s.prompt?.display, s.detectedStep?.display,
                ),
            )
        }
        // 2 min = 240 decisões do classificador. Sem a trava seriam centenas.
        assertTrue("cascata de erros: $piorMisses em 2 min", piorMisses <= MAX_STUBBORN_MISSES)
    }

    // ── a pessoa simulada ────────────────────────────────────────────────────

    /**
     * Alimenta o ViewModel com gravações, num relógio contínuo. O intervalo entre
     * amostras é o da própria gravação, então buracos (pessoa fora do quadro)
     * chegam ao pipeline como chegaram na coleta.
     */
    private class SimulatedDancer(private val vm: MovementViewModel) {
        var clockMs = 100_000L
            private set

        fun performOnce(rec: Recording, afterEach: () -> Unit) {
            feed(rec) { afterEach(); false }
        }

        /** Repete a gravação até [stop] ou até [limitMs]; devolve o tempo gasto. */
        fun performLooping(rec: Recording, limitMs: Long, stop: () -> Boolean): Long {
            val inicio = clockMs
            while (true) {
                val parou = feed(rec) { stop() || clockMs - inicio >= limitMs }
                if (parou) return clockMs - inicio
            }
        }

        private fun feed(rec: Recording, stop: () -> Boolean): Boolean {
            var anterior = rec.samples.first().timeMs - SAMPLE_INTERVAL_MS
            for (sample in rec.samples) {
                clockMs += (sample.timeMs - anterior).coerceIn(1L, MAX_GAP_MS)
                anterior = sample.timeMs
                vm.onPose(sample.copy(timeMs = clockMs))
                if (stop()) return true
            }
            return false
        }
    }

    private fun newViewModel(mode: MovementMode): MovementViewModel {
        val app = instrumentation.targetContext.applicationContext as Application
        return MovementViewModel(app).also {
            assertTrue("modelo não carregou", it.state.value.modelAvailable)
            it.setMode(mode)
            // sem isto o Desafio não julga: é o portão do metrônomo
            it.setJudging(true)
        }
    }

    private fun parse(stream: InputStream): List<Recording> {
        val porToken = DanceStep.entries.associateBy { it.token }
        val linhas = stream.bufferedReader().readLines().drop(1).filter { it.isNotBlank() }
        return linhas.map { it.split(',') }
            .groupBy { it[0] }
            .map { (id, rows) ->
                Recording(
                    id = id,
                    participant = rows.first()[1],
                    step = porToken.getValue(rows.first()[2]),
                    samples = rows.map { c ->
                        fun p(i: Int) = Point3(c[i].toFloat(), c[i + 1].toFloat(), c[i + 2].toFloat())
                        PoseSample(
                            timeMs = c[3].toLong(),
                            leftShoulder = p(4), rightShoulder = p(7),
                            leftHip = p(10), rightHip = p(13),
                            leftKnee = p(16), rightKnee = p(19),
                            leftAnkle = p(22), rightAnkle = p(25),
                        )
                    },
                )
            }
    }

    /** Um pedido que demorou: o que se pedia, o que o app lia, e o que veio antes. */
    private fun describeStall(
        participant: String,
        prompt: DanceStep,
        read: DanceStep?,
        tookMs: Long,
        before: List<Attempt>,
    ) {
        val anterior = before.lastOrNull()
        report(
            "    lento em $participant: pedia ${prompt.display}, lia ${read?.display ?: "nada"}, " +
                "${tookMs / 1000} s — antes: ${anterior?.prompt?.display} " +
                "(${if (anterior?.hit == true) "acerto" else "erro, lido ${anterior?.read?.display}"})",
        )
    }

    private fun report(line: String) {
        Log.i(TAG, line)
    }

    private companion object {
        const val TAG = "DesafioReplay"
        const val FIXTURE = "movement_recordings.csv"
        const val SAMPLE_INTERVAL_MS = 100L
        const val MAX_GAP_MS = 2_000L
        const val SESSION_MS = 5 * 60_000L
        const val STUBBORN_MS = 2 * 60_000L
        const val SLOW_MS = 12_000L

        // O modelo foi treinado nestas gravações: abaixo disto o problema é a costura
        // do pipeline embarcado, não o modelo. Medido em 16/11/2026: 50 de 50.
        const val MIN_BASELINE_ACCURACY = 0.9

        // Requisito, não medição: o desenho do Desafio promete que ninguém fica preso
        // num pedido. Uma execução leva 2,5 a 4 s e a janela 4,5 s; 20 s são quatro
        // ciclos sem veredito. Medido em 16/11/2026: mediana de 4 s, mas um
        // participante passa de 50 s na abertura pedida depois do giro em linha.
        const val MAX_STALL_MS = 20_000L

        // Medido em 16/11/2026: 0 erros em 2 min para todos os participantes.
        const val MAX_STUBBORN_MISSES = 5
    }
}
