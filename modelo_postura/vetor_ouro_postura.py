"""
Congela a saída de `features_postura.py` num arquivo que o teste do Kotlin lê.

Uso:
    python vetor_ouro_postura.py        # grava app/src/test/resources/

Por que existe
──────────────
O modelo de postura recebe um vetor de floats SEM NOMES. Se o Kotlin montar as
mesmas features em outra ordem, com outro denominador de normalização ou em
radianos onde o treino usou graus, nada falha: o TFLite responde normalmente, com
valores errados, e o praticante recebe um retorno de postura errado. Este arquivo
é o que transforma esse erro silencioso em teste vermelho, do mesmo jeito que
`training/movement_classifier/vetor_ouro.py` faz para os passos.

O vetor sai de `features_postura.construir_conjuntos`, o mesmo código que o treino
usa — atestar uma cópia das fórmulas não provaria nada sobre o modelo embarcado.

Nenhum dado de participante entra aqui
──────────────────────────────────────
As três poses são sintéticas, escritas à mão a partir de um esqueleto
paramétrico. Elas cobrem de propósito os três regimes que decidem o
comportamento do app:

  · `frontal_perto`  — tronco 0,164: o extremo PERTO da faixa que o dataset
    cobre, onde o z do MediaPipe exagera a profundidade. Ombros à frente e
    ombro esquerdo caído ao mesmo tempo, porque os rótulos são independentes.
  · `frontal_longe`  — tronco 0,098: o extremo LONGE da mesma faixa, postura
    boa. Os dois juntos fixam no teste a amplitude de `tronco` em que o modelo
    foi treinado; fora dela ele extrapola.
  · `girado`         — razão span/tronco abaixo de 0,60, isto é, reprovado pelo
    portão de frontalidade. Serve para o teste do Kotlin verificar que as
    features continuam sendo montadas sem NaN mesmo quando o veredito do modelo
    será descartado.

Os valores são todos distintos entre marcos e entre eixos, e os lados esquerdo e
direito são assimétricos. Isso é o que faz uma permutação de colunas mudar o
resultado — com um esqueleto simétrico, trocar `OMB-E` por `OMB-D` passaria.
"""
from __future__ import annotations

from pathlib import Path

import numpy as np
import pandas as pd

import features_postura

DESTINO = (
    Path(__file__).resolve().parents[1]
    / "app" / "src" / "test" / "resources" / "golden_vector_postura.txt"
)


def pose(
    *,
    quadril_x: float,
    quadril_y: float,
    tronco: float,
    meio_span: float,
    desnivel_ombros: float,
    z_ombros: float,
    z_quadril: float,
    assimetria_z: float,
    cabeca_frente: float,
    deslocamento_lateral: float,
) -> dict[str, float]:
    """Esqueleto paramétrico de 11 marcos, nas colunas da planilha de coleta.

    `desnivel_ombros` positivo deixa o ombro ESQUERDO mais baixo (y maior, porque
    y cresce para baixo na imagem) — o sinal que distingue OE de OD.
    `deslocamento_lateral` move os ombros em x sobre o quadril, que é a
    inclinação lateral do tronco.
    """
    ombro_y = quadril_y - tronco
    ombro_meio_x = quadril_x + deslocamento_lateral
    esq_x, dir_x = ombro_meio_x + meio_span, ombro_meio_x - meio_span
    return {
        # Cabeça: x levemente fora do eixo e z à frente dos ombros, para que
        # `nariz_z_norm` e `orelhas_z_norm` não sejam zero nem iguais entre si.
        "NAR_x": ombro_meio_x + 0.004,
        "NAR_y": ombro_y - 0.118,
        "NAR_z": z_ombros - cabeca_frente,
        "ORE-E_x": esq_x - 0.022,
        "ORE-E_y": ombro_y - 0.142,
        "ORE-E_z": z_ombros - cabeca_frente + 0.013,
        "ORE-D_x": dir_x + 0.027,
        "ORE-D_y": ombro_y - 0.139,
        "ORE-D_z": z_ombros - cabeca_frente + 0.019,
        "OMB-E_x": esq_x,
        "OMB-E_y": ombro_y + desnivel_ombros,
        "OMB-E_z": z_ombros + assimetria_z / 2.0,
        "OMB-D_x": dir_x,
        "OMB-D_y": ombro_y - desnivel_ombros,
        "OMB-D_z": z_ombros - assimetria_z / 2.0,
        "QDR-E_x": quadril_x + meio_span * 0.62,
        "QDR-E_y": quadril_y + 0.006,
        "QDR-E_z": z_quadril + 0.011,
        "QDR-D_x": quadril_x - meio_span * 0.58,
        "QDR-D_y": quadril_y - 0.006,
        "QDR-D_z": z_quadril - 0.011,
        # Membros inferiores: entram só no conjunto de coordenadas. Joelhos e
        # tornozelos com aberturas diferentes dos dois lados, porque um passo de
        # forró raramente tem as pernas espelhadas.
        "JOE-E_x": quadril_x + meio_span * 0.71,
        "JOE-E_y": quadril_y + tronco * 0.93,
        "JOE-E_z": z_quadril + 0.034,
        "JOE-D_x": quadril_x - meio_span * 0.49,
        "JOE-D_y": quadril_y + tronco * 0.88,
        "JOE-D_z": z_quadril - 0.028,
        "TRN-E_x": quadril_x + meio_span * 0.83,
        "TRN-E_y": quadril_y + tronco * 1.84,
        "TRN-E_z": z_quadril + 0.057,
        "TRN-D_x": quadril_x - meio_span * 0.41,
        "TRN-D_y": quadril_y + tronco * 1.79,
        "TRN-D_z": z_quadril - 0.046,
    }


