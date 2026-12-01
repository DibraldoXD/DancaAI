"""
Classificador multirrótulo de postura — Dança AI (TCC02, atividade A.1.3).

Substitui o baseline multiclasse, que estava errado na premissa: no uso real do
app os desvios coexistem (ombro esquerdo caído E ombro à frente ao mesmo tempo).
Aqui cada desvio vira um detector binário independente, e "postura boa" é o caso
em que nenhum detector dispara — não uma quarta classe concorrente.

Saídas deste script:
  1. Quais coordenadas realmente importam para cada desvio (importância por
     permutação), respondendo se vale carregar os 33 valores ou um subconjunto.
  2. Comparação justa contra o PostureValidator, que também é multirrótulo.
  3. Modelo TFLite pronto para embarcar, com a normalização embutida no grafo.

Dependências: pandas, numpy, scikit-learn, tensorflow (todas já no Colab).
"""

# %% ────────────────────────────── imports ──────────────────────────────

import hashlib
import sys
import tempfile
from datetime import datetime

import numpy as np
import pandas as pd
import tensorflow as tf
from sklearn.linear_model import LogisticRegression
from sklearn.inspection import permutation_importance
from sklearn.metrics import (
    average_precision_score,
    f1_score,
    fbeta_score,
    precision_recall_fscore_support,
    roc_auc_score,
)
from sklearn.model_selection import GroupKFold
from sklearn.pipeline import make_pipeline
from sklearn.preprocessing import StandardScaler

import features_postura

RANDOM_STATE = 42
np.random.seed(RANDOM_STATE)
tf.random.set_seed(RANDOM_STATE)

# Saída em UTF-8 mesmo com a saída redirecionada. No Windows, `python x.py > log`
# usa cp1252, e o primeiro "⚠" ou "·" derruba o script com UnicodeEncodeError —
# alguns deles só são impressos DEPOIS do treino, então a perda seria do trabalho
# inteiro. `errors="replace"` é a rede de segurança para qualquer console exótico:
# um caractere torto no relatório é melhor que um treino perdido.
for _fluxo in (sys.stdout, sys.stderr):
    if hasattr(_fluxo, "reconfigure"):
        _fluxo.reconfigure(encoding="utf-8", errors="replace")

# %% ─────────────────────── 1. carregar e congelar ───────────────────────

SHEET_ID = "1hNIBCHZfQR7AEAeGuJ4ga6K_XTPrlMExZEBIXffpqUc"
CSV_URL = f"https://docs.google.com/spreadsheets/d/{SHEET_ID}/export?format=csv&gid=0"

# A planilha está em locale pt-BR (vírgula decimal, campos entre aspas). Ler como
# texto e converter explicitamente funciona nos dois locales.
df = pd.read_csv(CSV_URL, dtype=str)
COLUNAS_TEXTO = ("Timestamp", "Rotulo")
for coluna in [c for c in df.columns if c not in COLUNAS_TEXTO]:
    df[coluna] = pd.to_numeric(df[coluna].str.replace(",", ".", regex=False), errors="coerce")

# O seletor de coleta do app passou a enviar o rótulo como `assunto@angulo`, com
# sufixo `|c<ciclo>t<tempo>` nas capturas contínuas (ver CaptureLabel.kt). Separar
# por "@" devolve o assunto puro e mantém o resto deste script intacto; as linhas
# anteriores ao seletor não têm "@" e passam por essa separação sem alteração.
df["Angulo"] = (
    df["Rotulo"].str.split("@").str[1].str.split("|").str[0].fillna("nao_informado")
)

# Participante da captura, no segmento `|p<NN>` do rótulo (ver CaptureLabel.kt).
# É o único campo que diz, sem adivinhar, quais linhas vieram da mesma pessoa.
# Precisa ser extraído aqui, antes de o rótulo ser cortado no "@". As capturas
# feitas antes do campo não o têm e ficam como NaN — tratado mais abaixo.
df["Participante"] = df["Rotulo"].str.extract(r"\|p(\d+)")[0]

# Amostras de gravação de movimento (sufixo `|r<n>s<i>t<ms>`) são pontos de uma
# trajetória a 10 Hz, não poses escolhidas. Centenas delas num mesmo bloco não
# são exemplos independentes de postura: entrariam como peso enorme numa única
# pose e dominariam o treino. Ficam de fora aqui, independentemente do rótulo.
trajetoria = df["Rotulo"].str.contains(r"\|r\d", regex=True, na=False)
if trajetoria.any():
    print(f"\nDescartadas {int(trajetoria.sum())} amostra(s) de gravação de movimento.")
