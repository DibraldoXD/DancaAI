package com.dancaai.app.analysis.posture

import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Optional
import kotlin.math.abs
import kotlin.math.max

/**
 * Amarra as features de postura do Kotlin às do Python.
 *
 * O modelo TFLite recebe um vetor de floats sem nomes. Uma permutação de colunas,
 * um denominador de normalização trocado (span por distância 2D entre ombros) ou
 * radianos onde o treino usou graus **não produzem erro**: o modelo responde
 * normalmente, com valores errados, e o sintoma é um retorno de postura errado na
 * tela do praticante. Este teste é o que transforma esse erro silencioso em teste
 * vermelho.
 *
 * O esperado vem de `app/src/test/resources/golden_vector_postura.txt`, gerado por
 * `modelo_postura/vetor_ouro_postura.py` a partir do mesmo `features_postura.py`
 * que monta as features do treino. As três poses são sintéticas — nenhum dado de
 * participante entra no repositório por causa deste teste.
 */
class PostureFeaturesTest {

    /**
     * Índices MediaPipe por nome de marco da planilha de coleta.
     *
     * Repetido de propósito, e não lido de [PostureFeatures]: é aqui que o teste
     * afirma qual índice cada coluna da planilha representa. Ler do código sob
     * teste faria o teste concordar com ele por construção, inclusive num erro.
     */
    private val indices = mapOf(
        "NAR" to 0,
        "ORE-E" to 7, "ORE-D" to 8,
        "OMB-E" to 11, "OMB-D" to 12,
        "QDR-E" to 23, "QDR-D" to 24,
        "JOE-E" to 25, "JOE-D" to 26,
        "TRN-E" to 27, "TRN-D" to 28,
    )

    private class Pose(val nome: String) {
        val marcos = linkedMapOf<String, MutableMap<String, Double>>()
        val coordenadas = linkedMapOf<String, Double>()
        val geometricas = linkedMapOf<String, Double>()
        val aux = linkedMapOf<String, Double>()
    }

    /**
     * Formato de texto e não JSON: num teste unitário JVM o `org.json` que vem no
     * `android.jar` é só um stub que lança exceção, então ler JSON aqui exigiria
     * uma dependência nova. Mesma escolha do vetor-ouro de movimentos.
     */
    private class Golden(texto: String) {
        val meta = mutableMapOf<String, String>()
        val poses = mutableListOf<Pose>()

        init {
            for (linha in texto.lineSequence()) {
                val limpa = linha.trim()
                when {
                    limpa.isEmpty() -> continue
                    limpa.startsWith("#meta ") -> {
                        val (chave, valor) = limpa.removePrefix("#meta ").split("=", limit = 2)
                        meta[chave] = valor
                    }
                    limpa.startsWith("#pose ") -> poses += Pose(limpa.removePrefix("#pose "))
                    limpa.startsWith("#") -> continue
                    else -> {
                        val (chave, valor) = limpa.split("=", limit = 2)
                        val pose = poses.last()
                        val partes = chave.split(".")
                        when (partes[0]) {
                            "lm" -> pose.marcos
                                .getOrPut(partes[1]) { mutableMapOf() }[partes[2]] =
                                valor.toDouble()
                            "coordenadas" -> pose.coordenadas[partes[1]] = valor.toDouble()
                            "geometricas" -> pose.geometricas[partes[1]] = valor.toDouble()
                            "aux" -> pose.aux[partes[1]] = valor.toDouble()
                            else -> throw IllegalStateException("chave desconhecida: $chave")
                        }
                    }
                }
            }
        }
    }

    private fun golden(): Golden {
        val stream = javaClass.classLoader!!.getResourceAsStream("golden_vector_postura.txt")
        assertNotNull(
            "golden_vector_postura.txt não encontrado. Gere com " +
                "`cd modelo_postura && python vetor_ouro_postura.py`.",
            stream,
        )
        return Golden(stream!!.bufferedReader().readText())
    }

    private fun landmark(x: Double, y: Double, z: Double) = NormalizedLandmark.create(
        x.toFloat(), y.toFloat(), z.toFloat(), Optional.of(0.9f), Optional.of(0.9f),
    )

    /** A pose do arquivo como o MediaPipe a entregaria: 33 landmarks. */
    private fun landmarksDe(pose: Pose): List<NormalizedLandmark> {
        val lista = MutableList(33) { landmark(0.5, 0.5, 0.0) }
        for ((marco, eixos) in pose.marcos) {
            val i = indices[marco] ?: throw IllegalStateException("marco sem índice: $marco")
            lista[i] = landmark(eixos.getValue("x"), eixos.getValue("y"), eixos.getValue("z"))
        }
        return lista
    }

