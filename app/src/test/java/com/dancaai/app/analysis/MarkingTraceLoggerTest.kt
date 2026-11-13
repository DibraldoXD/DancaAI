package com.dancaai.app.analysis

import com.dancaai.app.WeightLeg
import com.dancaai.app.WeightTrace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringWriter

class MarkingTraceLoggerTest {

    private fun trace(
        at: Long,
        raw: Float? = 0.8f,
        smooth: Float? = 0.78f,
        state: WeightLeg = WeightLeg.LEFT,
        transition: WeightLeg? = null,
        error: Boolean = false,
        pause: Boolean = false,
    ) = WeightTrace(at, raw, smooth, zDiff = 0.05f, state = state, transition = transition, isError = error, inPause = pause)

    @Test
    fun cabecalhoEDepoisUmaLinhaPorEvento() {
        val sw = StringWriter()
        val logger = MarkingTraceLogger(sw)
        logger.onFrame(trace(1_000))
        logger.onBeat(beatIndex = 3, audibleAtMs = 1_040)
        logger.close()

        val lines = sw.toString().trim().lines()
        assertEquals(MarkingTraceLogger.HEADER, lines[0])
        assertEquals("F,1000,0.8000,0.7800,0.0500,LEFT,,0,0,,,,,,,,", lines[1])
        assertEquals("B,1040,,,,,,,,3,,,,,,,", lines[2])
    }

    @Test
    fun tornozelosPernaEPousoSaemNasColunasNovas() {
        val logger = MarkingTraceLogger(StringWriter())
        val line = logger.frameLine(
            trace(900).copy(
                ankleLeftX = 0.4f, ankleLeftY = 0.9f, ankleRightX = 0.6f, ankleRightY = 0.91f,
                legLength = 0.4f,
                landings = listOf(FootStepTimer.Landing(Foot.RIGHT, 870, 2f)),
            ),
        )
        assertEquals("F,900,0.8000,0.7800,0.0500,LEFT,,0,0,,0.4000,0.9000,0.6000,0.9100,0.4000,D,870", line)
        assertEquals(MarkingTraceLogger.HEADER.split(",").size, line.split(",").size)
    }

    @Test
    fun colunasDaLinhaBatemComOCabecalho() {
        val cols = MarkingTraceLogger.HEADER.split(",").size
        val sw = StringWriter()
        val logger = MarkingTraceLogger(sw)
        logger.onFrame(trace(1))
        logger.onBeat(0, 2)
        logger.close()
        sw.toString().trim().lines().forEach { assertEquals(cols, it.split(",").size) }
    }

    @Test
    fun razaoNulaViraCampoVazioETransicaoEErroAparecem() {
        val logger = MarkingTraceLogger(StringWriter())
        val line = logger.frameLine(
            trace(5, raw = null, smooth = null, state = WeightLeg.LEFT, transition = WeightLeg.LEFT, error = true, pause = true),
        )
        assertEquals("F,5,,,0.0500,LEFT,LEFT,1,1,,,,,,,,", line)
    }

    @Test
    fun resumoDoErroTrazOContextoDosFramesAnteriores() {
        val logger = MarkingTraceLogger(StringWriter())
        val before = listOf(trace(1, smooth = 0.80f), trace(2, smooth = 0.51f))
        val summary = logger.errorSummary(trace(3, transition = WeightLeg.LEFT, error = true), before)
        assertTrue(summary.contains("t=3"))
        assertTrue(summary.contains("0.8000 0.5100"))
    }

    @Test
    fun depoisDeFechadoNaoGravaMais() {
        val sw = StringWriter()
        val logger = MarkingTraceLogger(sw)
        logger.close()
        val before = sw.toString()
        logger.onFrame(trace(1))
        logger.onBeat(1, 1)
        assertEquals(before, sw.toString())
    }
}
