package com.dancaai.app.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Cenário: perna de 0,40 na imagem (quadril em y = 0,50, tornozelos em y = 0,90),
 * quadros a 30 Hz (33 ms). Um passo desloca o tornozelo 0,12 em x (0,30 perna) em
 * 200 ms, com perfil cossenoidal: pico de ~2,4 pernas/s, como os passos do 1 e do 3
 * da base 1 gravada.
 */
class FootStepTimerTest {

    private val timer = FootStepTimer()

    /** Posição x do tornozelo num passo que começa em [startMs] e dura [durMs]. */
    private fun stepX(t: Long, startMs: Long, durMs: Long, from: Float, dist: Float): Float {
        val u = ((t - startMs).toFloat() / durMs).coerceIn(0f, 1f)
        return from + dist * (1f - cos(PI * u).toFloat()) / 2f
    }

    private fun run(
        untilMs: Long,
        leftX: (Long) -> Float = { 0.45f },
        rightX: (Long) -> Float = { 0.55f },
        leftY: (Long) -> Float = { 0.90f },
        rightY: (Long) -> Float = { 0.90f },
        hipY: Float = 0.50f,
        fromMs: Long = 0,
    ): List<FootStepTimer.Landing> {
        val out = mutableListOf<FootStepTimer.Landing>()
        var t = fromMs
        while (t <= untilMs) {
            out += timer.update(t, hipY, leftX(t), leftY(t), rightX(t), rightY(t))
            t += 33
        }
        return out
    }

    @Test
    fun `passo claro pousa perto do fim do movimento`() {
        val landings = run(untilMs = 2_000, leftX = { stepX(it, 1_000, 200, 0.45f, -0.12f) })

        assertEquals(landings.toString(), 1, landings.size)
        val l = landings.single()
        assertEquals(Foot.LEFT, l.foot)
        // o movimento termina em 1 200 ms
        assertTrue("pouso em ${l.atMs}", l.atMs in 1_150..1_250)
        assertTrue("pico ${l.peakSpeed}", l.peakSpeed > 1.5f)
    }

    @Test
    fun `cada pe e reconhecido pelo proprio tornozelo`() {
        val landings = run(
            untilMs = 3_000,
            leftX = { stepX(it, 500, 200, 0.45f, -0.12f) },
            rightX = { stepX(it, 1_500, 200, 0.55f, 0.12f) },
        )

        assertEquals(listOf(Foot.LEFT, Foot.RIGHT), landings.map { it.foot })
        assertTrue(landings[1].atMs - landings[0].atMs in 900..1_100)
    }

    @Test
    fun `passo para frente aparece no eixo y`() {
        // camera de frente: andar para a frente desce o tornozelo na imagem
        val landings = run(untilMs = 2_000, rightY = { stepX(it, 1_000, 200, 0.90f, 0.12f) })

        assertEquals(landings.toString(), 1, landings.size)
        assertEquals(Foot.RIGHT, landings.single().foot)
    }

    @Test
    fun `tremor do tornozelo parado nao e pouso`() {
        // ±0,004 a 7 Hz: o ruído típico de um tornozelo parado no MediaPipe
        val landings = run(untilMs = 5_000, leftX = { 0.45f + 0.004f * sin(it / 1_000.0 * 2 * PI * 7).toFloat() })

        assertTrue(landings.isEmpty())
    }

    @Test
    fun `ajuste lento do pe nao conta como passo`() {
        // 0,12 em 900 ms: pico ~0,5 perna/s, como o ajuste do pé no tempo 2 da base 1
        val landings = run(untilMs = 3_000, leftX = { stepX(it, 1_000, 900, 0.45f, -0.12f) })

        assertTrue(landings.isEmpty())
    }

    @Test
    fun `perna curta demais nao julga nada`() {
        // quadril colado nos tornozelos: corpo fora do quadro ou pose degenerada
        val landings = run(untilMs = 2_000, hipY = 0.88f, leftX = { stepX(it, 1_000, 200, 0.45f, -0.12f) })

        assertTrue(landings.isEmpty())
    }

    @Test
    fun `lacuna de quadros descarta o movimento em andamento`() {
        // o passo começa, os quadros somem por 500 ms e voltam com o pé já parado
        run(untilMs = 1_066, leftX = { stepX(it, 1_000, 200, 0.45f, -0.12f) })
        val depois = run(untilMs = 2_500, leftX = { 0.33f }, fromMs = 1_600)

        assertTrue(depois.isEmpty())
    }

    @Test
    fun `reset recomeca a medida da perna`() {
        run(untilMs = 500)
        timer.reset()

        assertEquals(null, timer.legLength)
    }
}
