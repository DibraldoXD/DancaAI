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
 * O `postura.tflite` não é versionado aqui: foi treinado sobre dados corporais
 * dos participantes da coleta e este repositório é público (ver `.gitignore`).
 * Sem ele nos assets, [analyze] devolve exatamente o que as regras devolvem, que
 * em ombros à frente é silêncio — o app não quebra, só não comenta esse desvio.
 */
object PostureAnalyzer {

    /**
     * Acima desta probabilidade, ombros à frente é apontado ao praticante.
     *
     * 0,25 é **valor calibrado** (atividade A.3.3), e não o 0,5 de partida. Sai de
     * `treinar_multilabel.py` como o maior f2 entre os limiares cuja precisão
     * supera 1,5× a prevalência do desvio: f2 pesa recall 2× a precisão porque num
     * app de treino liberar postura ruim é o erro caro — o praticante reforça o
     * vício que veio corrigir — e o piso de precisão impede que esse peso degenere
     * em acusar quase todas as poses. O máximo de f1, que não conhece o piso, cai
     * no mesmo limiar, e ele foi o mesmo nas 5 sementes do estudo de estabilidade.
     *
     * No ponto escolhido: precisão 0,383, recall 0,790. Dois de cada cinco avisos
     * estão errados, o que é ruim, mas a postura ruim que passa sem aviso cai de
     * 0,578 (só regras) para 0,158 — e até aqui o app não dizia nada sobre este
     * desvio. Em 0,5 o modelo seria praticamente mudo: as probabilidades não
     * passam de ~0,45.
     *
     * Recalibrar é obrigatório se o `.tflite` dos assets for trocado: a escala de
     * probabilidade muda de treino para treino, e um limiar afinado em outro
     * arquivo não vale para o novo.
     */
    const val SHOULDERS_FORWARD_THRESHOLD = 0.25f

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