df = df[~trajetoria].copy()

df["Rotulo"] = df["Rotulo"].str.split("@").str[0]

print("\nCapturas por ângulo de câmera:")
print(df["Angulo"].value_counts().to_string())

# A planilha é compartilhada com a coleta de movimento (`mov_*`) e com linhas de
# verificação de envio (`teste`). O alvo abaixo é montado só por match positivo
# nos desvios, então qualquer linha não-postura entraria como "postura boa" — sem
# erro e sem aviso. O filtro tem que ser explícito.
ROTULOS_POSTURA = {"post_boa", "post_ruim_OE", "post_ruim_OD", "post_ruim_OF"}
fora = df[~df["Rotulo"].isin(ROTULOS_POSTURA)]
if not fora.empty:
    print(f"\nDescartadas {len(fora)} linha(s) que não são de postura:")
    print(fora["Rotulo"].value_counts().to_string())
df = df[df["Rotulo"].isin(ROTULOS_POSTURA)].reset_index(drop=True)

snapshot = f"dataset_postura_{datetime.now():%Y%m%d_%H%M}.csv"
df.to_csv(snapshot, index=False)
print(f"Snapshot: {snapshot}")
print(f"SHA-256 (12): {hashlib.sha256(df.to_csv(index=False).encode()).hexdigest()[:12]}")
print(f"Linhas: {len(df)}")

# ── agrupamento por pessoa ────────────────────────────────────────────────
#
# O que a validação cruzada precisa separar é PESSOA, não bloco de tempo: um
# participante que atravessa treino e teste faz o número medir memorização em vez
# de generalização. Quando o rótulo traz `|p<NN>`, o agrupamento é exato.
#
# Sem o campo, resta o heurístico antigo: quebra a cada intervalo maior que
# GAP_MINUTOS no Timestamp. Ele é frágil por construção — na coleta de 04/11/2026
# duas pessoas foram gravadas com menos de 5 minutos de intervalo e viraram um
# grupo só (160 capturas onde deviam haver 80), e a validação rodou com 6 grupos
# onde havia 7 pessoas. O identificador existe para que isso não se repita; o dado
# antigo não se corrige sozinho e precisa dos cortes abaixo.
GAP_MINUTOS = 5

# Cortes manuais no heurístico, para o dado anterior ao campo de participante.
# Cada instante aqui força uma fronteira de grupo: as linhas a partir dele entram
# num grupo distinto do bloco anterior, mesmo sem intervalo de 5 minutos.
CORTES_MANUAIS = [
    # 04/11/2026: separa os dois participantes que o heurístico fundiu.
    "2026-11-04 21:13:30",
]

df["Timestamp"] = pd.to_datetime(df["Timestamp"])
df = df.sort_values("Timestamp").reset_index(drop=True)

por_horario = (df["Timestamp"].diff() > pd.Timedelta(minutes=GAP_MINUTOS)).cumsum()
# Somar os cortes à contagem acumulada preserva blocos contíguos: as duas séries
# são não-decrescentes no tempo, então um corte só acrescenta fronteira, nunca
# junta dois blocos que o intervalo já havia separado.
for corte in pd.to_datetime(pd.Series(CORTES_MANUAIS)):
    por_horario = por_horario + (df["Timestamp"] >= corte).astype(int)

tem_participante = df["Participante"].notna()
# O prefixo mantém os dois mundos em espaços de nomes distintos: um grupo vindo
# do rótulo nunca se confunde com um grupo inferido do horário.
df["grupo"] = np.where(
    tem_participante,
    "p" + df["Participante"].fillna("0").str.zfill(2),
    "horario_" + por_horario.astype(str),
)
grupos = df["grupo"].to_numpy()

n_identificadas = int(tem_participante.sum())
print(f"\nGrupos para a validação cruzada: {df['grupo'].nunique()}")
print(f"  por identificador de participante: {n_identificadas} linha(s)")
print(f"  por intervalo de tempo (fallback):  {len(df) - n_identificadas} linha(s)")
if n_identificadas < len(df):
    print(
        f"⚠  {len(df) - n_identificadas} captura(s) sem `|p<NN>` no rótulo: coletadas\n"
        f"   antes do campo de participante. O agrupamento delas é inferido do\n"
        f"   Timestamp e pode fundir duas pessoas gravadas em sequência — por isso\n"
        f"   CORTES_MANUAIS. Coletas novas trazem o campo e não dependem disso."
    )
