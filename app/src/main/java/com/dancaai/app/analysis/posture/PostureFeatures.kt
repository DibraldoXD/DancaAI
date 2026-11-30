package com.dancaai.app.analysis.posture

import com.dancaai.app.PostureValidator
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Monta o vetor de entrada do modelo de postura, na ordem exata do treino.
 *
 * Tradução literal de `construir_conjuntos()` em `modelo_postura/features_postura.py`.
 * A ordem **não é convenção**: o TFLite recebe floats sem nomes, então uma
 * permutação aqui não dá erro em lugar nenhum — o modelo responde normalmente,
 * com valores errados, e o praticante vê um retorno de postura errado. É o
 * `PostureFeaturesTest` (vetor-ouro gerado pelo Python) que transforma esse erro
 * silencioso em teste vermelho.
 *
 * Dois conjuntos, porque o treino compara os dois
 * ───────────────────────────────────────────────
 * Qual deles vence só se sabe ao rodar `treinar_multilabel.py`, e a resposta pode
 * mudar quando o dataset crescer. Em vez de fixar um palpite, os dois estão
 * implementados e o [PostureModel] escolhe pela forma do tensor de entrada do
 * arquivo embarcado — 34 floats é [FeatureSet.COORDINATES], 10 é
 * [FeatureSet.GEOMETRIC]. Trocar de modelo não exige tocar em Kotlin.
 *
 * Os dois denominadores de normalização são diferentes de propósito
 * ────────────────────────────────────────────────────────────────
 * O bloco de coordenadas divide pela distância 2D entre os ombros; as features
 * geométricas dividem pelo span (|dx| entre ombros), que é o que as regras do app
 * usam. A diferença vem do Python e é mantida: uniformizar aqui mudaria em
 * silêncio o significado das features de um modelo já treinado.
 */
object PostureFeatures {

    /**
     * Marcos na ordem do bloco de coordenadas, com o índice MediaPipe de cada um.
     *
     * Os nomes são os da planilha de coleta (ver `TrainingScreen.toSheetRow`), e os
     * índices são os mesmos que alimentaram as capturas rotuladas — `E` é o lado
     * esquerdo (índices ímpares do MediaPipe), `D` o direito.
     */
    private val LANDMARKS = listOf(
        "NAR" to 0,
        "ORE-E" to 7, "ORE-D" to 8,
        "OMB-E" to 11, "OMB-D" to 12,
        "QDR-E" to 23, "QDR-D" to 24,
        "JOE-E" to 25, "JOE-D" to 26,
        "TRN-E" to 27, "TRN-D" to 28,
    )

    private const val LEFT_EAR = 7
    private const val RIGHT_EAR = 8
    private const val LEFT_SHOULDER = 11
    private const val RIGHT_SHOULDER = 12
    private const val LEFT_HIP = 23
    private const val RIGHT_HIP = 24
    private const val NOSE = 0

    /** Maior índice usado; abaixo disso não há como montar o vetor. */
    private const val REQUIRED_LANDMARKS = 29

    /**
     * Pisos de sanidade, espelhando `MIN_ESCALA`/`MIN_TRONCO` do módulo Python.
     *
     * Abaixo deles o segmento é degenerado e as razões viram ruído amplificado. O
     * treino preenche esses casos com a mediana do dataset; o app **não pode** —
     * mediana é estatística do conjunto, e aqui há um quadro por vez. Por isso
     * [vectorOf] devolve `null`: sem veredito é melhor que veredito inventado.
     */
    private const val MIN_SCALE = 1e-6
    private const val MIN_TORSO = 1e-4

    /** Qual conjunto de features o modelo embarcado espera. */
    enum class FeatureSet(val size: Int) {
        /** 33 coordenadas normalizadas + distância da câmera. */
        COORDINATES(34),

        /** 9 grandezas geométricas + distância da câmera. */
        GEOMETRIC(10),
        ;

        companion object {
            /** O conjunto de [size] floats, ou `null` se nenhum tem esse tamanho. */
            fun ofSize(size: Int): FeatureSet? = entries.firstOrNull { it.size == size }
        }
    }

    /**
     * Última coluna dos dois conjuntos: a distância da câmera, não uma medida de
     * postura.
     *
     * Ela existe para o modelo poder aprender a correção de perspectiva do eixo z
     * que nenhum limiar fixo consegue — foi a variação de 3,8× no limiar ótimo de
     * Zdiff com a distância que tirou ombros à frente das regras. Maior = mais
     * perto da câmera.
     */
    const val DISTANCE_NAME = "tronco"

    /**
     * Nomes na ordem de [vectorOf], para conferir contra a lista que o
     * `treinar_multilabel.py` imprime no fim ("Ordem das entradas do modelo").
     */
    val NAMES: Map<FeatureSet, List<String>> = mapOf(
        FeatureSet.COORDINATES to buildList {
            for ((name, _) in LANDMARKS) {
                add("${name}_xn")
                add("${name}_yn")
                add("${name}_zn")
            }
            add(DISTANCE_NAME)
        },
        FeatureSet.GEOMETRIC to listOf(
            "angulo_ombros",
            "zdiff_norm",
            "tilt_lateral",
            "assimetria_z_ombros",
            "nariz_z_norm",
            "orelhas_z_norm",
            "orelha_ombro_dy_esq",
            "orelha_ombro_dy_dir",
            "razao_tronco_ombros",
            DISTANCE_NAME,
        ),
    )

