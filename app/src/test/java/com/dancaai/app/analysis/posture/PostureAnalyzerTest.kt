package com.dancaai.app.analysis.posture

import com.dancaai.app.PostureIssue
import com.dancaai.app.PostureResult
import com.dancaai.app.PostureStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Testes da composição híbrida: quem decide o quê, e quando o modelo cala.
 *
 * O veredito do modelo é passado como número, sem TFLite e sem aparelho — é por
 * isso que [PostureAnalyzer.combine] existe separada de
 * [PostureAnalyzer.analyze]. O que se testa aqui é a política, não a inferência.
 */
class PostureAnalyzerTest {

    private val frontal = 0.71f      // acima do portão de 0,60
    private val deLado = 0.28f       // abaixo dele
    private val alta = 0.93f         // bem acima do limiar de ombros à frente
    private val baixa = 0.12f

    private fun issues(resultado: PostureResult): List<PostureIssue> =
        (resultado as? PostureResult.Bad)?.issues ?: emptyList()

    @Test
    fun `postura boa com ombros a frente passa a ser ruim`() {
        val r = PostureAnalyzer.combine(PostureResult.Good, alta, frontal)
        assertEquals(listOf(PostureIssue.SHOULDERS_FORWARD), issues(r))
        assertEquals(PostureStatus.WARNING, (r as PostureResult.Bad).status)
    }

    @Test
    fun `probabilidade baixa mantem a postura boa`() {
        assertEquals(PostureResult.Good, PostureAnalyzer.combine(PostureResult.Good, baixa, frontal))
    }

    /**
     * O limiar é estritamente maior, não maior-ou-igual. Fixa a convenção para
     * quando a calibração da A.3.3 mudar o valor: só o que passa dele dispara.
     */
    @Test
    fun `probabilidade exatamente no limiar nao dispara`() {
        val r = PostureAnalyzer.combine(
            PostureResult.Good,
            PostureAnalyzer.SHOULDERS_FORWARD_THRESHOLD,
            frontal,
        )
        assertEquals(PostureResult.Good, r)
    }

    /**
     * O dataset de ombros à frente é todo de capturas frontais, então de perfil o
     * modelo extrapola. Ali ele cala, como a regra calava.
     */
    @Test
    fun `de lado o modelo nao e consultado`() {
        assertEquals(PostureResult.Good, PostureAnalyzer.combine(PostureResult.Good, alta, deLado))
    }

    @Test
    fun `sem modelo ou sem features o resultado e o das regras`() {
        assertEquals(
            PostureResult.Good,
            PostureAnalyzer.combine(PostureResult.Good, null, frontal),
        )
        assertEquals(
            PostureResult.Good,
            PostureAnalyzer.combine(PostureResult.Good, alta, null),
        )
    }

    /**
     * `Unknown` é landmark faltando ou visibilidade abaixo de 0,4 — a mesma pose
     * ruim que o modelo leria, só que ele devolveria um número com aparência de
     * confiança. Sem base para as regras, sem veredito nenhum.
     */
    @Test
    fun `regras em Unknown vencem o modelo`() {
        assertEquals(
            PostureResult.Unknown,
            PostureAnalyzer.combine(PostureResult.Unknown, alta, frontal),
        )
    }

    @Test
    fun `desvio das regras e do modelo convivem`() {
        val regras = PostureResult.Bad(
            listOf(PostureIssue.LEFT_SHOULDER_DROP),
            PostureStatus.WARNING,
        )
        val r = PostureAnalyzer.combine(regras, alta, frontal)
        assertEquals(
            listOf(PostureIssue.LEFT_SHOULDER_DROP, PostureIssue.SHOULDERS_FORWARD),
            issues(r),
        )
    }

    /**
     * A lista sai sempre na ordem do enum, mesmo quando o desvio do modelo vem
     * antes do das regras: o resumo da sessão e o histórico comparam listas.
     */
    @Test
    fun `a lista final segue a ordem do enum`() {
        val regras = PostureResult.Bad(
            listOf(PostureIssue.TRUNK_TILT_LEFT),
            PostureStatus.WARNING,
        )
        val r = PostureAnalyzer.combine(regras, alta, frontal)
        assertEquals(
            listOf(PostureIssue.SHOULDERS_FORWARD, PostureIssue.TRUNK_TILT_LEFT),
            issues(r),
        )
    }

    @Test
    fun `desvio das regras sobrevive quando o modelo cala`() {
        val regras = PostureResult.Bad(
            listOf(PostureIssue.RIGHT_SHOULDER_DROP),
            PostureStatus.WARNING,
        )
        assertEquals(regras, PostureAnalyzer.combine(regras, baixa, frontal))
        assertEquals(regras, PostureAnalyzer.combine(regras, alta, deLado))
    }

    @Test
    fun `o status das regras e preservado`() {
        val regras = PostureResult.Bad(
            listOf(PostureIssue.LEFT_SHOULDER_DROP),
            PostureStatus.ERROR,
        )
        val r = PostureAnalyzer.combine(regras, alta, frontal)
        assertEquals(PostureStatus.ERROR, (r as PostureResult.Bad).status)
    }
}
