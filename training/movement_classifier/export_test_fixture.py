"""
Exporta as gravações de movimento como fixture do teste instrumentado do app.

O teste `DesafioReplayTest` (em `app/src/androidTest`) reproduz gravações reais
dentro do pipeline embarcado — janela, classificador TFLite, voto e modo Desafio
— simulando uma pessoa que executa os passos. Ele precisa das trajetórias em um
formato que o Kotlin leia sem dependência nenhuma; este script gera esse arquivo
a partir da mesma planilha, e com a mesma segmentação, que o treino usa.

O arquivo gerado NÃO vai para o repositório
───────────────────────────────────────────
São pontos corporais de participantes. O `.gitignore` barra o arquivo pelo mesmo
motivo que barra o `.tflite`: o repositório é público, e a publicação desse dado
depende do consentimento e do CEP. Quem clona sem o arquivo vê o teste se
declarar pulado, não falhar.

Uso:
    python export_test_fixture.py                      # baixa da planilha
    python export_test_fixture.py data/capturas.csv    # usa um CSV já baixado
"""

from __future__ import annotations

import sys
from pathlib import Path

import load_data

# Os 8 pontos que `PoseSample` carrega, na ordem dos campos da classe. Nariz e
# orelhas ficam de fora: nenhum sinal de movimento os usa.
PONTOS = ["OMB-E", "OMB-D", "QDR-E", "QDR-D", "JOE-E", "JOE-D", "TRN-E", "TRN-D"]
COLUNAS = [f"{p}_{eixo}" for p in PONTOS for eixo in ("x", "y", "z")]

DESTINO = (
    Path(__file__).resolve().parents[2]
    / "app" / "src" / "androidTest" / "assets" / "movement_recordings.csv"
)


def exportar(origem: str | None = None) -> Path:
    mov, _ = load_data.carregar(origem, salvar_snapshot=False)

    saida = mov[["gravacao", "participante", "passo"]].copy()
    saida["t_ms"] = (mov["t_s"] * 1000).round().astype(int)
    for coluna in COLUNAS:
        saida[coluna] = mov[coluna].astype(float).round(6)

    # A ordem dentro de cada gravação é o que o teste reproduz como tempo.
    saida = saida.sort_values(["gravacao", "t_ms"]).reset_index(drop=True)

    DESTINO.parent.mkdir(parents=True, exist_ok=True)
    saida.to_csv(DESTINO, index=False)
    print(f"\nFixture: {DESTINO}")
    print(f"  {saida['gravacao'].nunique()} gravações, {len(saida)} amostras")
    return DESTINO


if __name__ == "__main__":
    exportar(sys.argv[1] if len(sys.argv) > 1 else None)
