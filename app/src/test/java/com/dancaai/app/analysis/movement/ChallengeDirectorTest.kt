package com.dancaai.app.analysis.movement

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ChallengeDirectorTest {

    private fun director() = ChallengeDirector(Random(20261116))

    @Test
    fun `o primeiro passo pedido e a base 1`() {
        // "Começa sempre na Base 1" ao pé da letra: a base é pedida, não presumida.
        // Presumi-la daria por executado um passo que a pessoa nunca fez, e poderia
        // abrir a sessão cobrando um giro invertido.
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
        // O classificador decide a cada 0,5 s e um passo leva 2,5 a 4,0 s: o passo
        // chega repetido. Sem a trava, uma execução correta contaria seis acertos.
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
        // A transição entre dois passos deixa o voto indeciso. Puni-la penalizaria
        // todo par de passos da sequência.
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
        // Segue o dançarino: re-sorteia a partir do que ela fez de fato, em vez de
        // insistir num passo que ela pode não saber executar.
        val d = director()
        val r = d.onDecision(DanceStep.ABERTURA)

        assertEquals(
            ChallengeDirector.Outcome.Miss(
                expected = DanceStep.BASE_1,
                actual = DanceStep.ABERTURA,
            ),
            r,
        )
        assertEquals(1, d.misses)
        assertEquals(DanceStep.ABERTURA, d.current)
        assertTrue(StepGrammar.successorsOf(DanceStep.ABERTURA).contains(d.prompt))
    }

    @Test
    fun `mil decisoes aleatorias nunca produzem pedido ilegal nem travam`() {
        // O anti-objetivo é alguém travada com a plateia olhando. Esta é a prova de
        // que o Desafio não tem estado terminal: depois de mil decisões quaisquer,
        // ainda há um pedido, e ele continua legal a partir de onde a pessoa está.
        val d = director()
        val sorteio = Random(7)
        repeat(1000) {
            d.onDecision(DanceStep.entries.random(sorteio))

            assertNotNull(d.current)
            assertNotEquals(d.current, d.prompt)
            assertTrue(
                "${d.current} -> ${d.prompt}",
                StepGrammar.successorsOf(d.current!!).contains(d.prompt),
            )
        }
        assertTrue(d.hits + d.misses > 0)
    }

    // ── tempo-limite do pedido ───────────────────────────────────────────────────────

    @Test
    fun `pedido sem veredito por 12 s cede a vez sem contar erro`() {
        // Medido com as gravações reais (DesafioReplayTest): quando o classificador lê
        // o passo pedido como o passo recém-contado, a trava engole tudo e o pedido
        // ficava parado por até 131 s.
        val d = director()
        d.onDecision(DanceStep.BASE_1, nowMs = 0)
        val pedido = d.prompt

        assertEquals(ChallengeDirector.Outcome.Waiting, d.onDecision(DanceStep.BASE_1, nowMs = 11_999))
        val r = d.onDecision(DanceStep.BASE_1, nowMs = 12_000)

        assertEquals(ChallengeDirector.Outcome.Skipped(pedido), r)
        assertEquals(1, d.hits)
        assertEquals(0, d.misses)
        // segue adiante como se o passo tivesse sido feito, sem pontuar
        assertEquals(pedido, d.current)
        assertTrue(StepGrammar.successorsOf(pedido).contains(d.prompt))
    }

    @Test
    fun `abertura travada depois do giro em linha cede para a base 2`() {
        // O caso que o replay achou: do giro em linha só se sai para a abertura,
        // então re-sortear a partir do mesmo estado devolveria a mesma abertura.
        val d = director()
        d.onDecision(DanceStep.GIRO_LINHA, nowMs = 0)
        assertEquals(DanceStep.ABERTURA, d.prompt)

        d.onDecision(DanceStep.GIRO_LINHA, nowMs = 12_000)

        assertEquals(DanceStep.ABERTURA, d.current)
        assertEquals(DanceStep.BASE_2, d.prompt)
    }

    @Test
    fun `indecisao tambem gasta o tempo do pedido`() {
        val d = director()
        d.onDecision(DanceStep.BASE_1, nowMs = 0)
        val pedido = d.prompt

        assertEquals(ChallengeDirector.Outcome.Skipped(pedido), d.onDecision(null, nowMs = 12_000))
    }

    @Test
    fun `o tempo do pedido recomeca a cada veredito`() {
        val d = director()
        d.onDecision(null, nowMs = 0)
        d.onDecision(DanceStep.BASE_1, nowMs = 10_000)
        val pedido = d.prompt

        assertEquals(ChallengeDirector.Outcome.Waiting, d.onDecision(DanceStep.BASE_1, nowMs = 15_000))
        assertEquals(pedido, d.prompt)
    }

    @Test
    fun `pedido novo igual ao passo travado volta a valer como acerto`() {
        // Quem só sabe Base 1: depois de uma troca por tempo o pedido pode voltar a
        // ser Base 1, e aí a trava não pode engolir justamente o passo pedido.
        val d = generateSequence(0) { it + 1 }
            .map { ChallengeDirector(Random(it)).apply { onDecision(DanceStep.BASE_1, nowMs = 0) } }
            .first { it.prompt == DanceStep.GIRO_INVERTIDO }

        d.onDecision(DanceStep.BASE_1, nowMs = 12_000)
        assertEquals(DanceStep.BASE_1, d.prompt)

        assertEquals(
            ChallengeDirector.Outcome.Hit(DanceStep.BASE_1),
            d.onDecision(DanceStep.BASE_1, nowMs = 12_500),
        )
    }

    @Test
    fun `voltar de uma pausa nao troca o pedido na hora`() {
        val d = director()
        d.onDecision(DanceStep.BASE_1, nowMs = 0)
        val pedido = d.prompt

        d.restartPromptTimer()

        assertEquals(ChallengeDirector.Outcome.Waiting, d.onDecision(DanceStep.BASE_1, nowMs = 60_000))
        assertEquals(pedido, d.prompt)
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