print(df["grupo"].value_counts().sort_index().to_string())

# %% ─────────────────────── 2. alvos multirrótulo ───────────────────────

# Cada desvio é um problema binário próprio. Postura boa = nenhum ativo.
DESVIOS = ["OE", "OD", "OF"]
NOMES_DESVIOS = {
    "OE": "Ombro esquerdo caído",
    "OD": "Ombro direito caído",
    "OF": "Ombros à frente",
}

Y = np.column_stack([(df["Rotulo"] == f"post_ruim_{d}").to_numpy(int) for d in DESVIOS])

print("\nPositivos por desvio (o restante é negativo):")
for i, d in enumerate(DESVIOS):
    print(f"  {d} ({NOMES_DESVIOS[d]}): {Y[:, i].sum()} de {len(Y)}")
print(f"  Linhas sem nenhum desvio (postura boa): {(Y.sum(axis=1) == 0).sum()}")
print(
    "\n⚠  A coleta induziu um desvio por vez: nenhuma linha tem dois rótulos ativos.\n"
    "   Os detectores aprendem cada desvio isolado; a resposta a desvios\n"
    "   SIMULTÂNEOS é extrapolação e precisa ser validada em coleta futura."
)

# %% ─────────────────────── 3. features ───────────────────────

SUPERIORES, INFERIORES = features_postura.SUPERIORES, features_postura.INFERIORES

# As features vivem em `features_postura.py` e não aqui. Não é organização por
# gosto: o vetor-ouro que amarra o Kotlin (`vetor_ouro_postura.py` →
# `PostureFeaturesTest`) tem de sair do MESMO código que treina o modelo, senão
# ele atesta a cópia, não o original. Ver o cabeçalho daquele módulo.
CONJUNTOS, AUX = features_postura.construir_conjuntos(df)
X_todas = CONJUNTOS["coordenadas (33) + dist"]
X_geo = CONJUNTOS["geométricas (9) + dist"]

span, tronco = AUX["span"], AUX["tronco"]
ombro_dy, angulo_ombros, zdiff_norm = AUX["ombro_dy"], AUX["angulo_ombros"], AUX["zdiff_norm"]

# %% ───────────── 4. regras do app como baseline multirrótulo ─────────────

# Port do PostureValidator.kt. Ele SEMPRE foi multirrótulo (devolve List<Issue>);
# avaliá-lo por rótulo é a comparação justa. Ressalva: o app também exige
# visibility >= 0.4, coluna que não vai para a planilha — o baseline aqui é
# ligeiramente otimista.
#
# Os dois limiares abaixo mudaram em 05/11/2026 e precisam continuar espelhando o
# Kotlin, senão este baseline compara contra um validador que não existe mais.
#
#   O portão de vista frontal era `span >= 0.15`, com o span de ombros CRU. Span cru
#   encolhe por girar o corpo E por afastar-se da câmera, duas coisas diferentes. Com o
#   praticante enquadrado de corpo inteiro — obrigatório em dança — o span fica em
#   0,08–0,12, e das 815 capturas frontais do dataset só 9,1% passavam o portão: em 4
#   dos 8 participantes a regra de ombros à frente nunca disparou uma única vez, e a
#   regra de inclinação lateral, que usa o mesmo portão, estava igualmente inerte. A
#   razão span/tronco cancela a distância e mede só a orientação. O valor 0,60 vem de
#   2.387 frames de balanço, base 1 e base 2 (passos sem rotação, logo frontais por
#   construção), cuja razão mínima observada é 0,658.
#
#   OMBROS À FRENTE SAIU DAS REGRAS. O limiar de Zdiff era 0,40; recalibrado deu 1,40,
#   e o teste em aparelho reprovou os dois. O motivo, medido nas 815 capturas: o limiar
#   ótimo DEPENDE DA DISTÂNCIA e varia 3,8× dentro da faixa do dataset — 0,38 com o
#   tronco em 0,098 (longe), 1,34 em 0,140, 1,44 em 0,164 (perto). Trocar o denominador
#   não resolve: `dz` bruto, `dz/span`, `dz/tronco` e o ângulo sagital `atan2(dz, dy)`
#   têm todos mediana ~2× maior de perto que de longe, porque a causa é o próprio z do
#   MediaPipe (estimado: a perspectiva exagera profundidade de perto e achata de longe).
#   O único sinal estável com a distância, `tronco/span`, não usa z e é fraco sozinho
#   (AUC 0,373 contra 0,224 do `dz/span`).
#
#   Consequência para este script: o baseline de regras agora prevê SEMPRE negativo em
#   OF. Isso não é bug a corrigir — é o ponto de partida honesto contra o qual o
#   classificador tem de provar que vale. Em OF basta ele ser melhor que silêncio; em
#   OE/OD, que são ângulos em (x,y), ele precisa ganhar de regras que funcionam bem
#   (confirmado em teste de campo). A distância (`tronco`) entra como FEATURE do modelo,
#   para que ele aprenda a correção em vez de supô-la constante.
LIMIAR_NIVEL_OMBROS = 5.0
MIN_RAZAO_FRONTAL = 0.60
OF_NAS_REGRAS = False  # espelha PostureValidator.kt: regra desativada

