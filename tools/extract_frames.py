#!/usr/bin/env python3
"""Extrae cuadros de video DJI para el dataset de árboles y ramas.

Requiere ffmpeg y ffprobe en el PATH (o --ffmpeg con la ruta al ejecutable).

Ejemplo:
    py -3 tools/extract_frames.py --input datasets/raw/videos --interval 3 --width 1280

El script no modifica los videos originales. Escribe los cuadros en
datasets/frames/<escena>/ y añade filas a datasets/manifest.csv.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import re
import shutil
import subprocess
import sys
from dataclasses import dataclass
from pathlib import Path

VIDEO_EXTENSIONS = {".mp4", ".mov", ".mkv", ".avi", ".m4v", ".webm", ".ogv"}
SCENE_PATTERN = re.compile(r"^\d{4}-\d{2}-\d{2}_[a-z0-9-]+_(sol|nublado|atardecer|sombra)$")
MANIFEST_FIELDS = ["scene", "video", "frame", "timestamp_s", "split"]

DEFAULT_SEED = "farusfly"


@dataclass(frozen=True)
class Plan:
    scene: str
    video: Path
    frame_dir: Path
    pattern: str
    existing_frames: int


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Extrae cuadros de videos DJI y actualiza datasets/manifest.csv",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--input", required=True, type=Path,
                        help="Carpeta con videos (recomendado) o un único archivo de video")
    parser.add_argument("--output", type=Path, default=Path("datasets/frames"),
                        help="Carpeta destino de los cuadros")
    parser.add_argument("--manifest", type=Path, default=Path("datasets/manifest.csv"),
                        help="Archivo manifest a crear o ampliar")
    parser.add_argument("--interval", type=float, default=3.0,
                        help="Segundos entre cuadros extraídos")
    parser.add_argument("--width", type=int, default=1280,
                        help="Ancho de salida en píxeles; 0 conserva el original")
    parser.add_argument("--limit-per-video", type=int, default=0,
                        help="Máximo de cuadros por video; 0 sin límite")
    parser.add_argument("--scene", default=None,
                        help="Nombre de escena; obligatorio si --input es un archivo")
    parser.add_argument("--seed", default=DEFAULT_SEED,
                        help="Semilla para la partición determinista por escena")
    parser.add_argument("--ffmpeg", default=None,
                        help="Ruta al ejecutable ffmpeg; por defecto se busca en el PATH")
    parser.add_argument("--dry-run", action="store_true",
                        help="Muestra el plan sin ejecutar ffmpeg ni escribir archivos")
    parser.add_argument("--overwrite", action="store_true",
                        help="Permite escribir en carpetas de escena que ya tienen cuadros")
    return parser.parse_args(argv)


def resolve_ffmpeg(explicit: str | None) -> str | None:
    if explicit:
        candidate = Path(explicit)
        return str(candidate) if candidate.is_file() else None
    return shutil.which("ffmpeg")


def find_videos(root: Path) -> list[Path]:
    if root.is_file():
        return [root]
    if not root.is_dir():
        return []
    videos = [p for p in root.rglob("*") if p.is_file() and p.suffix.lower() in VIDEO_EXTENSIONS]
    return sorted(videos)


def scene_for(video: Path, explicit: str | None) -> str:
    if explicit:
        return explicit
    parent = video.parent.name
    if SCENE_PATTERN.match(parent):
        return parent
    raise ValueError(
        f"No se puede deducir la escena de {video}. La carpeta debe llamarse "
        "AAAA-MM-DD_lugar_luz (por ejemplo 2026-12-15_cerro_nublado) "
        "o hay que indicar --scene."
    )


def split_for(scene: str, seed: str) -> str:
    digest = hashlib.sha256(f"{seed}:{scene}".encode("utf-8")).hexdigest()
    bucket = int(digest[:8], 16) % 100
    if bucket < 70:
        return "train"
    if bucket < 85:
        return "val"
    return "test"


def build_plan(args: argparse.Namespace) -> list[Plan]:
    videos = find_videos(args.input)
    if not videos:
        raise ValueError(f"No se encontraron videos en {args.input}")

    plans: list[Plan] = []
    for video in videos:
        scene = scene_for(video, args.scene if args.input.is_file() else None)
        frame_dir = args.output / scene
        existing = len(list(frame_dir.glob("*.jpg"))) if frame_dir.is_dir() else 0
        plans.append(Plan(
            scene=scene,
            video=video,
            frame_dir=frame_dir,
            pattern=str(frame_dir / f"{video.stem}_%06d.jpg"),
            existing_frames=existing,
        ))
    return plans


def ffmpeg_command(args: argparse.Namespace, plan: Plan, ffmpeg: str) -> list[str]:
    filters = [f"fps=1/{args.interval}"]
    if args.width > 0:
        filters.append(f"scale={args.width}:-2:flags=lanczos")
    command = [
        ffmpeg,
        "-hide_banner",
        "-loglevel", "error",
        "-nostdin",
        "-y",
        "-i", str(plan.video),
        "-vf", ",".join(filters),
        "-q:v", "2",
    ]
    if args.limit_per_video > 0:
        command += ["-frames:v", str(args.limit_per_video)]
    command.append(plan.pattern)
    return command


def read_manifest(path: Path) -> list[dict[str, str]]:
    if not path.is_file():
        return []
    with path.open(newline="", encoding="utf-8") as handle:
        reader = csv.DictReader(handle)
        return [dict(row) for row in reader]


def write_manifest(path: Path, rows: list[dict[str, str]]) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, fieldnames=MANIFEST_FIELDS)
        writer.writeheader()
        writer.writerows(rows)


def main(argv: list[str]) -> int:
    args = parse_args(argv)
    if args.interval <= 0:
        print("--interval debe ser mayor que cero.", file=sys.stderr)
        return 2

    try:
        plans = build_plan(args)
    except ValueError as error:
        print(str(error), file=sys.stderr)
        return 2

    ffmpeg = resolve_ffmpeg(args.ffmpeg)
    if ffmpeg is None and not args.dry_run:
        print(
            "No se encontró ffmpeg. Instálalo y añádelo al PATH, o pasa --ffmpeg <ruta>. "
            "Descarga oficial: https://ffmpeg.org/download.html",
            file=sys.stderr,
        )
        return 2

    manifest_rows = read_manifest(args.manifest)
    known = {(row["scene"], row["frame"]) for row in manifest_rows}

    print(f"Videos encontrados: {len(plans)}")
    added = 0
    skipped = 0

    for plan in plans:
        split = split_for(plan.scene, args.seed)
        if plan.existing_frames and not args.overwrite:
            print(f"  [omitido] {plan.scene}: ya tiene {plan.existing_frames} cuadros "
                  f"(usa --overwrite para regenerar)")
            skipped += 1
            continue

        command = ffmpeg_command(args, plan, ffmpeg or "ffmpeg")
        print(f"  [{'plan' if args.dry_run else 'extrae'}] {plan.scene} "
              f"<- {plan.video.name} ({split})")
        if args.dry_run:
            print("      " + " ".join(command))
            continue

        plan.frame_dir.mkdir(parents=True, exist_ok=True)
        if args.overwrite:
            manifest_rows = [row for row in manifest_rows if row["scene"] != plan.scene]
            known = {(row["scene"], row["frame"]) for row in manifest_rows}

        result = subprocess.run(command, capture_output=True, text=True)
        if result.returncode != 0:
            print(f"      ffmpeg falló para {plan.video.name}: {result.stderr.strip()}",
                  file=sys.stderr)
            skipped += 1
            continue

        frames = sorted(plan.frame_dir.glob(f"{plan.video.stem}_*.jpg"))
        if not frames:
            print(f"      sin cuadros para {plan.video.name}", file=sys.stderr)
            skipped += 1
            continue

        for frame in frames:
            try:
                index = int(frame.stem.rsplit("_", 1)[1])
            except (IndexError, ValueError):
                continue
            relative = frame.as_posix()
            key = (plan.scene, relative)
            if key in known:
                continue
            manifest_rows.append({
                "scene": plan.scene,
                "video": plan.video.name,
                "frame": relative,
                "timestamp_s": f"{(index - 1) * args.interval:.1f}",
                "split": split,
            })
            known.add(key)
            added += 1

    if not args.dry_run:
        write_manifest(args.manifest, manifest_rows)

    print()
    print(f"Cuadros añadidos al manifest: {added}")
    print(f"Videos omitidos: {skipped}")
    print(f"Manifest: {args.manifest}")
    if args.dry_run:
        print("Modo --dry-run: no se escribió ningún archivo.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
