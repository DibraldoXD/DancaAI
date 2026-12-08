package com.dancaai.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Histerese da dica de enquadramento.
 *
 * A janela de distâncias do guia foi ajustada sobre as médias por gravação, mas é
 * aplicada quadro a quadro: medindo as mesmas 50 gravações, 5,5% dos quadros caem
 * fora da banda, e na pior delas a dica ligaria e desligaria 24 vezes em 10,6 s —
 * a 30 fps, mais. Como a pílula ocupa um lugar no HUD, o resto do painel pula
 * junto. Daqui sai a exigência de concordância e o tempo mínimo de permanência.
 */
class FramingHintSmootherTest {

    @Test
    fun `dica so aparece depois dos quadros de concordancia`() {
        val s = FramingHintSmoother(framesToChange = 3, framesToHold = 0)
        assertNull(s.accept("Afaste-se"))
        assertNull(s.accept("Afaste-se"))
        assertEquals("Afaste-se", s.accept("Afaste-se"))
    }

    @Test
    fun `quadro isolado fora da banda nao muda a dica`() {
        val s = FramingHintSmoother(framesToChange = 3, framesToHold = 0)
        repeat(10) { assertNull(s.accept(null)) }
        assertNull(s.accept("Afaste-se"))
        assertNull(s.accept(null))
        assertNull(s.accept("Afaste-se"))
        assertNull(s.accept(null))
    }

    @Test
    fun `dica mostrada permanece o tempo minimo mesmo com concordancia contraria`() {
        val s = FramingHintSmoother(framesToChange = 2, framesToHold = 4)
        repeat(2) { s.accept("Afaste-se") }  // 2 quadros de concordância: a dica entra
        assertEquals("Afaste-se", s.accept("Afaste-se"))
        // Enquadramento volta ao ideal, mas a pílula ainda não pode sumir: a
        // permanência conta os 4 quadros desde a troca, não desde este.
        assertEquals("Afaste-se", s.accept(null))
        assertEquals("Afaste-se", s.accept(null))
        assertNull(s.accept(null))
    }

    @Test
    fun `troca de dica passa pelo mesmo portao`() {
        val s = FramingHintSmoother(framesToChange = 2, framesToHold = 0)
        repeat(2) { s.accept("Afaste-se") }
        assertEquals("Afaste-se", s.accept("Aproxime-se"))
        assertEquals("Aproxime-se", s.accept("Aproxime-se"))
    }

    @Test
    fun `concordancia interrompida reinicia a contagem`() {
        val s = FramingHintSmoother(framesToChange = 3, framesToHold = 0)
        s.accept("Afaste-se")
        s.accept("Afaste-se")
        assertNull(s.accept("Aproxime-se"))
        assertNull(s.accept("Afaste-se"))
        assertNull(s.accept("Afaste-se"))
        assertEquals("Afaste-se", s.accept("Afaste-se"))
    }
}