razao_frontal = AUX["razao_frontal"]
vista_frontal = razao_frontal >= MIN_RAZAO_FRONTAL
desnivelado = np.abs(angulo_ombros) > LIMIAR_NIVEL_OMBROS

print(
    f"\nPortão de vista frontal (razão span/tronco >= {MIN_RAZAO_FRONTAL}): "
    f"{int(vista_frontal.sum())} de {len(df)} capturas ({vista_frontal.mean():.1%}) "
    "entram na regra de inclinação lateral."
)
if not OF_NAS_REGRAS:
    print(
        "Ombros à frente está FORA das regras: o baseline prevê negativo em OF, e é "
        "contra esse silêncio que o modelo é comparado nesse desvio."
    )

Y_regras = np.column_stack(
    [
        desnivelado & (ombro_dy > 0),                              # OE
        desnivelado & (ombro_dy <= 0),                             # OD
        # OF: sem regra. Ver o bloco de limiares acima.
        np.zeros(len(df), dtype=bool) if not OF_NAS_REGRAS
        else (zdiff_norm < -1.40) & vista_frontal,
    ]
).astype(int)


# %% ──────────── 5. quais coordenadas importam para cada desvio ────────────

print("\n" + "=" * 78)
print("IMPORTÂNCIA DAS COORDENADAS (permutação, por desvio)")
print("=" * 78)

cv = GroupKFold(n_splits=min(5, df["grupo"].nunique()))
treino_idx, teste_idx = next(cv.split(X_todas, Y[:, 0], grupos))

# Regressão logística, e não Random Forest: na primeira execução o RF não
# transferia entre participantes (previa negativo para tudo no fold de teste), e
# aí a importância dava zero em todas as colunas — resultado sobre o fracasso do
# RF, não sobre as coordenadas. O modelo linear generaliza e a importância dele
# diz algo sobre o problema.
for i, d in enumerate(DESVIOS):
    estimador = make_pipeline(
        StandardScaler(), LogisticRegression(max_iter=2000, random_state=RANDOM_STATE)
    )
    estimador.fit(X_todas.iloc[treino_idx], Y[treino_idx, i])
    imp = permutation_importance(
        estimador, X_todas.iloc[teste_idx], Y[teste_idx, i],
        n_repeats=20, random_state=RANDOM_STATE, scoring="f1",
    )
    ranking = (
        pd.Series(imp.importances_mean, index=X_todas.columns)
        .sort_values(ascending=False)
        .head(8)
    )
    print(f"\n{d} — {NOMES_DESVIOS[d]} (top 8 de 33):")
    print(ranking.to_string(float_format=lambda v: f"{v:+.4f}"))

# Quanto do sinal vem do tronco para cima? Se os membros inferiores não
# contribuem, carregá-los custa latência sem ganho.
inferiores_cols = [c for c in X_todas.columns if c.split("_")[0] in INFERIORES]
print(f"\nColunas de membros inferiores no conjunto: {len(inferiores_cols)} de {X_todas.shape[1]}")

# %% ─────────────── 6. MLP multirrótulo com validação por sessão ───────────────


def construir_modelo(n_features: int, X_ajuste: np.ndarray, arquitetura: str) -> tf.keras.Model:
    """Modelo multirrótulo: 3 saídas sigmoid independentes.

    A normalização entra como camada do grafo, então o TFLite recebe as features
    cruas e o Kotlin não precisa replicar média/desvio à mão.

    `linear` é uma regressão logística escrita como rede de uma camada — com 256
    amostras e 4 participantes, uma MLP tem mais parâmetros que exemplos e decora
    as pessoas do treino. O modelo linear converte para TFLite igualmente bem.
    """
    normalizacao = tf.keras.layers.Normalization()
    normalizacao.adapt(X_ajuste)
    camadas = [tf.keras.layers.Input(shape=(n_features,)), normalizacao]

    if arquitetura == "mlp":
        camadas += [
            tf.keras.layers.Dense(
                8, activation="relu", kernel_regularizer=tf.keras.regularizers.l2(1e-3)
            ),
            tf.keras.layers.Dropout(0.3),
        ]

    camadas.append(
        tf.keras.layers.Dense(
            len(DESVIOS),
            activation="sigmoid",
            kernel_regularizer=tf.keras.regularizers.l2(1e-3),
        )
    )
    modelo = tf.keras.Sequential(camadas)
    modelo.compile(optimizer="adam", loss="binary_crossentropy")
    return modelo