    /**
     * Tolerância de um arredondamento float32, e nada além disso.
     *
     * As poses do arquivo já estão quantizadas em float32 pelo gerador (ver
     * `quantizar()` em `vetor_ouro_postura.py`), que é a precisão em que o
     * MediaPipe entrega os landmarks. Os dois lados partem então dos mesmos bits e
     * calculam em float64, e a única divergência possível é o arredondamento final
     * do vetor para float32: ~1e-7 relativo.
     *
     * Sem aquela quantização isto não fecharia: as features são diferenças entre
     * coordenadas quase iguais, o cancelamento amplifica a quantização da entrada
     * em três ordens de grandeza, e seria preciso afrouxar para ~1e-4 — frouxo o
     * bastante para deixar passar erro de fórmula de verdade.
     */
    private fun tolerancia(esperado: Double) = max(1e-6, abs(esperado) * 1e-6)

    private fun conferir(
        pose: Pose,
        set: PostureFeatures.FeatureSet,
        esperadas: Map<String, Double>,
    ) {
        val vetor = PostureFeatures.vectorOf(landmarksDe(pose), set)
        assertNotNull("${pose.nome}: vetor de $set veio nulo", vetor)
        val nomes = PostureFeatures.NAMES.getValue(set)

        assertEquals(
            "${pose.nome}: tamanho do vetor de $set",
            esperadas.size,
            vetor!!.size,
        )
        assertEquals(
            "ordem das features de $set difere do Python",
            esperadas.keys.toList(),
            nomes,
        )
        for ((i, nome) in nomes.withIndex()) {
            val esperado = esperadas.getValue(nome)
            assertEquals(
                "${pose.nome}: feature '$nome' (índice $i de $set)",
                esperado,
                vetor[i].toDouble(),
                tolerancia(esperado),
            )
        }
    }

    @Test
    fun `conjunto de coordenadas bate com o Python`() {
        val g = golden()
        assertEquals(34, g.meta.getValue("n_coordenadas").toInt())
        for (pose in g.poses) conferir(pose, PostureFeatures.FeatureSet.COORDINATES, pose.coordenadas)
    }

    @Test
    fun `conjunto geometrico bate com o Python`() {
        val g = golden()
        assertEquals(10, g.meta.getValue("n_geometricas").toInt())
        for (pose in g.poses) conferir(pose, PostureFeatures.FeatureSet.GEOMETRIC, pose.geometricas)
    }

    @Test
    fun `distancia da camera e a ultima coluna dos dois conjuntos`() {
        val g = golden()
        val nome = g.meta.getValue("nome_distancia")
        assertEquals(nome, PostureFeatures.DISTANCE_NAME)
        for (set in PostureFeatures.FeatureSet.entries) {
            assertEquals(
                "a distância tem de ser a última feature de $set",
                nome,
                PostureFeatures.NAMES.getValue(set).last(),
            )
        }
        // E o valor é o mesmo nos dois, já que é a mesma medida.
        for (pose in g.poses) {
            assertEquals(
                "${pose.nome}: tronco difere entre os conjuntos",
                pose.coordenadas.getValue(nome),
                pose.geometricas.getValue(nome),
                1e-12,
            )
        }
    }

    @Test
    fun `frontalidade bate com o Python`() {
        for (pose in golden().poses) {
            val esperado = pose.aux.getValue("razao_frontal")
            val obtido = PostureFeatures.frontality(landmarksDe(pose))
            assertNotNull("${pose.nome}: frontalidade veio nula", obtido)
            assertEquals(
                "${pose.nome}: razão span/tronco",
                esperado,
                obtido!!.toDouble(),
                tolerancia(esperado),
            )
        }
    }

    /**
     * A pose `girado` existe no vetor-ouro para este caso: o portão reprova, mas as
     * features continuam sendo montadas sem NaN. Quem decide descartar o veredito é
     * o [PostureAnalyzer], não a extração.
     */
    @Test
    fun `pose girada reprova no portao mas ainda produz features`() {
        val girado = golden().poses.single { it.nome == "girado" }
        val razao = PostureFeatures.frontality(landmarksDe(girado))!!
        assertEquals("a pose girada deveria reprovar no portão", true, razao < 0.60f)
        for (set in PostureFeatures.FeatureSet.entries) {
            val vetor = PostureFeatures.vectorOf(landmarksDe(girado), set)
            assertNotNull(vetor)
            for ((i, valor) in vetor!!.withIndex()) {
                assertEquals("feature $i de $set é NaN", false, valor.isNaN())
            }
        }
    }

    @Test
    fun `ombros colapsados nao produzem vetor`() {
        val pose = golden().poses.first()
        val lista = landmarksDe(pose).toMutableList()
        val ombro = lista[11]
        lista[12] = ombro  // de perfil extremo os dois ombros caem no mesmo ponto
        for (set in PostureFeatures.FeatureSet.entries) {
            assertNull(
                "com ombros colapsados o vetor de $set tem de ser nulo, não NaN",
                PostureFeatures.vectorOf(lista, set),
            )
        }
    }

    @Test
    fun `lista curta nao produz vetor`() {
        val curta = landmarksDe(golden().poses.first()).take(25)
        for (set in PostureFeatures.FeatureSet.entries) {
            assertNull(PostureFeatures.vectorOf(curta, set))
        }
        assertNull(PostureFeatures.frontality(curta))
    }
}
