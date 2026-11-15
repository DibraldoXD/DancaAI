package com.dancaai.app.data

import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.data.model.SessionConfig
import com.dancaai.app.data.model.SessionMetrics
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * O que vai para a linha do banco ao encerrar uma sessão. Importa porque as
 * colunas de movimento distinguem quatro estados que leem 0 a 0 nos números e
 * significam coisas diferentes na tela de Resultado.
 */
class SessionEntityMappingTest {

    @Test
    fun `modo gravado vem da configuracao, nao do que a camera viu`() {
        // Sessão em Desafio em que o MediaPipe nunca viu ninguém: `onMovement` sai
        // de dentro de `onPoseFrame`, que só dispara com pessoa detectada, então as
        // medições chegam com o modo nulo. Tirar o modo delas faria o cartão chamar
        // uma sessão de trinta segundos atrás de "sessão anterior ao módulo".
        val entity = sessionEntityOf(
            config = SessionConfig(movementMode = MovementMode.DESAFIO),
            startedAtEpochMs = 0L,
            actualDurationSec = 60,
            metrics = SessionMetrics(),
        )

        assertEquals("DESAFIO", entity.movementMode)
    }

    @Test
    fun `sessao em modo livre grava o modo livre`() {
        val entity = sessionEntityOf(
            config = SessionConfig(movementMode = MovementMode.LIVRE),
            startedAtEpochMs = 0L,
            actualDurationSec = 60,
            metrics = SessionMetrics(),
        )

        assertEquals("LIVRE", entity.movementMode)
    }

    @Test
    fun `acertos e erros continuam vindo das medicoes`() {
        val entity = sessionEntityOf(
            config = SessionConfig(movementMode = MovementMode.DESAFIO),
            startedAtEpochMs = 0L,
            actualDurationSec = 60,
            metrics = SessionMetrics(movementHits = 7, movementMisses = 3),
        )

        assertEquals(7, entity.movementHits)
        assertEquals(3, entity.movementMisses)
    }
}
