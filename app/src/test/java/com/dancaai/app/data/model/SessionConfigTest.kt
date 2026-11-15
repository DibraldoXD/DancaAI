package com.dancaai.app.data.model

import com.dancaai.app.analysis.movement.MovementMode
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionConfigTest {

    @Test
    fun `sessao nasce em modo livre`() {
        // Livre é o padrão de propósito: pontuar alguém que só queria experimentar
        // é pior que um toque a mais na tela de Nova sessão, onde quem opera já
        // está escolhendo BPM e duração.
        assertEquals(MovementMode.LIVRE, SessionConfig().movementMode)
    }
}
