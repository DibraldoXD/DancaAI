package com.dancaai.app.analysis

import kotlin.math.exp
import kotlin.math.hypot

/** Pé que pousou: o lado é o do corpo do praticante, como em [com.dancaai.app.WeightLeg]. */
enum class Foot { LEFT, RIGHT }

/**
 * Detecta o instante em que cada pé pousa, pelo tornozelo na imagem: o pé acelera,
 * passa de um pico de velocidade e para. O pouso é o instante em que a velocidade cai
 * abaixo de [Config.stopSpeed] depois desse pico.
 *
 * Existe porque o ritmo não pode ser julgado pela razão do quadril. Na base 1 correta,
 * gravada em 12/11/2026 e alinhada ao metrônomo, a razão viu só 4 das 6 trocas a cada
 * dois compassos, com 150–375 ms de atraso. Já o movimento dos pés se repetiu, compasso a
 * compasso, com dispersão de 30–60 ms. O pé só se move no 1 e no 3 da base 1: no 2 o peso
 * troca no lugar, e esse tempo fica sem veredito de ritmo.
 *
 * Velocidade em comprimentos de perna por segundo (quadril → tornozelos, no eixo y da
 * imagem), para não depender da distância da câmera. O deslocamento mistura x e y
 * normalizados sem corrigir a proporção da imagem; como os limiares são relativos e
 * foram escolhidos com a mesma conta, isso não muda a decisão.
 *
 * A velocidade é a diferença de posição numa janela de [Config.speedWindowMs], não entre
 * quadros vizinhos: a 30 Hz o tremor do MediaPipe, dividido por 33 ms, chega perto do
 * limiar de parada. A janela de 100 ms também é a das gravações da planilha (10 Hz), em
 * que os limiares foram escolhidos.
 *
 * Classe pura: sem Android, testável na JVM. Todos os instantes na base de
 * `SystemClock.uptimeMillis`.
 */
class FootStepTimer(private val config: Config = Config()) {

    data class Config(
        /** Velocidade acima da qual o pé começa um movimento. */
        val startSpeed: Float = 1.0f,
        /** Velocidade abaixo da qual o pé em movimento conta como parado (pouso). */
        val stopSpeed: Float = 0.6f,
        /**
         * Pico mínimo para o movimento contar como passo. Na base 1, os passos do 1 e do 3
         * chegaram a 1,4–2,5 pernas/s; o ajuste do pé no 2, a ~0,7.
         */
        val minPeakSpeed: Float = 1.2f,
        /** Deslocamento mínimo entre o início do movimento e o pouso, em pernas. */
        val minDisplacement: Float = 0.03f,
        /** Janela da diferença de posição que dá a velocidade. */
        val speedWindowMs: Long = 100,
        /** Suavização leve das posições cruas antes da diferença. */
        val positionTauMs: Float = 40f,
        /** Constante de tempo da média do comprimento da perna. */
        val legTauMs: Float = 1_000f,
        /** Abaixo disso a perna não é medível (corpo fora do quadro): nada é julgado. */
        val minLegLength: Float = 0.05f,
        /** Sem quadros por mais que isso, o estado do movimento é descartado. */
        val maxGapMs: Long = 300,
    )

    data class Landing(val foot: Foot, val atMs: Long, val peakSpeed: Float)

    /** Comprimento da perna em uso, em unidades normalizadas da imagem; `null` antes do 1º quadro. */
    var legLength: Float? = null
        private set

    private val left = FootTrack(Foot.LEFT)
    private val right = FootTrack(Foot.RIGHT)
    private var lastMs: Long? = null

