package com.dancaai.app.analysis.posture

import android.content.Context
import android.util.Log
import com.dancaai.app.PostureIssue
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Classificador embarcado de desvios posturais.
 *
 * Carrega o `.tflite` treinado por `modelo_postura/treinar_multilabel.py` e devolve
 * uma probabilidade por desvio. **A normalização está dentro do grafo**: as
 * features vão cruas, sem escalar, e replicar média/desvio aqui à mão seria
 * aplicá-las duas vezes.
 *
 * Três saídas, uma usada
 * ──────────────────────
 * O modelo é multirrótulo e prevê os três desvios, mas na arquitetura híbrida o
 * app consome só [PostureIssue.SHOULDERS_FORWARD]. Ombro caído esquerdo e direito
 * continuam vindo das regras do [com.dancaai.app.PostureValidator], que medem o
 * ângulo da linha dos ombros no plano (x,y) — onde o MediaPipe mede de fato, e
 * onde uma fórmula fechada e correta não tem como ser superada por um modelo
 * treinado com 8 pessoas. Ombros à frente depende do eixo z, que o MediaPipe
 * *estima* com viés de perspectiva, e é ali que aprender compensa.
 *
 * As outras duas saídas ficam disponíveis em [probabilities] de propósito: quando
 * o dataset crescer, a comparação por desvio pode mudar, e aí é questão de trocar
 * quem decide — não de retreinar.
 *
 * O modelo não vai para o repositório público
 * ───────────────────────────────────────────
 * O `.tflite` é treinado sobre dados corporais de participantes, e o `.gitignore`
 * de `modelo_postura/` barra esse tipo de artefato. O arquivo é copiado para
 * `app/src/main/assets/` por quem compila, como já acontece com o classificador de
 * movimentos.
 *
 * Por isso [load] devolve `null` em vez de lançar: uma instalação feita a partir do
 * repositório público, sem o modelo, roda sem o retorno de ombros à frente — é o
 * mesmo silêncio que o app tem hoje, não uma regressão nem um crash.
 */
class PostureModel private constructor(
    private val interpreter: Interpreter,
    /** Conjunto de features que este arquivo espera, deduzido da forma da entrada. */
    val featureSet: PostureFeatures.FeatureSet,
) : Closeable {

    private val input = ByteBuffer
        .allocateDirect(featureSet.size * BYTES_PER_FLOAT)
        .order(ByteOrder.nativeOrder())

    private val output = Array(1) { FloatArray(OUTPUTS.size) }

    /**
     * Probabilidade de cada desvio, na ordem de [OUTPUTS].
     *
     * `null` quando a pose não dá para medir — ver [PostureFeatures.vectorOf].
     */
    fun probabilities(landmarks: List<NormalizedLandmark>): FloatArray? {
        val features = PostureFeatures.vectorOf(landmarks, featureSet) ?: return null

        input.rewind()
        for (value in features) input.putFloat(value)
        input.rewind()

        interpreter.run(input, output)
        return output[0].copyOf()
    }

    /**
     * Probabilidade de ombros à frente, a única saída que o app consome hoje.
     *
     * `null` quando a pose não dá para medir.
     */
    fun shouldersForwardProbability(landmarks: List<NormalizedLandmark>): Float? =
        probabilities(landmarks)?.get(OUTPUTS.indexOf(PostureIssue.SHOULDERS_FORWARD))

    override fun close() = interpreter.close()

    companion object {
        private const val TAG = "PostureModel"
        private const val BYTES_PER_FLOAT = 4
        const val ASSET_NAME = "postura.tflite"

        /**
         * Saídas do modelo na ordem exata de `DESVIOS` em `treinar_multilabel.py`
         * (`["OE", "OD", "OF"]`).
         *
         * Reaproveita [PostureIssue] em vez de criar um enum paralelo: os nomes
         * dessas constantes são os identificadores gravados no banco, e um segundo
         * vocabulário para os mesmos três desvios só criaria pontos de tradução
         * onde errar.
         */
        val OUTPUTS = listOf(
            PostureIssue.LEFT_SHOULDER_DROP,
            PostureIssue.RIGHT_SHOULDER_DROP,
            PostureIssue.SHOULDERS_FORWARD,
        )

        /**
         * Carrega o modelo dos assets, ou devolve `null` se não estiver lá ou não
         * casar com o que este código espera.
         *
         * A conferência de forma não é zelo excessivo: o modelo recebe um vetor de
         * floats sem nomes, então um `.tflite` de outra versão do treino — com
         * outro número de features ou de saídas — responderia normalmente, com
         * valores errados e sem erro em lugar nenhum. O número de entradas é
         * também o que identifica o conjunto de features a montar, então um
         * arquivo de tamanho inesperado não tem leitura possível.
         */
        fun load(context: Context): PostureModel? {
            val interpreter = try {
                context.assets.openFd(ASSET_NAME).use { descriptor ->
                    descriptor.createInputStream().use { stream ->
                        val buffer = stream.channel.map(
                            FileChannel.MapMode.READ_ONLY,
                            descriptor.startOffset,
                            descriptor.declaredLength,
                        )
                        Interpreter(buffer)
                    }
                }
            } catch (e: Exception) {
                Log.i(
                    TAG,
                    "Modelo '$ASSET_NAME' não disponível — o app segue sem retorno de " +
                        "ombros à frente. Copie o arquivo exportado por " +
                        "modelo_postura/treinar_multilabel.py para app/src/main/assets/.",
                    e,
                )
                return null
            }

            val features = interpreter.getInputTensor(0).shape().last()
            val outputs = interpreter.getOutputTensor(0).shape().last()
            val featureSet = PostureFeatures.FeatureSet.ofSize(features)
            if (featureSet == null || outputs != OUTPUTS.size) {
                Log.e(
                    TAG,
                    "Modelo incompatível: entrada de $features floats e $outputs saídas. " +
                        "Esperava ${PostureFeatures.FeatureSet.COORDINATES.size} ou " +
                        "${PostureFeatures.FeatureSet.GEOMETRIC.size} features e " +
                        "${OUTPUTS.size} saídas. Provavelmente é de outra versão do " +
                        "treino — não vou usá-lo.",
                )
                interpreter.close()
                return null
            }
            Log.i(TAG, "Modelo de postura carregado: conjunto $featureSet ($features features).")
            return PostureModel(interpreter, featureSet)
        }
    }
}
