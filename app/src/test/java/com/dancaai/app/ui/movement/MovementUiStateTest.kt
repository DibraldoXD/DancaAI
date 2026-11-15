package com.dancaai.app.ui.movement

import com.dancaai.app.analysis.movement.DanceStep
import com.dancaai.app.analysis.movement.MovementMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MovementUiStateTest {

    @Test
    fun `antes do metronomo o pedido nao aparece mesmo ja sorteado`() {
        // As primeiras janelas de 4,5 s descrevem alguém tocando no ▶ e andando de
        // costas para caber no quadro. Nada do que elas decidirem pode ser cobrado.
        val s = MovementUiState(
            mode = MovementMode.DESAFIO,
            modelAvailable = true,
            judging = false,
            prompt = DanceStep.BASE_1,
        )
        assertFalse(s.showsPrompt)
    }

    @Test
    fun `modo livre nunca mostra pedido`() {
        val s = MovementUiState(
            mode = MovementMode.LIVRE,
            modelAvailable = true,
            judging = true,
            prompt = DanceStep.BASE_1,
        )
        assertFalse(s.showsPrompt)
    }

    @Test
    fun `modelo ausente ganha precedencia sobre o pedido`() {
        // Sem o .tflite nenhuma decisão chega nunca; a tela tem de dizer isso em vez
        // de ficar pedindo Base 1 para sempre.
        val s = MovementUiState(
            mode = MovementMode.DESAFIO,
            modelAvailable = false,
            judging = true,
            prompt = DanceStep.BASE_1,
        )
        assertFalse(s.showsPrompt)
    }

    @Test
    fun `pedido aparece com modelo presente e julgamento ligado`() {
        val s = MovementUiState(
            mode = MovementMode.DESAFIO,
            modelAvailable = true,
            judging = true,
            prompt = DanceStep.BASE_1,
        )
        assertTrue(s.showsPrompt)
    }
}