    /**
     * Um quadro de pose: [hipY] é a altura média dos quadris, os demais as posições
     * cruas dos tornozelos (coordenadas normalizadas). Devolve os pousos detectados
     * neste quadro, em geral nenhum.
     */
    fun update(
        atMs: Long,
        hipY: Float,
        leftX: Float, leftY: Float,
        rightX: Float, rightY: Float,
    ): List<Landing> {
        val previous = lastMs
        if (previous != null && atMs <= previous) return emptyList()
        if (previous != null && atMs - previous > config.maxGapMs) {
            left.clear(); right.clear()
        }
        lastMs = atMs

        // y cresce para baixo na imagem: tornozelos abaixo do quadril dão perna positiva
        val legNow = (leftY + rightY) / 2f - hipY
        val leg = legLength
        legLength = if (leg == null || previous == null) {
            legNow
        } else {
            leg + (legNow - leg) * alpha(atMs - previous, config.legTauMs)
        }
        val legLen = legLength!!
        if (legLen < config.minLegLength) return emptyList()

        val out = ArrayList<Landing>(1)
        left.update(atMs, leftX, leftY, legLen)?.let(out::add)
        right.update(atMs, rightX, rightY, legLen)?.let(out::add)
        return out
    }

    fun reset() {
        left.clear(); right.clear()
        lastMs = null
        legLength = null
    }

    private fun alpha(dtMs: Long, tauMs: Float): Float = 1f - exp(-dtMs / tauMs)

    private inner class FootTrack(private val foot: Foot) {
        /** Posições suavizadas recentes, para a diferença na janela. */
        private val history = ArrayDeque<Sample>()
        private var sx = 0f
        private var sy = 0f

        private var moving = false
        private var peak = 0f
        private var originX = 0f
        private var originY = 0f
        private var lastSpeed = 0f
        private var lastSpeedMs = 0L

        fun update(atMs: Long, x: Float, y: Float, leg: Float): Landing? {
            val prev = history.lastOrNull()
            if (prev == null) {
                sx = x; sy = y
            } else {
                val a = alpha(atMs - prev.atMs, config.positionTauMs)
                sx += (x - sx) * a
                sy += (y - sy) * a
            }
            history.addLast(Sample(atMs, sx, sy))
            // mantém um quadro anterior à janela, para a diferença cobrir a janela inteira
            while (history.size > 2 && atMs - history[1].atMs >= config.speedWindowMs) history.removeFirst()

            val ref = history.first()
            val span = atMs - ref.atMs
            if (span < config.speedWindowMs / 2) return null
            val speed = hypot(sx - ref.x, sy - ref.y) / leg / (span / 1_000f)

            var landing: Landing? = null
            if (!moving) {
                if (speed > config.startSpeed) {
                    moving = true
                    peak = speed
                    originX = ref.x; originY = ref.y
                }
            } else {
                if (speed > peak) peak = speed
                if (speed < config.stopSpeed) {
                    val displacement = hypot(sx - originX, sy - originY) / leg
                    if (peak >= config.minPeakSpeed && displacement >= config.minDisplacement) {
                        landing = Landing(foot, crossingMs(atMs, speed), peak)
                    }
                    moving = false
                }
            }
            lastSpeed = speed
            lastSpeedMs = atMs
            return landing
        }

        /**
         * Instante interpolado em que a velocidade cruzou o limiar de parada, descontado o
         * atraso fixo da própria medida: a velocidade da janela descreve o meio dela
         * (metade da janela antes) e a suavização atrasa a posição em ~τ. Sem o desconto,
         * um passo sintético que termina em t era datado em t + 89 ms.
         */
        private fun crossingMs(atMs: Long, speed: Float): Long {
            val drop = lastSpeed - speed
            val crossing = if (lastSpeedMs == 0L || drop <= 0f) {
                atMs
            } else {
                val f = ((lastSpeed - config.stopSpeed) / drop).coerceIn(0f, 1f)
                lastSpeedMs + ((atMs - lastSpeedMs) * f).toLong()
            }
            return crossing - config.speedWindowMs / 2 - config.positionTauMs.toLong()
        }

        fun clear() {
            history.clear()
            moving = false
            peak = 0f
            lastSpeed = 0f
            lastSpeedMs = 0L
        }
    }

    private data class Sample(val atMs: Long, val x: Float, val y: Float)
}