def treinar(modelo: tf.keras.Model, X: np.ndarray, Y_alvo: np.ndarray) -> None:
    """Treina embaralhando antes da validação interna.

    O `validation_split` do Keras separa os ÚLTIMOS exemplos na ordem recebida,
    sem embaralhar. Como o dataframe está ordenado por Timestamp e a coleta foi
    feita em blocos por desvio, a validação cairia quase toda sobre um único
    rótulo e o early stopping pararia o treino num ponto arbitrário.
    """
    ordem = np.random.RandomState(RANDOM_STATE).permutation(len(X))
    modelo.fit(
        X[ordem],
        Y_alvo[ordem],
        epochs=400,
        batch_size=16,
        verbose=0,
        validation_split=0.2,
        callbacks=[
            tf.keras.callbacks.EarlyStopping(
                patience=50, restore_best_weights=True, monitor="val_loss"
            )
        ],
    )


def avaliar(Y_real: np.ndarray, Y_pred: np.ndarray, titulo: str) -> dict:
    print(f"\n{titulo}")
    print(f"{'desvio':<28}{'precisão':>10}{'recall':>10}{'f1':>8}")
    for i, d in enumerate(DESVIOS):
        p, r, f, _ = precision_recall_fscore_support(
            Y_real[:, i], Y_pred[:, i], average="binary", zero_division=0
        )
        print(f"{d + ' — ' + NOMES_DESVIOS[d]:<28}{p:>10.3f}{r:>10.3f}{f:>8.3f}")

    exato = (Y_real == Y_pred).all(axis=1).mean()
    ruim_real, ruim_pred = Y_real.any(axis=1), Y_pred.any(axis=1)
    passou_batido = (ruim_real & ~ruim_pred).sum() / max(ruim_real.sum(), 1)
    print(f"{'todos os rótulos corretos':<28}{exato:>28.3f}")
    print(f"{'boa vs ruim (acurácia)':<28}{(ruim_real == ruim_pred).mean():>28.3f}")
    print(f"{'postura ruim liberada':<28}{passou_batido:>28.3f}")
    return {"f1_macro": f1_score(Y_real, Y_pred, average="macro", zero_division=0)}


resultados = {}
probabilidades = {}
for arquitetura in ("linear", "mlp"):
    for nome_conjunto, X in CONJUNTOS.items():
        Xv = X.to_numpy(dtype="float32")
        Y_prob = np.zeros(Y.shape, dtype=float)
        for tr, te in cv.split(Xv, Y[:, 0], grupos):
            modelo = construir_modelo(Xv.shape[1], Xv[tr], arquitetura)
            treinar(modelo, Xv[tr], Y[tr])
            Y_prob[te] = modelo.predict(Xv[te], verbose=0)
        chave = f"{arquitetura} · {nome_conjunto}"
        probabilidades[chave] = Y_prob
        resultados[chave] = avaliar(Y, (Y_prob > 0.5).astype(int), f"Modelo {chave}")

metricas_regras = avaliar(
    Y, Y_regras, "Regras geométricas do app (PostureValidator), comparação justa"
)

print("\n" + "=" * 78)
print("RESUMO — f1 macro (validação entre participantes)")
print("=" * 78)
placar = {**{k: v["f1_macro"] for k, v in resultados.items()},
          "REGRAS do app": metricas_regras["f1_macro"]}
for nome, valor in sorted(placar.items(), key=lambda kv: -kv[1]):
    marca = "  ←" if nome == "REGRAS do app" else ""
    print(f"{nome:<40}{valor:>8.3f}{marca}")

if metricas_regras["f1_macro"] >= max(resultados.values(), key=lambda v: v["f1_macro"])["f1_macro"]:
    print(
        "\n⚠  As regras geométricas venceram todos os modelos treinados.\n"
        "   Com 4 participantes, esse é um resultado plausível e honesto: regras\n"
        "   baseadas em ângulo são invariantes à pessoa por construção, enquanto\n"
        "   o modelo precisa aprender essa invariância a partir de poucos exemplos.\n"
        "   Nesse caso, embarcar um modelo que perde das regras não se justifica —\n"
        "   o caminho é ampliar a coleta ou mirar o modelo apenas no desvio em que\n"
        "   as regras falham (OF)."
    )

