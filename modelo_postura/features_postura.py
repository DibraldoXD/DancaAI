"""
Features de postura: a única definição delas.

Extraído da seção 3 de `treinar_multilabel.py` para que três consumidores partam
do mesmo código em vez de três cópias da mesma aritmética:

  1. o treino (`treinar_multilabel.py`);
  2. o gerador do vetor-ouro (`vetor_ouro_postura.py`), que congela a saída deste
     módulo num arquivo de teste;
  3. indiretamente, o Kotlin (`PostureFeatures.kt`), amarrado ao vetor-ouro.

Por que isso importa mais aqui que em quase todo o resto do projeto: o modelo
recebe um vetor de floats SEM NOMES. Uma permutação de colunas entre o Python e o
Kotlin não levanta exceção em lugar nenhum — o TFLite responde normalmente, com
valores errados, e o sintoma é um feedback de postura errado na tela do
praticante. Duplicar a aritmética é o modo mais fácil de produzir esse erro, e
este módulo existe para que não haja onde duplicá-la.

Dois detalhes de normalização que parecem inconsistência e não são:

  · O bloco de coordenadas divide pela distância 2D entre os ombros (`escala`),
    que é um comprimento de segmento.
  · As features geométricas dividem pelo `span` (|dx| entre ombros), porque é o
    span que as regras do app usam, e o conjunto geométrico foi feito para medir
    as mesmas grandezas que elas.

Mantidos como estavam de propósito: trocar um pelo outro mudaria silenciosamente
o significado das features de um modelo já calibrado.
"""
from __future__ import annotations

import numpy as np
import pandas as pd

# Marcos na ordem em que entram no bloco de coordenadas. Os nomes são os da
# planilha de coleta, montada em TrainingScreen.toSheetRow().
SUPERIORES = ["NAR", "ORE-E", "ORE-D", "OMB-E", "OMB-D", "QDR-E", "QDR-D"]
INFERIORES = ["JOE-E", "JOE-D", "TRN-E", "TRN-D"]

# Ordem exata das 9 features geométricas, que é também a ordem no vetor do modelo.
NOMES_GEOMETRICAS = [
    "angulo_ombros",
    "zdiff_norm",
    "tilt_lateral",
    "assimetria_z_ombros",
    "nariz_z_norm",
    "orelhas_z_norm",
    "orelha_ombro_dy_esq",
    "orelha_ombro_dy_dir",
    "razao_tronco_ombros",
]

# A distância da câmera entra nos dois conjuntos, como última coluna. Não é uma
# feature de postura: é o que permite ao modelo aprender a correção de perspectiva
# do eixo z que nenhum limiar fixo consegue. Maior = mais perto da câmera.
NOME_DISTANCIA = "tronco"

NOMES_COORDENADAS = [
    f"{m}_{eixo}" for m in SUPERIORES + INFERIORES for eixo in ("xn", "yn", "zn")
]

# Pisos de sanidade. Espelham MIN_SEGMENT_LENGTH do PostureValidator.kt: abaixo
# disso o segmento é degenerado (landmarks colapsados num ponto) e qualquer razão
# calculada sobre ele é ruído amplificado.
MIN_ESCALA = 1e-6
MIN_TRONCO = 1e-4


def _xyz(df: pd.DataFrame, marco: str) -> np.ndarray:
    return df[[f"{marco}_x", f"{marco}_y", f"{marco}_z"]].to_numpy(dtype=float)


