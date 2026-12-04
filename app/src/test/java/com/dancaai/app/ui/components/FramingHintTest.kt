package com.dancaai.app.ui.components

import com.dancaai.app.CameraGuideResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Qual mensagem do guia de enquadramento chega à tela.
 *
 * O guia avalia três critérios por quadro e quem está dançando a dois metros do
 * celular não lê três linhas: a tela mostra um aviso por vez, o do critério que
 * está pior. Enquadramento ideal não mostra nada — um guia que fala durante a
 * sessão inteira é pior que guia nenhum.
 */
class FramingHintTest {

    @Test
    fun `enquadramento ideal nao gera dica`() {
        assertNull(framingHint(result(ideal = true)))
    }

    @Test
    fun `sem resultado pede posicionar`() {
        assertEquals("Posicione-se na câmera", framingHint(null))
    }

    // O resultado desconhecido traz "--" nos criterios de distancia e centro;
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