POSES: dict[str, dict[str, float]] = {
    # Extremo PERTO da faixa do dataset, com dois desvios simultâneos.
    "frontal_perto": pose(
        quadril_x=0.503,
        quadril_y=0.571,
        tronco=0.164,
        meio_span=0.058,
        desnivel_ombros=0.0137,
        z_ombros=-0.191,
        z_quadril=0.042,
        assimetria_z=0.026,
        cabeca_frente=0.112,
        deslocamento_lateral=0.009,
    ),
    # Extremo LONGE, postura boa: ombros nivelados, z quase igual ao do quadril.
    "frontal_longe": pose(
        quadril_x=0.487,
        quadril_y=0.608,
        tronco=0.098,
        meio_span=0.0335,
        desnivel_ombros=0.0011,
        z_ombros=-0.026,
        z_quadril=0.018,
        assimetria_z=0.004,
        cabeca_frente=0.061,
        deslocamento_lateral=-0.002,
    ),
    # Girado: span projetado pequeno, razão span/tronco abaixo de 0,60.
    "girado": pose(
        quadril_x=0.512,
        quadril_y=0.584,
        tronco=0.151,
        meio_span=0.0215,
        desnivel_ombros=0.0074,
        z_ombros=-0.084,
        z_quadril=0.031,
        assimetria_z=0.138,
        cabeca_frente=0.093,
        deslocamento_lateral=0.014,
    ),
}

CHAVE_CONJUNTO = {
    "coordenadas": "coordenadas (33) + dist",
    "geometricas": "geométricas (9) + dist",
}


def quantizar(pose: dict[str, float]) -> dict[str, float]:
    """Arredonda a pose para float32, que é a precisão em que o app a recebe.

    Sem isto o teste do Kotlin não pode ser apertado. O MediaPipe entrega
    `NormalizedLandmark` em `float`, então o Kotlin parte de float32 enquanto o
    Python partiria do decimal exato — e as features são DIFERENÇAS entre
    coordenadas quase iguais (nariz menos centro do quadril, por exemplo, ~0,008
    sobre valores de ~0,5). O cancelamento amplifica a quantização da entrada em
    três ordens de grandeza, e a divergência resultante (~1e-5 relativo) obrigaria
    a uma tolerância frouxa o bastante para esconder erro de fórmula de verdade.

    Quantizando aqui, os dois lados partem dos mesmos bits, a aritmética corre em
    float64 nos dois, e sobra só o arredondamento final para float32 — 1e-7
    relativo, que é o que a tolerância do teste reflete.
    """
    return {coluna: float(np.float32(valor)) for coluna, valor in pose.items()}


def main() -> None:
    poses = {nome: quantizar(pose) for nome, pose in POSES.items()}
    df = pd.DataFrame(list(poses.values()), index=list(poses))
    conjuntos, aux = features_postura.construir_conjuntos(df)
    coord = conjuntos[CHAVE_CONJUNTO["coordenadas"]]
    geo = conjuntos[CHAVE_CONJUNTO["geometricas"]]

    linhas = [
        "# Gerado por modelo_postura/vetor_ouro_postura.py.",
        "# NÃO edite à mão: rode o script.",
        "# As poses são sintéticas — nenhum dado de participante aqui.",
        "#meta n_poses=" + str(len(poses)),
        "#meta conjuntos=" + ",".join(CHAVE_CONJUNTO),
        "#meta n_coordenadas=" + str(coord.shape[1]),
        "#meta n_geometricas=" + str(geo.shape[1]),
        "#meta nome_distancia=" + features_postura.NOME_DISTANCIA,
    ]

    # `float()` antes do `repr`: o repr de um escalar do numpy 2.x sai como
    # 'np.float64(0.5)', que o parser do lado Kotlin não leria.
    for ordem, nome in enumerate(poses):
        linhas.append("#pose " + nome)
        for coluna, valor in poses[nome].items():
            marco, eixo = coluna.rsplit("_", 1)
            linhas.append("lm." + marco + "." + eixo + "=" + repr(float(valor)))
        for apelido, chave in CHAVE_CONJUNTO.items():
            tabela = conjuntos[chave]
            for coluna in tabela.columns:
                linhas.append(apelido + "." + coluna + "=" + repr(float(tabela.at[nome, coluna])))
        # Grandezas que o app calcula por conta própria para decidir se avalia a
        # pose. Ficam no arquivo para o Kotlin conferir o portão, não o modelo.
        for chave in ("span", "tronco", "razao_frontal"):
            linhas.append("aux." + chave + "=" + repr(float(aux[chave][ordem])))

    DESTINO.parent.mkdir(parents=True, exist_ok=True)
    with open(DESTINO, "w", encoding="utf-8", newline="\n") as arquivo:
        arquivo.write("\n".join(linhas) + "\n")
    print("Vetor-ouro gravado em " + str(DESTINO))
    print("  {} poses x ({} + {}) features".format(len(poses), coord.shape[1], geo.shape[1]))


if __name__ == "__main__":
    main()
