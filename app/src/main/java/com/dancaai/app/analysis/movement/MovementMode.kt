package com.dancaai.app.analysis.movement

/**
 * Os dois modos previstos no plano de trabalho para execução de movimentos.
 *
 * Vive em `analysis.movement`, e não em `ui.movement`, porque
 * [com.dancaai.app.data.model.SessionConfig] o carrega da tela de Nova sessão
 * até a de Treino — e `data` não deve depender de `ui`.
 */
enum class MovementMode(val display: String) {
    /** Reconhece e nomeia o passo que a pessoa está fazendo, sem cobrar nada. */
    LIVRE("Livre"),

    /** Pede um passo por vez pela [StepGrammar] e julga o que foi executado. */
    DESAFIO("Desafio"),
}
