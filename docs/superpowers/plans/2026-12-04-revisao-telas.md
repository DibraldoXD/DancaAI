# Revisão de tela a tela — versão final de apresentação

Passada em 04/12/2026 sobre o estado da branch `feature/versao-final-apresentacao`,
depois das Tasks 1–9. Critério de busca, por tela: texto que revela vocabulário
interno, estado vazio sem explicação, número sem unidade, controle sem efeito,
rótulo que promete o que o app não faz, e a linha de versão do Perfil.

Telas percorridas: Onboarding, Home, Nova sessão, Enquadramento, Treino (inclusive
o que a `OverlayView` desenha), Resultado, Histórico, Detalhe de sessão e Perfil.

---

## Aplicados

Redação e estado vazio — entraram nesta task, sem mudança de comportamento.

1. **Onboarding, slide 1.** "Seu professor pessoal de dança de salão" prometia
   instrução; o app dá retorno sobre o que ele mede, e só em forró. Passou a
   "Treino solo de forró com retorno em tempo real sobre postura, peso e ritmo."

2. **Onboarding, slide 2, subtítulo.** "Sem nuvem — tudo no seu aparelho" é falso
   numa build com `SHEETS_WEBHOOK_URL` compilada — a mesma build em que o Perfil
   acende "coleta ativa". Passou a "A análise roda no seu aparelho", que vale nas
   duas builds e é o que o praticante precisa saber.

3. **Onboarding, slide 2, etapa 1.** "a ~2 metros" contradizia a decisão já tomada
   na Nova sessão (o critério é o enquadramento, não a distância, que depende da
   lente) e a janela que o `CameraGuide` agora mede. Passou à mesma redação da Nova
   sessão: apoiar em pé e afastar-se até o corpo inteiro caber no quadro.

4. **Onboarding, slide 2, etapa 3.** "Postura e ritmo" omitia transferência de peso
   e execução de movimentos, que estão entregues e são justamente o que a demo
   mostra. Passou a "Postura, transferência de peso, ritmo e passos".

5. **Home, cartão da semana.** "Score médio" era o único lugar do app que chamava
   o número de *score*; Resultado, Detalhe e o rodapé das medições chamam de
   **índice**. Dois nomes para a mesma grandeza na mesma jornada. Passou a "Índice
   médio". Além disso, o aviso abaixo quando há menos de dois dias medidos ainda
   dizia "assim que as sessões tiverem pontuação" (contradizendo o índice exibido
   com 1 dia treinado) e passou a "A linha de evolução aparece a partir de dois
   dias com medição nesta semana.", com a escala de `LineAreaChart` corrigida para
   `0..100` com clamp para não desenhar índices abaixo de 40 fora da área.

6. **Histórico, cartão dos 30 dias.** O número grande não dizia o que era —
   "ÚLTIMOS 30 DIAS" é o período, não a grandeza. Rótulo passou a "ÍNDICE MÉDIO ·
   30 DIAS". E o traço que aparece quando nada mediu ganhou uma linha explicando a
   ausência ("Nenhuma sessão deste período teve medição"), como a Home já fazia: um
   traço sozinho se lê como erro.

7. **Perfil, linha de versão.** Conferida, não alterada: `Dança AI v1.0 · coleta
   ativa` ou `· 100% offline`, acompanhando o que de fato sai do aparelho.

---

## Decisões para o autor

Mudança de comportamento ou de escopo — nada disso entrou sem resposta.

1. **`AngleCalculator` sem chamador.** A Task 8 tirou os oito ângulos em graus que
   eram desenhados sobre o corpo na tela de Treino — instrumentação de laboratório
   na tela que a banca mais vê. O cálculo ficou no repositório, com KDoc dizendo que
   é a implementação de referência citada na monografia e que não alimenta mais a
   interface. É desvio consciente do objetivo "zero código inalcançável". Removê-lo
   é apagar um arquivo e um import; mantê-lo é manter no repositório o cálculo que o
   texto descreve. **Mantido, à espera da sua decisão.**

2. **Grupo "Coleta de dados" visível a qualquer pessoa no Perfil.** Numa
   apresentação pública, quem pega o aparelho pode ligar o aparato de coleta. O
   subtítulo agora é honesto (Task 9) e a build da apresentação não envia nada, mas
   o interruptor continua a um toque. Esconder atrás de um gesto de
   desenvolvedor é mudança de comportamento, e a coleta ainda é usada nos treinos
   dos modelos. **Nada feito.**

3. **O rodapé das medições cita a calibração pendente.** "O peso de cada módulo
   será definido após a calibração com praticantes de forró" explica por que o total
   é média simples, mas expõe o planejamento interno a quem só quer dançar. Honesto;
   talvez longo para a tela. **Mantido.**

4. **A frase "A IA rastreia 33 pontos do seu corpo" (Onboarding, etapa 2).** É
   verdadeira e é vocabulário do MediaPipe. Para a banca, informa; para o praticante,
   não decide nada. **Mantida**, porque na apresentação o número ancora a explicação
   técnica.

5. **Modo Livre no cartão de movimentos.** Uma sessão em Livre mostra "modo livre,
   sem cobrança" em vez de um número, e o índice daquele módulo fica nulo — então o
   total da sessão sai da média dos outros três. É o comportamento desenhado, mas
   vale saber antes da demo: uma sessão em Livre nunca tem índice de movimentos.

---

## O que só se confirma em aparelho

Os testes JVM não carregam TFLite nem abrem a câmera. Ficam para a sua passada no
celular, antes da apresentação:

- `PostureFeatures → PostureModel → PostureAnalyzer` com o `postura.tflite` real.
- Guia de enquadramento com a janela nova (span ombro→tornozelo, 0,20–0,38).
- Vibração no beat, consumindo a preferência do Perfil.
- Metrônomo automático: contagem ao abrir o Treino e medição a partir do fim dela.
- Encerrar a sessão antes da contagem terminar: o Resultado deve cair no aviso de
  "nenhuma medição registrada", sem nenhum `0%`.
