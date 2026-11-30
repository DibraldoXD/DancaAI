package com.dancaai.app.analysis.posture

import com.dancaai.app.PostureIssue
import com.dancaai.app.PostureResult
import com.dancaai.app.PostureStatus
import com.dancaai.app.PostureValidator
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark

/**
 * Junta as regras geométricas e o modelo embarcado num único veredito de postura.
 *
 * É o lado Kotlin da arquitetura híbrida decidida na seção 7 de
 * `modelo_postura/treinar_multilabel.py`: cada desvio é decidido por quem ganha
 * nele. Ombro caído esquerdo e direito e inclinação lateral do tronco continuam
 * saindo do [PostureValidator]; ombros à frente passa a sair do [PostureModel].
 *
 * Por que a divisão não é arbitrária
 * ──────────────────────────────────
 * Ombro caído é o ângulo da linha dos ombros no plano da imagem, onde o MediaPipe
 * mede de fato — uma fórmula fechada e correta não tem como ser superada por um
 * modelo que aprende a mesma trigonometria com 8 pessoas. Ombros à frente depende
 * do eixo z, que o MediaPipe estima: a perspectiva exagera profundidade de perto e
 * a achata de longe, e por isso o limiar ótimo de Zdiff varia 3,8× dentro da faixa
 * de distância do dataset. Foi o que tirou esse desvio das regras no PR #13, e é
 * onde aprender compensa — o modelo recebe a distância como entrada e corrige a
 * perspectiva em vez de supô-la constante.
 *
 * Enquanto o `.tflite` não está nos assets, [analyze] devolve exatamente o que as
 * regras devolvem hoje. O app não ganha nem perde nada; é o estado atual.
 */
object PostureAnalyzer {

    /**
     * Acima desta probabilidade, ombros à frente é apontado ao praticante.
     *
     * 0,5 é **ponto de partida**, não valor calibrado: calibrá-lo é a atividade
     * A.3.3 do cronograma, e a tabela que `treinar_multilabel.py` imprime (precisão,
     * recall e fração de postura ruim liberada por limiar) é o insumo. O equilíbrio
     * não é simétrico — num app de treino, liberar postura ruim é o erro caro,
     * porque o praticante reforça justamente o vício que veio corrigir. Quando a
     * calibração existir, o valor desce para privilegiar recall.
     */
    const val SHOULDERS_FORWARD_THRESHOLD = 0.5f

    /**
     * Veredito final para uma pose.
     *
     * [model] nulo (modelo ausente dos assets) significa seguir só com as regras.
     */
    fun analyze(landmarks: List<NormalizedLandmark>, model: PostureModel?): PostureResult {
        val rules = PostureValidator.validate(landmarks)
        if (model == null) return rules
        return combine(
            rules = rules,
            forwardProbability = model.shouldersForwardProbability(landmarks),
            frontality = PostureFeatures.frontality(landmarks),
        )
    }

    /**
     * A composição em si, separada de [analyze] para ser testável sem aparelho e
     * sem TFLite: recebe os três resultados já medidos e decide.
     *
     * Três decisões embutidas aqui, todas deliberadas:
     *
     * 1. **Regras em `Unknown` vencem o modelo.** `Unknown` quer dizer landmark
     *    faltando ou visibilidade abaixo de 0,4 — a mesma pose ruim que o modelo
     *    leria, só que ele devolveria um número com aparência de confiança. Sem
     *    base para as regras, sem veredito nenhum.
     * 2. **O portão de frontalidade vale para o modelo também.** Inferir ombros à
     *    frente sobre alguém de perfil não faz mais sentido para um modelo do que
     *    fazia para a regra: o dataset de treino é só de capturas frontais, então
     *    de perfil o modelo extrapola. Aqui ele fica em silêncio, igual às regras.
     * 3. **O modelo só acrescenta, nunca remove.** Ele decide um desvio, o de
     *    ombros à frente; os outros três continuam inteiramente nas regras. Postura
     *    boa segue sendo o caso em que a lista final está vazia.
     */
    internal fun combine(
        rules: PostureResult,
        forwardProbability: Float?,
        frontality: Float?,
    ): PostureResult {
        if (rules is PostureResult.Unknown) return rules

        val frontalView = frontality != null && frontality >= PostureValidator.MIN_FRONTAL_RATIO
        val shouldersForward = frontalView &&
            forwardProbability != null &&
            forwardProbability > SHOULDERS_FORWARD_THRESHOLD

        val fromRules = (rules as? PostureResult.Bad)?.issues ?: emptyList()
        if (!shouldersForward) return rules

        // A ordem segue a do enum, para que o mesmo conjunto de desvios produza
        // sempre a mesma lista — o resumo da sessão e o histórico comparam listas.
        val issues = (fromRules + PostureIssue.SHOULDERS_FORWARD)
            .distinct()
            .sortedBy { it.ordinal }
        val status = (rules as? PostureResult.Bad)?.status ?: PostureStatus.WARNING
        return PostureResult.Bad(issues, status)
    }
}