# %% ───── 7. solução híbrida: cada desvio com a ferramenta que ganha nele ─────

# A separação tem base mecânica, não só empírica — o que a torna defensável
# mesmo com o número de participantes que o dataset tem:
#
#   OE/OD dependem do ângulo da linha dos ombros no plano da imagem (x,y), onde
#   o MediaPipe é confiável. Uma medida geométrica fechada e correta não tem
#   como ser superada por um modelo aprendendo a mesma coisa com poucas pessoas.
#
#   OF depende do eixo z, que o MediaPipe ESTIMA, com ruído e viés. Limiar fixo
#   sobre sinal enviesado é exatamente onde aprender compensa.
IDX = {d: i for i, d in enumerate(DESVIOS)}

# Grade de limiares usada tanto na escolha do candidato quanto na calibração.
# Começa em 0,05 e não em 0,20: o modelo pode ter todo o sinal concentrado numa
# faixa baixa de probabilidade, e uma grade que não desce até lá esconderia isso.
LIMIARES = np.round(np.arange(0.05, 0.95, 0.05), 2)

# Peso do recall contra a precisão no ponto de operação. β=2 é a forma numérica
# da assimetria que o projeto já assume em texto: num app de treino, liberar
# postura ruim é pior que um alarme falso, porque o praticante reforça o vício
# que veio corrigir. β=1 trataria os dois erros como iguais, o que seria uma
# escolha — não a ausência de uma.
BETA = 2.0


def desempenho_of(prob: np.ndarray) -> dict:
    """Mede um candidato em OF sem depender de limiar, e acha o melhor ponto.

    `ap` (precisão média) é o critério de escolha. Ela resume a curva
    precisão-recall inteira, então compara candidatos pelo quanto ORDENAM bem as
    poses — não pelo que acertam num corte arbitrário.

    A versão anterior deste script escolhia por f1 com limiar fixo em 0,5, e a
    própria calibração logo abaixo mostrava que 0,5 é ponto de operação ruim para
    todos os candidatos. A escolha acabava feita entre três números todos perto de
    zero, isto é, entre ruídos: num dataset com ~25% de positivos, um modelo pode
    separar bem as classes e ainda assim não cruzar 0,5 em quase nenhuma amostra,
    porque a calibração da probabilidade é outro problema, independente da
    ordenação.
    """
    p, alvo = prob[:, IDX["OF"]], Y[:, IDX["OF"]]
    por_limiar = []
    for limiar in LIMIARES:
        pred = (p > limiar).astype(int)
        prec, rec, f1, _ = precision_recall_fscore_support(
            alvo, pred, average="binary", zero_division=0
        )
        por_limiar.append(
            {
                "limiar": float(limiar),
                "precisao": prec,
                "recall": rec,
                "f1": f1,
                "fbeta": fbeta_score(alvo, pred, beta=BETA, zero_division=0),
                "pred": pred,
            }
        )
    melhor_f1 = max(por_limiar, key=lambda d: d["f1"])
    melhor_fbeta = max(por_limiar, key=lambda d: d["fbeta"])
    return {
        "ap": average_precision_score(alvo, p),
        "auc": roc_auc_score(alvo, p),
        "por_limiar": por_limiar,
        "melhor_f1": melhor_f1,
        "melhor_fbeta": melhor_fbeta,
    }


desempenhos = {chave: desempenho_of(prob) for chave, prob in probabilidades.items()}

# Linha de base da precisão média: um classificador que sorteia tem AP igual à
# prevalência. Sem este número ao lado, um AP de 0,30 parece baixo e pode ser
# bom, ou parecer razoável e ser pior que sortear.
prevalencia_of = Y[:, IDX["OF"]].mean()

