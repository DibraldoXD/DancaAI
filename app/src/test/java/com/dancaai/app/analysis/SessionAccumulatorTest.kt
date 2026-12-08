package com.dancaai.app.analysis

import com.dancaai.app.MovementDirection
import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.data.model.SessionMetrics
import com.dancaai.app.PostureIssue
import com.dancaai.app.PostureResult
import com.dancaai.app.PostureStatus
import com.dancaai.app.WeightInfo
import com.dancaai.app.WeightLeg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionAccumulatorTest {

    private val accumulator = SessionAccumulator()

    @Test
    fun `sessao encerrada antes de medir entrega metricas vazias`() {
        assertTrue(SessionAccumulator().snapshot().isEmpty)
    }

    @Test
    fun `sessao sem frames nao produz razoes`() {
        val metrics = accumulator.snapshot()

        assertTrue(metrics.isEmpty)
        assertNull(metrics.goodPostureRatio)
        assertNull(metrics.correctTransitionRatio)
    }

    @Test
    fun `frames sem pose valida ficam fora do denominador`() {
        repeat(3) { accumulator.onPosture(PostureResult.Good) }
        repeat(97) { accumulator.onPosture(PostureResult.Unknown) }

        val metrics = accumulator.snapshot()

        // sair do enquadramento não pode contar como postura ruim
        assertEquals(3, metrics.poseFrames)
        assertEquals(3, metrics.goodPostureFrames)
        assertEquals(1f, metrics.goodPostureRatio!!, 0.0001f)
    }

    @Test
    fun `razao de postura mistura frames bons e ruins`() {
        repeat(3) { accumulator.onPosture(PostureResult.Good) }
        accumulator.onPosture(bad(PostureIssue.SHOULDERS_FORWARD))

        val metrics = accumulator.snapshot()

        assertEquals(4, metrics.poseFrames)
        assertEquals(0.75f, metrics.goodPostureRatio!!, 0.0001f)
    }

    @Test
    fun `cada desvio do frame e contado separadamente`() {
        accumulator.onPosture(bad(PostureIssue.SHOULDERS_FORWARD, PostureIssue.LEFT_SHOULDER_DROP))
        accumulator.onPosture(bad(PostureIssue.SHOULDERS_FORWARD))

        val metrics = accumulator.snapshot()

        // um frame com dois desvios continua sendo um frame
        assertEquals(2, metrics.poseFrames)
        assertEquals(
            mapOf(PostureIssue.SHOULDERS_FORWARD to 2, PostureIssue.LEFT_SHOULDER_DROP to 1),
            metrics.postureIssueCounts,
        )
        assertEquals(PostureIssue.SHOULDERS_FORWARD to 2, metrics.topPostureIssues.first())
    }

    @Test
    fun `contadores de peso sao substituidos e nao somados`() {
        // o StepCounter reemite os totais acumulados a cada frame
        accumulator.onWeight(weight(correct = 4, error = 1))
        accumulator.onWeight(weight(correct = 5, error = 1))
        accumulator.onWeight(weight(correct = 6, error = 2))

        val metrics = accumulator.snapshot()

        assertEquals(6, metrics.correctTransitions)
        assertEquals(2, metrics.errorTransitions)
        assertEquals(8, metrics.totalTransitions)
        assertEquals(0.75f, metrics.correctTransitionRatio!!, 0.0001f)
    }

    @Test
    fun `reset zera todas as contagens`() {
        accumulator.onPosture(PostureResult.Good)
        accumulator.onPosture(bad(PostureIssue.SHOULDERS_FORWARD))
        accumulator.onWeight(weight(correct = 3, error = 1))

        accumulator.reset()

        assertTrue(accumulator.snapshot().isEmpty)
        assertEquals(emptyMap<PostureIssue, Int>(), accumulator.snapshot().postureIssueCounts)
    }

    @Test
    fun `snapshot nao acompanha mudancas posteriores`() {
        accumulator.onPosture(PostureResult.Good)
        val taken = accumulator.snapshot()

        accumulator.onPosture(bad(PostureIssue.SHOULDERS_FORWARD))

        assertEquals(1, taken.poseFrames)
        assertEquals(emptyMap<PostureIssue, Int>(), taken.postureIssueCounts)
    }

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
        // O director já acumula o placar da sessão e o reemite; somar aqui contaria
        // a mesma sequência uma vez por decisão, como acontece em onWeight.
        accumulator.onMovement(MovementMode.DESAFIO, hits = 1, misses = 0)
        accumulator.onMovement(MovementMode.DESAFIO, hits = 2, misses = 1)

        assertEquals(3, accumulator.snapshot().totalMovements)
    }

    @Test
    fun `desafio encerrado antes do metronomo nao produz razao`() {
        // Nada julgado não é 0% de acerto: o cartão tem de cair no "—". Acontece com
        // quem encerra a sessão sem nunca tocar no play do metrônomo.
        accumulator.onMovement(MovementMode.DESAFIO, hits = 0, misses = 0)

        assertNull(accumulator.snapshot().movementHitRatio)
    }

    @Test
    fun `sessao anterior a migracao nao produz razao de movimento`() {
        // As colunas novas chegam no valor padrão para toda sessão gravada antes da
        // migração; inventar 0% aí reescreveria o histórico do aparelho.
        val m = SessionMetrics()

        assertNull(m.movementMode)
        assertNull(m.movementHitRatio)
    }

    @Test
    fun `sessao sem pose e sem movimento continua vazia`() {
        // Pessoa fora do quadro a sessão inteira: o aviso de sessão vazia tem de
        // aparecer, em vez de quatro cartões zerados.
        accumulator.onMovement(MovementMode.DESAFIO, hits = 0, misses = 0)

        assertTrue(accumulator.snapshot().isEmpty)
    }

    private fun bad(vararg issues: PostureIssue) =
        PostureResult.Bad(issues.toList(), PostureStatus.WARNING)

    // ── Linha de base do peso: a caminhada ate o suporte fica fora ──
    // O StepCounter conta desde a criacao da View, sem portao, e reemite os totais
    // acumulados a cada frame. Guardar a chamada a onWeight durante a contagem
    // regressiva nao basta: o primeiro frame depois dela traz a caminhada dentro
    // do total. Daqui sai a diferenca contra a linha de base.

    @Test
    fun `peso contado a partir da linha de base ignora a caminhada`() {
        val acc = SessionAccumulator()
        acc.startMeasuring()
        acc.onWeight(weight(correct = 4, error = 1))   // caminhada ate o suporte
        acc.onWeight(weight(correct = 24, error = 7))  // 20 e 6 na sessao
        val m = acc.snapshot()
        assertEquals(20, m.correctTransitions)
        assertEquals(6, m.errorTransitions)
    }

    @Test
    fun `sem startMeasuring o peso segue sendo o total do contador`() {
        val acc = SessionAccumulator()
        acc.onWeight(weight(correct = 20, error = 6))
        val m = acc.snapshot()
        assertEquals(20, m.correctTransitions)
        assertEquals(6, m.errorTransitions)
    }

    @Test
    fun `linha de base nao deixa o peso negativo se o contador zerar`() {
        val acc = SessionAccumulator()
        acc.startMeasuring()
        acc.onWeight(weight(correct = 4, error = 1))
        acc.onWeight(weight(correct = 0, error = 0))   // StepCounter.release() no meio
        val m = acc.snapshot()
        assertEquals(0, m.correctTransitions)
        assertEquals(0, m.errorTransitions)
    }

    @Test
    fun `reset descarta a linha de base`() {
        val acc = SessionAccumulator()
        acc.startMeasuring()
        acc.onWeight(weight(correct = 4, error = 1))
        acc.reset()
        acc.onWeight(weight(correct = 9, error = 2))
        val m = acc.snapshot()
        assertEquals(9, m.correctTransitions)
        assertEquals(2, m.errorTransitions)
    }

    private fun weight(correct: Int, error: Int) = WeightInfo(
        leg = WeightLeg.LEFT,
        direction = MovementDirection.NEUTRAL,
        showError = false,
        correctCount = correct,
        errorCount = error,
    )
}
