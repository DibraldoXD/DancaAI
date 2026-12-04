package com.dancaai.app.data.model

import com.dancaai.app.analysis.movement.MovementMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionConfigTest {

    @Test
    fun `sessao nasce em modo desafio`() {
        // O padrão era Livre, com o seletor abaixo da dobra na Nova sessão: no teste em
        // aparelho de 16/11 três sessões seguidas rodaram em Livre sem que quem operava
        // percebesse que havia o que escolher. O Desafio é o modo que entrega retorno
        // sobre os movimentos; o Livre continua a um toque.
        assertEquals(MovementMode.DESAFIO, SessionConfig().movementMode)
    }

    @Test
    fun `metronomo automatico vem ligado por padrao`() {
        assertTrue(SessionConfig().autoStartMetronome)
    }
}