print("\n" + "=" * 78)
print("ESCOLHA DO MODELO DE OF — métricas independentes de limiar")
print("=" * 78)
print(
    f"Prevalência de OF: {prevalencia_of:.3f} "
    f"({int(Y[:, IDX['OF']].sum())} de {len(Y)}). "
    "É o AP de quem sorteia, e o piso para comparar."
)
print(
    f"\n{'candidato':<34}{'AP':>8}{'AUC':>8}"
    f"{'melhor f1':>11}{'@lim':>7}{'melhor f' + str(int(BETA)):>11}{'@lim':>7}"
)
for chave, d in sorted(desempenhos.items(), key=lambda kv: -kv[1]["ap"]):
    print(
        f"{chave:<34}{d['ap']:>8.3f}{d['auc']:>8.3f}"
        f"{d['melhor_f1']['f1']:>11.3f}{d['melhor_f1']['limiar']:>7.2f}"
        f"{d['melhor_fbeta']['fbeta']:>11.3f}{d['melhor_fbeta']['limiar']:>7.2f}"
    )

melhor_of = max(desempenhos, key=lambda k: desempenhos[k]["ap"])
escolhido = desempenhos[melhor_of]
print(f"\nModelo escolhido para OF (maior AP): {melhor_of}")
if escolhido["ap"] <= prevalencia_of:
    print(
        "\n⚠  O AP do escolhido NÃO supera a prevalência: ele não ordena as poses\n"
        "   melhor que o acaso. Nenhum limiar conserta isso, e embarcar o modelo\n"
        "   não se justifica — o caminho é ampliar a coleta."
    )

# Ponto de operação: o limiar que maximiza F-beta, e não 0,5 por omissão. O valor
# tem de ser copiado para SHOULDERS_FORWARD_THRESHOLD em PostureAnalyzer.kt.
LIMIAR_OF = escolhido["melhor_fbeta"]["limiar"]
print(
    f"\nPonto de operação sugerido: limiar {LIMIAR_OF:.2f} "
    f"(máximo de f{int(BETA)}, que pesa recall {int(BETA)}× a precisão)."
    f"\n  precisão {escolhido['melhor_fbeta']['precisao']:.3f}"
    f"  recall {escolhido['melhor_fbeta']['recall']:.3f}"
    f"  f1 {escolhido['melhor_fbeta']['f1']:.3f}"
)
print(f"  → copie este valor para SHOULDERS_FORWARD_THRESHOLD em PostureAnalyzer.kt")

Y_hibrido = Y_regras.copy()
Y_hibrido[:, IDX["OF"]] = escolhido["melhor_fbeta"]["pred"]
metricas_hibrido = avaliar(
    Y, Y_hibrido, f"HÍBRIDO — regras em OE/OD, modelo em OF (limiar {LIMIAR_OF:.2f})"
)

print(
    f"\nf1 macro:  híbrido {metricas_hibrido['f1_macro']:.3f}  |  "
    f"regras {metricas_regras['f1_macro']:.3f}  |  "
    f"melhor modelo sozinho {max(r['f1_macro'] for r in resultados.values()):.3f}"
)
print(
    "\n⚠  A escolha do candidato e a do limiar olharam as mesmas dobras que os\n"
    "   medem, então há viés de seleção nos dois. O que sustenta o híbrido é o\n"
    "   argumento mecânico acima; os números confirmam, não provam. Com mais\n"
    "   participantes — e com o campo `|p<NN>` preenchido — isso se resolve."
)

# %% ────────── 8. calibração do limiar do OF (atividade A.3.3) ──────────

# Onde se decide o equilíbrio entre alarme falso e postura ruim liberada. A tabela
# sai para TODOS os candidatos, não só para o escolhido: é ela que mostra se a
# escolha por AP foi confortável ou apertada, e quanto se perderia com o segundo
# colocado. Com só a tabela do vencedor, essa pergunta não tem resposta.
ruim_real = Y.any(axis=1)
alvo_of = Y[:, IDX["OF"]]

for chave, d in sorted(desempenhos.items(), key=lambda kv: -kv[1]["ap"]):
    marca = "  ← ESCOLHIDO" if chave == melhor_of else ""
    print("\n" + "=" * 78)
    print(f"CALIBRAÇÃO DO LIMIAR DE OF — {chave}{marca}")
    print("=" * 78)
    print(f"{'limiar':>8}{'precisão':>10}{'recall':>10}{'f1':>8}{'f' + str(int(BETA)):>8}{'ruim liberada':>16}")
    for linha in d["por_limiar"]:
        hib = Y_regras.copy()
        hib[:, IDX["OF"]] = linha["pred"]
        liberada = (ruim_real & ~hib.any(axis=1)).sum() / max(ruim_real.sum(), 1)
        destaque = "  ←" if linha["limiar"] == d["melhor_fbeta"]["limiar"] else ""
        print(
            f"{linha['limiar']:>8.2f}{linha['precisao']:>10.3f}{linha['recall']:>10.3f}"
            f"{linha['f1']:>8.3f}{linha['fbeta']:>8.3f}{liberada:>16.3f}{destaque}"
        )

