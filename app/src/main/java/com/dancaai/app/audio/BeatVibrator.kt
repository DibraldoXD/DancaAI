package com.dancaai.app.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Pulso curto no beat do metrônomo.
 *
 * Serve ao treino parado perto do aparelho — com o celular num suporte a alguns
 * metros, que é o cenário da análise de corpo inteiro, ninguém sente o pulso. É por
 * isso que o interruptor no Perfil diz para que serve em vez de prometer
 * genericamente "pulsos no beat".
 *
 * Quem dispara é o callback [Metronome.onBeat], que reporta o instante **audível** e
 * não o do agendamento: um pulso adiantado em relação ao som seria pior que nenhum,
 * porque o corpo seguiria a vibração e o módulo de ritmo julgaria contra o áudio.
 */
class BeatVibrator(context: Context) {

    private val vibrator: Vibrator? = resolveVibrator(context)

    /** Verdadeiro quando o aparelho tem vibrador; falso torna [pulse] um no-op. */
    val available: Boolean get() = vibrator?.hasVibrator() == true

    fun pulse() {
        val device = vibrator ?: return
        if (!device.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            device.vibrate(VibrationEffect.createOneShot(PULSE_MS, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            device.vibrate(PULSE_MS)
        }
    }

    /** Interrompe qualquer pulso em andamento ao sair da tela de Treino. */
    fun release() {
        vibrator?.cancel()
    }

    private fun resolveVibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Vibrator::class.java)
        }

    private companion object {
        /** Curto o suficiente para marcar a batida sem virar um zumbido contínuo. */
        const val PULSE_MS = 30L
    }
}
