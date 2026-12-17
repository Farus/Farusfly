#!/usr/bin/env python3
"""Resume el CSV que genera VegetationEval.

Uso:
    py -3 tools/summarize_vegetation_eval.py datasets/evaluacion_vegetacion.csv \
        --negative 2026-12-08_playa-arena_sol --negative 2026-12-08_puente-siuslaw_sol

Sin dependencias externas. Imprime una tabla por escena y el resumen de los dos
grupos. No decide nada: solo cuenta cuadros con aviso y cuadros en alerta.
"""

from __future__ import annotations

import argparse
import csv
import statistics
import sys
from collections import defaultdict
from pathlib import Path


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Resume la evaluación de vegetación")
    parser.add_argument("csv", type=Path)
    parser.add_argument("--negative", action="append", default=[],
                        help="escena sin vegetación (se puede repetir)")
    return parser.parse_args()


def load(path: Path) -> dict[str, list[dict[str, str]]]:
    scenes: dict[str, list[dict[str, str]]] = defaultdict(list)
    with path.open(encoding="utf-8", newline="") as handle:
        for row in csv.DictReader(handle):
            scenes[row["scene"]].append(row)
    return dict(scenes)


def pct(part: int, total: int) -> float:
    return 0.0 if total == 0 else 100.0 * part / total


def summarize(rows: list[dict[str, str]]) -> dict[str, float]:
    total = len(rows)
    warned = sum(1 for row in rows if int(row["level"]) >= 1)
    alerted = sum(1 for row in rows if int(row["level"]) >= 2)
    veg = [float(row["vegetation_ratio"]) for row in rows]
    central = [float(row["central_ratio"]) for row in rows]
    branch = [float(row["branch_score"]) for row in rows]
    branch_alert = sum(1 for row in rows if row["tag"] == "POSIBLE RAMA")
    return {
        "frames": total,
        "warned": warned,
        "alerted": alerted,
        "branch_alert": branch_alert,
        "warn_pct": pct(warned, total),
        "alert_pct": pct(alerted, total),
        "veg_mean": statistics.fmean(veg) if veg else 0.0,
        "central_mean": statistics.fmean(central) if central else 0.0,
        "branch_mean": statistics.fmean(branch) if branch else 0.0,
    }


def main() -> int:
    args = parse_args()
    if not args.csv.is_file():
        print(f"No existe {args.csv}", file=sys.stderr)
        return 2
    scenes = load(args.csv)
    negatives = set(args.negative)

    print("| Escena | Cuadros | Aviso | Alerta | Rama | Veg media | Centro medio |")
    print("|---|---:|---:|---:|---:|---:|---:|")
    for scene in sorted(scenes):
        stats = summarize(scenes[scene])
        print(f"| {scene} | {stats['frames']} | {stats['warn_pct']:.0f} % | "
              f"{stats['alert_pct']:.0f} % | {stats['branch_alert']} | "
              f"{stats['veg_mean'] * 100:.1f} % | {stats['central_mean'] * 100:.1f} % |")

    positive_rows = [row for scene, rows in scenes.items() if scene not in negatives
                     for row in rows]
    negative_rows = [row for scene, rows in scenes.items() if scene in negatives
                     for row in rows]
    print()
    if positive_rows:
        stats = summarize(positive_rows)
        print(f"Vegetación (n={stats['frames']}): aviso {stats['warn_pct']:.0f} %, "
              f"alerta {stats['alert_pct']:.0f} %, rama {stats['branch_alert']} cuadros, "
              f"veg media {stats['veg_mean'] * 100:.1f} %")
    if negative_rows:
        stats = summarize(negative_rows)
        print(f"Sin vegetación (n={stats['frames']}): aviso {stats['warn_pct']:.0f} %, "
              f"alerta {stats['alert_pct']:.0f} %, rama {stats['branch_alert']} cuadros")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