def construir_conjuntos(df: pd.DataFrame) -> tuple[dict[str, pd.DataFrame], dict[str, np.ndarray]]:
    """Monta os conjuntos de features e as grandezas auxiliares.

    Devolve `(conjuntos, aux)`:

      · `conjuntos` tem as duas candidatas que o treino compara, cada uma já com
        a mediana preenchida nos NaN e com `tronco` acrescentado ao final. A
        ordem de inserção dos dicionários é garantida desde o Python 3.7, e é
        ela que define a ordem do vetor de entrada do modelo.
      · `aux` tem o que o baseline de regras e os relatórios precisam, sem
        recalcular nada: span, tronco, razão de frontalidade, ângulo de ombros,
        desnível com sinal e zdiff normalizado.

    Sobre o preenchimento pela mediana: é uma estatística DO DATASET, e por isso
    não tem equivalente no app, que vê um quadro por vez. O lado Android trata
    quadro degenerado como "sem veredito" em vez de inventar um valor central —
    ver PostureFeatures.kt. A consequência é que esse punhado de capturas do
    treino não corresponde a nada que o app vá produzir; são poucas e o
    alternativo (descartar a linha) tiraria rótulo de um dataset pequeno.
    """
    quadril_centro = (_xyz(df, "QDR-E") + _xyz(df, "QDR-D")) / 2.0
    ombro_esq, ombro_dir = _xyz(df, "OMB-E"), _xyz(df, "OMB-D")

    # Referencial do corpo: origem no meio do quadril, escala pela distância entre
    # ombros — remove distância da câmera e estatura, que senão viram o "sinal".
    escala = np.linalg.norm(ombro_esq[:, :2] - ombro_dir[:, :2], axis=1)
    escala = np.where(escala < MIN_ESCALA, np.nan, escala)

    dados_coord: dict[str, np.ndarray] = {}
    for m in SUPERIORES + INFERIORES:
        v = (_xyz(df, m) - quadril_centro) / escala[:, None]
        dados_coord[f"{m}_xn"], dados_coord[f"{m}_yn"], dados_coord[f"{m}_zn"] = (
            v[:, 0],
            v[:, 1],
            v[:, 2],
        )
    X_coord = pd.DataFrame(dados_coord, index=df.index)  # 33 coordenadas

    span = np.abs(ombro_dir[:, 0] - ombro_esq[:, 0])
    span_seguro = np.where(span < MIN_ESCALA, np.nan, span)
    ombro_dy = ombro_esq[:, 1] - ombro_dir[:, 1]  # positivo = ombro esquerdo mais baixo
    angulo_ombros = np.degrees(np.arctan2(ombro_dy, np.abs(ombro_dir[:, 0] - ombro_esq[:, 0])))
    z_ombros = (ombro_esq[:, 2] + ombro_dir[:, 2]) / 2.0
    z_quadril = quadril_centro[:, 2]
    zdiff_norm = (z_ombros - z_quadril) / span_seguro
    ombro_meio = (ombro_esq + ombro_dir) / 2.0
    tilt_lateral = np.degrees(
        np.arctan2(ombro_meio[:, 0] - quadril_centro[:, 0], quadril_centro[:, 1] - ombro_meio[:, 1])
    )
    orelha_esq, orelha_dir, nariz = _xyz(df, "ORE-E"), _xyz(df, "ORE-D"), _xyz(df, "NAR")
    tronco = np.linalg.norm(ombro_meio[:, :2] - quadril_centro[:, :2], axis=1)

    X_geo = pd.DataFrame(
        {
            "angulo_ombros": angulo_ombros,
            "zdiff_norm": zdiff_norm,
            "tilt_lateral": tilt_lateral,
            "assimetria_z_ombros": (ombro_esq[:, 2] - ombro_dir[:, 2]) / span_seguro,
            "nariz_z_norm": (nariz[:, 2] - z_quadril) / span_seguro,
            "orelhas_z_norm": ((orelha_esq[:, 2] + orelha_dir[:, 2]) / 2 - z_quadril) / span_seguro,
            "orelha_ombro_dy_esq": (orelha_esq[:, 1] - ombro_esq[:, 1]) / span_seguro,
            "orelha_ombro_dy_dir": (orelha_dir[:, 1] - ombro_dir[:, 1]) / span_seguro,
            "razao_tronco_ombros": tronco / span_seguro,
        },
        index=df.index,
    )

    # A contagem no nome exclui o `tronco`, acrescentado logo abaixo aos dois
    # conjuntos. Ver NOME_DISTANCIA.
    conjuntos = {"coordenadas (33) + dist": X_coord, "geométricas (9) + dist": X_geo}
    for nome, X in conjuntos.items():
        conjuntos[nome] = X.fillna(X.median(numeric_only=True))

    tronco_seguro = np.where(tronco < MIN_TRONCO, np.nan, tronco)
    aux = {
        "span": span,
        "tronco": tronco,
        "razao_frontal": np.nan_to_num(span / tronco_seguro, nan=0.0),
        "angulo_ombros": angulo_ombros,
        "ombro_dy": ombro_dy,
        "zdiff_norm": zdiff_norm,
    }

    # Depois do fillna, de propósito: `tronco` nunca é NaN (é uma norma de
    # diferenças, sempre definida), então preenchê-lo seria operação vazia, e
    # incluí-lo antes mudaria a mediana de nada — mas a ordem das colunas é
    # contrato com o modelo, e `tronco` é a última.
    for _conjunto in conjuntos.values():
        _conjunto[NOME_DISTANCIA] = tronco

    return conjuntos, aux
