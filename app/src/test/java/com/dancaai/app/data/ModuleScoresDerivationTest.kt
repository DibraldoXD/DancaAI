package com.dancaai.app.data

import com.dancaai.app.data.local.SessionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Derivação do índice de 0 a 100 a partir das medições gravadas.
 *
 * Cada número é a proporção medida reescalada, nunca uma ponderação inventada, e
 * continua nulo onde a medição não aconteceu — é o nulo que impede a interface de
 * exibir um zero que o usuário leria como desempenho péssimo.
 */
class ModuleScoresDerivationTest {

    @Test
    fun `postura vira indice pela proporcao de frames conformes`() {
        assertEquals(62, entity(poseFrames = 100, goodPostureFrames = 62).moduleScores().posture)
    }

    @Test
    fun `sem frames avaliados a postura fica nula`() {
        assertNull(entity().moduleScores().posture)
    }

    @Test
    fun `peso vira indice pela proporcao de trocas corretas`() {
        assertEquals(75, entity(correctTransitions = 3, errorTransitions = 1).moduleScores().weight)
    }

    @Test
    fun `ritmo vira indice pela proporcao de transferencias na batida`() {
        val e = entity(rhythmOnTime = 2, rhythmEarly = 1, rhythmLate = 1)
        assertEquals(50, e.moduleScores().rhythm)
    }

    @Test
    fun `movimentos viram indice no desafio`() {
        val e = entity(movementMode = "DESAFIO", movementHits = 4, movementMisses = 1)
        assertEquals(80, e.moduleScores().movement)
    }

    @Test
    fun `modo livre nao tem indice de movimentos`() {
        assertNull(entity(movementMode = "LIVRE").moduleScores().movement)
    }

    // Desafio sem o .tflite nos assets nao julga passo nenhum; 0 de 0 e ausencia de
    // medicao, nao zero de desempenho.
    @Test
    fun `desafio sem nenhum passo julgado fica nulo em vez de zero`() {
        assertNull(entity(movementMode = "DESAFIO").moduleScores().movement)
    }

    @Test
    fun `arredondamento vai para o inteiro mais proximo`() {
        assertEquals(67, entity(poseFrames = 3, goodPostureFrames = 2).moduleScores().posture)
    }

    // Gravacao antiga com contadores inconsistentes nao pode produzir indice fora da escala.
    @Test
    fun `indice nunca passa de cem`() {
        assertEquals(100, entity(poseFrames = 10, goodPostureFrames = 40).moduleScores().posture)
    }

    @Test
    fun `total e a media dos modulos medidos`() {
        val e = entity(
            poseFrames = 10, goodPostureFrames = 8,
            correctTransitions = 1, errorTransitions = 1,
        )
        assertEquals(65, e.moduleScores().total)
    }

    private fun entity(
        poseFrames: Int = 0,
        goodPostureFrames: Int = 0,
        correctTransitions: Int = 0,
        errorTransitions: Int = 0,
        rhythmOnTime: Int = 0,
        rhythmEarly: Int = 0,
        rhythmLate: Int = 0,
        movementMode: String = "",
        movementHits: Int = 0,
        movementMisses: Int = 0,
    ) = SessionEntity(
        styleId = DanceCatalog.FORRO_ID,
        startedAtEpochMs = 0L,
        plannedDurationSec = 300,
        actualDurationSec = 300,
        bpm = 120,
        poseFrames = poseFrames,
        goodPostureFrames = goodPostureFrames,
        correctTransitions = correctTransitions,
        errorTransitions = errorTransitions,
        rhythmOnTime = rhythmOnTime,
        rhythmEarly = rhythmEarly,
        rhythmLate = rhythmLate,
        movementMode = movementMode,
        movementHits = movementHits,
        movementMisses = movementMisses,
    )
}
