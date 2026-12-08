package com.dancaai.app

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Optional

/**
 * Limiares do guia de enquadramento.
 *
 * A janela de distância vem das 50 gravações de `movement_recordings.csv`: o span
 * vertical ombro→tornozelo vai de 0,181 a 0,417 do quadro, mediana 0,261, decis
 * 0,196 e 0,381. A janela anterior media nariz→pé e exigia no mínimo 0,50, que
 * nenhuma das 50 gravações alcança — o guia reprovaria todo enquadramento de corpo
 * inteiro, que é o único que serve para dançar.
 */
class CameraGuideTest {

    @Test
    fun `span tipico do dataset e distancia ideal`() {
        val r = CameraGuide.evaluate(body(shoulderY = 0.30f, ankleY = 0.56f))
        assertEquals("✓ Distância ideal", r.distanceMessage)
        assertTrue(r.isIdeal)
    }

    // Regressao do defeito: com a janela antiga nenhuma gravacao do dataset passava.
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

    // A dica fala com quem dança, nunca com a câmera: no treino a pessoa está a
    // metros do celular e não pode movê-lo. E sem lado, porque o preview é
    // espelhado na câmera frontal e o guia lê o x cru — um lado errado é pior que
    // nenhum.
    @Test
    fun `corpo fora de centro pede que a pessoa se centralize`() {
        val esquerda = CameraGuide.evaluate(body(shoulderY = 0.30f, ankleY = 0.56f, midX = 0.15f))
        assertEquals("Centralize-se no quadro", esquerda.centerMessage)
        assertFalse(esquerda.isIdeal)
        val direita = CameraGuide.evaluate(body(shoulderY = 0.30f, ankleY = 0.56f, midX = 0.85f))
        assertEquals("Centralize-se no quadro", direita.centerMessage)
        assertFalse(direita.isIdeal)
    }

    // Visibilidade ausente reprova por corpo incompleto, sem excecao.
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
     * 33 landmarks com ombros em [shoulderY], tornozelos em [ankleY] e o eixo do
     * corpo em [midX]. Quadris e joelhos ficam interpolados entre ombro e tornozelo,
     * pés logo abaixo dos tornozelos. O guia lê os índices 0, 11-12, 23-24, 25-26,
     * 27-28 e 31-32.
     */
    private fun body(
        shoulderY: Float,
        ankleY: Float,
        midX: Float = 0.5f,
        visibility: Float? = 0.9f,
    ): List<NormalizedLandmark> {
        val v = visibility?.let { Optional.of(it) } ?: Optional.empty()
        fun lm(x: Float, y: Float) = NormalizedLandmark.create(x, y, 0f, v, v)

        val span = ankleY - shoulderY
        val landmarks = MutableList(33) { lm(midX, shoulderY + span / 2f) }
        landmarks[0] = lm(midX, maxOf(0f, shoulderY - 0.08f))          // nariz
        landmarks[11] = lm(midX - 0.07f, shoulderY)                    // ombro E
        landmarks[12] = lm(midX + 0.07f, shoulderY)                    // ombro D
        landmarks[23] = lm(midX - 0.06f, shoulderY + span * 0.45f)     // quadril E
        landmarks[24] = lm(midX + 0.06f, shoulderY + span * 0.45f)     // quadril D
        landmarks[25] = lm(midX - 0.06f, shoulderY + span * 0.75f)     // joelho E
        landmarks[26] = lm(midX + 0.06f, shoulderY + span * 0.75f)     // joelho D
        landmarks[27] = lm(midX - 0.05f, ankleY)                       // tornozelo E
        landmarks[28] = lm(midX + 0.05f, ankleY)                       // tornozelo D
        landmarks[31] = lm(midX - 0.05f, ankleY + 0.02f)               // pé E
        landmarks[32] = lm(midX + 0.05f, ankleY + 0.02f)               // pé D
        return landmarks
    }
}