    /**
     * O quanto o praticante está de frente, pelas mesmas medidas do validador.
     *
     * `null` quando a lista de landmarks é curta demais. O cálculo da razão em si
     * fica em [PostureValidator.frontalityRatio] de propósito: o portão do modelo
     * e o das regras têm de usar a mesma definição, senão passam a discordar sobre
     * quando a pose é avaliável.
     */
    fun frontality(landmarks: List<NormalizedLandmark>): Float? {
        if (landmarks.size < REQUIRED_LANDMARKS) return null
        val body = Body(landmarks)
        return PostureValidator.frontalityRatio(body.span.toFloat(), body.torso.toFloat())
    }

    /**
     * Converte uma pose no vetor de entrada do modelo.
     *
     * `null` quando a pose não dá para medir: lista curta, ombros colapsados num
     * ponto (de perfil extremo ou landmark perdido) ou tronco degenerado. O
     * chamador deve seguir sem veredito do modelo — ver [PostureAnalyzer].
     */
    fun vectorOf(landmarks: List<NormalizedLandmark>, set: FeatureSet): FloatArray? {
        if (landmarks.size < REQUIRED_LANDMARKS) return null
        val body = Body(landmarks)
        if (body.scale < MIN_SCALE || body.span < MIN_SCALE || body.torso < MIN_TORSO) return null

        val out = FloatArray(set.size)
        var at = 0
        fun put(value: Double) {
            out[at++] = value.toFloat()
        }

        when (set) {
            FeatureSet.COORDINATES -> for ((_, index) in LANDMARKS) {
                val lm = landmarks[index]
                put((lm.x() - body.hipX) / body.scale)
                put((lm.y() - body.hipY) / body.scale)
                put((lm.z() - body.hipZ) / body.scale)
            }

            FeatureSet.GEOMETRIC -> {
                val leftEar = landmarks[LEFT_EAR]
                val rightEar = landmarks[RIGHT_EAR]
                put(body.shoulderAngleDeg)
                put(body.zDiffNorm)
                put(body.lateralTiltDeg)
                put((body.leftShoulderZ - body.rightShoulderZ) / body.span)
                put((landmarks[NOSE].z().toDouble() - body.hipZ) / body.span)
                put(
                    ((leftEar.z().toDouble() + rightEar.z().toDouble()) / 2.0 - body.hipZ) /
                        body.span
                )
                put((leftEar.y().toDouble() - body.leftShoulderY) / body.span)
                put((rightEar.y().toDouble() - body.rightShoulderY) / body.span)
                put(body.torso / body.span)
            }
        }

        put(body.torso)
        check(at == set.size) { "montou $at features, esperava ${set.size}" }
        return out
    }

    /**
     * Grandezas intermediárias da pose, em `Double`.
     *
     * `Double` e não `Float` porque o Python calcula em float64 e só o vetor final
     * vira float32 — acumular em `Float` aqui faria o vetor-ouro divergir na
     * quinta casa e o teste passaria a depender de tolerância frouxa, que é
     * exatamente o que ele não pode ter.
     */
    private class Body(landmarks: List<NormalizedLandmark>) {
        private val leftShoulder = landmarks[LEFT_SHOULDER]
        private val rightShoulder = landmarks[RIGHT_SHOULDER]
        private val leftHip = landmarks[LEFT_HIP]
        private val rightHip = landmarks[RIGHT_HIP]

        // Cada componente promovido a `Double` ANTES de qualquer conta. Somar dois
        // `Float` em Kotlin dá um `Float`, e dividir o resultado por `2.0` promove
        // só depois — o ponto médio sairia arredondado em float32 enquanto o Python
        // o calcula em float64. A diferença é de 1e-8 na coordenada, mas as features
        // são diferenças entre coordenadas quase iguais e um `atan2` as amplifica
        // ~400×: foi assim que o PostureFeaturesTest pegou esta versão errada.
        private val leftShoulderX = leftShoulder.x().toDouble()
        val leftShoulderY = leftShoulder.y().toDouble()
        val leftShoulderZ = leftShoulder.z().toDouble()
        private val rightShoulderX = rightShoulder.x().toDouble()
        val rightShoulderY = rightShoulder.y().toDouble()
        val rightShoulderZ = rightShoulder.z().toDouble()

        val hipX = (leftHip.x().toDouble() + rightHip.x().toDouble()) / 2.0
        val hipY = (leftHip.y().toDouble() + rightHip.y().toDouble()) / 2.0
        val hipZ = (leftHip.z().toDouble() + rightHip.z().toDouble()) / 2.0

        private val shoulderMidX = (leftShoulderX + rightShoulderX) / 2.0
        private val shoulderMidY = (leftShoulderY + rightShoulderY) / 2.0
        private val shoulderZ = (leftShoulderZ + rightShoulderZ) / 2.0

        /** Distância 2D entre ombros: denominador do bloco de coordenadas. */
        val scale = hypot(leftShoulderX - rightShoulderX, leftShoulderY - rightShoulderY)

        /** |dx| entre ombros: denominador das features geométricas e das regras. */
        val span = abs(rightShoulderX - leftShoulderX)

        val torso = hypot(shoulderMidX - hipX, shoulderMidY - hipY)

        /** Positivo quando o ombro esquerdo está mais baixo (y cresce para baixo). */
        val shoulderAngleDeg = Math.toDegrees(atan2(leftShoulderY - rightShoulderY, span))

        val zDiffNorm = (shoulderZ - hipZ) / span

        val lateralTiltDeg = Math.toDegrees(atan2(shoulderMidX - hipX, hipY - shoulderMidY))
    }
}
