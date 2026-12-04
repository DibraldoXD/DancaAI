package com.dancaai.app

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarker
import com.google.mediapipe.tasks.vision.poselandmarker.PoseLandmarkerResult
import kotlin.math.max

/**
 * Camada de desenho sobre o preview da câmera.
 *
 * Desenha apenas o que precisa estar ancorado no corpo — esqueleto, landmarks e
 * ombros coloridos pelo resultado da postura. O texto de feedback (postura,
 * transferência de peso, contadores) é responsabilidade do HUD em Compose, que
 * segue o design system do app; duplicar aqui produziria dois feedbacks
 * concorrentes na mesma tela.
 */
class OverlayView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    private var results: PoseLandmarkerResult? = null
    private var imageWidth: Int = 1
    private var imageHeight: Int = 1
    private var isFrontCamera: Boolean = false
    private var postureResult: PostureResult = PostureResult.Unknown

    // ── Paints ──────────────────────────────────────────────────────────────

    private val pointPaint = Paint().apply {
        color = Color.rgb(245, 117, 66)
        strokeWidth = 10f
        style = Paint.Style.FILL
    }

    private val linePaint = Paint().apply {
        color = Color.rgb(245, 66, 230)
        strokeWidth = 5f
        style = Paint.Style.STROKE
    }

    private val shoulderOkPaint = Paint().apply {
        color = Color.GREEN
        strokeWidth = 12f
        style = Paint.Style.FILL
    }

    private val shoulderWarnPaint = Paint().apply {
        color = Color.RED
        strokeWidth = 12f
        style = Paint.Style.FILL
    }

    // ── Métodos públicos ─────────────────────────────────────────────────────

    fun setResults(
        poseLandmarkerResults: PoseLandmarkerResult,
        imageWidth: Int,
        imageHeight: Int,
        isFrontCamera: Boolean = false
    ) {
        results = poseLandmarkerResults
        this.imageWidth = imageWidth
        this.imageHeight = imageHeight
        this.isFrontCamera = isFrontCamera
        invalidate()
    }

    fun updatePosture(result: PostureResult) {
        this.postureResult = result
        invalidate()
    }

    // ── Desenho ──────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val results = results ?: return
        if (results.landmarks().isEmpty()) return

        val scaleFactor = max(width * 1f / imageWidth, height * 1f / imageHeight)
        val offsetX = (width  - imageWidth  * scaleFactor) / 2f
        val offsetY = (height - imageHeight * scaleFactor) / 2f

        val landmarks = results.landmarks()[0]

        // 1. Conexões do esqueleto
        for (connection in PoseLandmarker.POSE_LANDMARKS) {
            val start = landmarks.getOrNull(connection!!.start()) ?: continue
            val end   = landmarks.getOrNull(connection.end())     ?: continue
            canvas.drawLine(
                toScreenX(start.x(), scaleFactor, offsetX),
                toScreenY(start.y(), scaleFactor, offsetY),
                toScreenX(end.x(),   scaleFactor, offsetX),
                toScreenY(end.y(),   scaleFactor, offsetY),
                linePaint
            )
        }

        // 2. Pontos dos landmarks
        for (landmark in landmarks) {
            canvas.drawCircle(
                toScreenX(landmark.x(), scaleFactor, offsetX),
                toScreenY(landmark.y(), scaleFactor, offsetY),
                8f,
                pointPaint
            )
        }

        // 3. Ombros coloridos conforme postura
        val isPostureBad = postureResult is PostureResult.Bad
        val shoulderPaint = if (isPostureBad) shoulderWarnPaint else shoulderOkPaint
        canvas.drawCircle(
            toScreenX(landmarks[11].x(), scaleFactor, offsetX),
            toScreenY(landmarks[11].y(), scaleFactor, offsetY),
            16f, shoulderPaint
        )
        canvas.drawCircle(
            toScreenX(landmarks[12].x(), scaleFactor, offsetX),
            toScreenY(landmarks[12].y(), scaleFactor, offsetY),
            16f, shoulderPaint
        )

    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private fun toScreenX(x: Float, scaleFactor: Float, offsetX: Float): Float {
        val normalizedX = if (isFrontCamera) 1f - x else x
        return normalizedX * imageWidth * scaleFactor + offsetX
    }

    private fun toScreenY(y: Float, scaleFactor: Float, offsetY: Float): Float {
        return y * imageHeight * scaleFactor + offsetY
    }
}