package com.dancaai.app.data.model

import com.dancaai.app.analysis.movement.MovementMode
import com.dancaai.app.audio.BeatPattern
import com.dancaai.app.audio.Metronome
import com.dancaai.app.data.DanceCatalog

/**
 * Configuração de uma sessão de treino, montada na tela de Nova sessão e
 * consumida pela tela de Treino.
 *
 * É o contrato entre as duas telas: antes disso a duração escolhida não chegava
 * ao treino, que usava uma constante fixa de 5 minutos.
 */
data class SessionConfig(
    val styleId: String = DanceCatalog.FORRO_ID,
    val durationMin: Int = DEFAULT_DURATION_MIN,
    val bpm: Int = Metronome.DEFAULT_BPM,
    val beatPattern: BeatPattern = BeatPattern.THREE_AND_PAUSE,
    /**
     * Livre ou Desafio, escolhido antes de começar. Padrão Desafio: é o modo que dá
     * retorno sobre os movimentos, e com Livre de padrão sessões inteiras rodaram
     * sem cobrança por ninguém ter visto o seletor.
     */
    val movementMode: MovementMode = MovementMode.DESAFIO,
    /**
     * Se o metrônomo entra sozinho, pela contagem regressiva, ao abrir o Treino.
     *
     * Ligado por padrão porque quem treina sozinho precisa se afastar do celular
     * antes da primeira batida, e com o metrônomo parado não há ritmo a medir.
     *
     * É também o que define quando a sessão passa a medir: ligado, a medição
     * começa no fim da contagem, deixando de fora os segundos da caminhada até o
     * suporte; desligado, começa na entrada da tela, porque quem dispensa o
     * início automático já está posicionado.
     */
    val autoStartMetronome: Boolean = true,
) {
    val durationSec: Int get() = durationMin * 60

    /** Intervalo entre batidas, referência exata do módulo de ritmo (sem jitter de callback). */
    val beatIntervalMs: Long get() = 60_000L / bpm

    companion object {
        const val DEFAULT_DURATION_MIN = 5

        /**
         * Durações oferecidas na tela de Nova sessão, em minutos. A de 1 minuto serve às
         * medições curtas de calibração (ritmo, marcação), feitas pelo próprio praticante.
         */
        val DURATION_OPTIONS = listOf(1, 3, 5, 10)
    }
}