# A fração de postura ruim liberada mede o híbrido inteiro, não só OF: uma captura
# de OE que as regras pegam não conta como liberada, mesmo que o modelo erre OF.
print(
    f"\nReferência: só com as regras, a postura ruim liberada é "
    f"{(ruim_real & ~Y_regras.any(axis=1)).sum() / max(ruim_real.sum(), 1):.3f}."
)

# %% ────────────────── 9. modelo final e exportação TFLite ──────────────────

# Exporta o modelo escolhido para OF. Ele mantém as 3 saídas: no híbrido o app
# usa só a de OF, mas guardar as outras não custa nada e evita retreinar se a
# decisão mudar quando houver mais participantes.
arquitetura_final, conjunto_final = melhor_of.split(" · ")
print(f"\nExportando: {melhor_of}")

colunas_finais = list(CONJUNTOS[conjunto_final].columns)
X_final = CONJUNTOS[conjunto_final].to_numpy(dtype="float32")
modelo_final = construir_modelo(X_final.shape[1], X_final, arquitetura_final)
treinar(modelo_final, X_final, Y)


def exportar_tflite(modelo: tf.keras.Model, caminho: str = "postura.tflite") -> int:
    try:
        blob = tf.lite.TFLiteConverter.from_keras_model(modelo).convert()
    except Exception:
        # Keras 3 exige passar por SavedModel para a conversão.
        destino = tempfile.mkdtemp()
        modelo.export(destino)
        blob = tf.lite.TFLiteConverter.from_saved_model(destino).convert()
    with open(caminho, "wb") as arquivo:
        arquivo.write(blob)
    return len(blob)


tamanho = exportar_tflite(modelo_final)
print(f"\nTFLite exportado: postura.tflite ({tamanho / 1024:.1f} KB)")

# Confere que o modelo convertido responde igual ao original.
interpretador = tf.lite.Interpreter(model_path="postura.tflite")
interpretador.allocate_tensors()
entrada = interpretador.get_input_details()[0]
saida = interpretador.get_output_details()[0]
interpretador.set_tensor(entrada["index"], X_final[:1])
interpretador.invoke()
print("Saída TFLite (amostra 1):   ", np.round(interpretador.get_tensor(saida["index"])[0], 4))
print("Saída Keras  (amostra 1):   ", np.round(modelo_final.predict(X_final[:1], verbose=0)[0], 4))

# %% ─────────────────────── 8. integração no Android ───────────────────────

print(
    f"""
Para embarcar
─────────────
· Ordem das entradas do modelo ({X_final.shape[1]} floats), a ser reproduzida em Kotlin:
  {colunas_finais}

· Ordem das saídas ({len(DESVIOS)} floats, sigmoid independente): {DESVIOS}
  Cada valor é a probabilidade daquele desvio, entre 0 e 1.

· O lado Android JÁ ESTÁ PRONTO. Para embarcar este modelo, copie o arquivo:

      cp postura.tflite ../app/src/main/assets/

  Nada mais. PostureFeatures.kt monta as features dos dois conjuntos, escolhe
  entre eles pela forma do tensor de entrada, e PostureAnalyzer.kt já compõe
  regras + modelo. Sem o arquivo nos assets o app roda como hoje, sem retorno de
  ombros à frente.

· SE A LISTA DE FEATURES ACIMA mudar em relação ao que o Kotlin monta, o
  PostureFeaturesTest falha. Ele compara contra o vetor-ouro em
  app/src/test/resources/, que sai de `python vetor_ouro_postura.py` — rode o
  gerador depois de qualquer mudança em features_postura.py, e corrija
  PostureFeatures.kt se o teste acusar.

· NA ARQUITETURA HÍBRIDA o app usa apenas a saída de OF. Ombro caído esquerdo e
  direito continuam vindo do PostureValidator, que ganha do modelo nesses dois.
  Postura boa segue sendo o caso em que a lista final está vazia.

· A normalização está dentro do grafo: passe as features cruas, sem escalar.

· LIMIAR DE OF: use {LIMIAR_OF:.2f}, e não 0,5. É o máximo de f{int(BETA)} na
  calibração da seção 8 (atividade A.3.3), que pesa recall {int(BETA)}× a
  precisão porque, num app de treino, liberar postura ruim é o erro mais caro.
  Em Kotlin: SHOULDERS_FORWARD_THRESHOLD, em PostureAnalyzer.kt.
"""
)
