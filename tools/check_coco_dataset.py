#!/usr/bin/env python3
"""Valida anotaciones COCO de FarusFly antes de entrenar.

Comprueba estructura, identificadores, cajas dentro del cuadro, polígonos y que
ninguna escena aparezca en dos particiones distintas.

Ejemplo:
    py -3 tools/check_coco_dataset.py --annotations datasets/annotations/instances.json \
        --images-root datasets/frames --manifest datasets/manifest.csv

Código de salida: 0 correcto, 1 errores de datos, 2 error de uso o lectura.
"""

from __future__ import annotations

import argparse
import csv
import json
import sys
from collections import Counter, defaultdict
from dataclasses import dataclass, field
from pathlib import Path

TOLERANCE_PX = 1.5
HEIGHT_BUCKETS = [(0, 16), (16, 32), (32, 64), (64, 128), (128, 10 ** 9)]


@dataclass
class Report:
    errors: list[str] = field(default_factory=list)
    warnings: list[str] = field(default_factory=list)

    def error(self, message: str) -> None:
        self.errors.append(message)

    def warn(self, message: str) -> None:
        self.warnings.append(message)


def parse_args(argv: list[str]) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Valida COCO y coherencia de particiones por escena",
        formatter_class=argparse.ArgumentDefaultsHelpFormatter,
    )
    parser.add_argument("--annotations", required=True, nargs="+", type=Path,
                        help="Uno o varios archivos COCO JSON")
    parser.add_argument("--images-root", type=Path, default=None,
                        help="Carpeta donde resolver los file_name (por ejemplo datasets/frames)")
    parser.add_argument("--manifest", type=Path, default=None,
                        help="manifest.csv para comprobar la partición de cada escena")
    parser.add_argument("--expected-categories", default="arbol,rama",
                        help="Lista separada por comas de clases obligatorias")
    parser.add_argument("--strict", action="store_true",
                        help="Trata avisos seleccionados como errores")
    return parser.parse_args(argv)


def is_number(value: object) -> bool:
    return isinstance(value, (int, float)) and not isinstance(value, bool)


def load_json(path: Path, report: Report) -> dict | None:
    try:
        with path.open(encoding="utf-8") as handle:
            data = json.load(handle)
    except OSError as error:
        report.error(f"No se pudo leer {path}: {error}")
        return None
    except json.JSONDecodeError as error:
        report.error(f"JSON inválido en {path}: {error}")
        return None
    if not isinstance(data, dict):
        report.error(f"{path}: la raíz debe ser un objeto JSON")
        return None
    return data


def read_manifest(path: Path, report: Report) -> dict[str, set[str]]:
    scene_splits: dict[str, set[str]] = defaultdict(set)
    if not path.is_file():
        report.warn(f"No existe el manifest {path}; no se comprobarán particiones")
        return scene_splits
    try:
        with path.open(newline="", encoding="utf-8") as handle:
            for row in csv.DictReader(handle):
                scene = (row.get("scene") or "").strip()
                split = (row.get("split") or "").strip()
                if scene and split:
                    scene_splits[scene].add(split)
    except OSError as error:
        report.warn(f"No se pudo leer el manifest {path}: {error}")
    return scene_splits


def scene_of(file_name: str) -> str:
    parent = Path(file_name.replace("\\", "/")).parent
    name = parent.name
    return name if name and name != "." else "(sin_escena)"


def resolve_image(images_root: Path | None, file_name: str) -> Path | None:
    if images_root is None:
        return None
    relative = Path(file_name.replace("\\", "/"))
    candidates = [images_root / relative]
    parts = relative.parts
    if parts and parts[0] == "frames":
        candidates.append(images_root / Path(*parts[1:]))
    for candidate in candidates:
        if candidate.is_file():
            return candidate
    return None


def check_polygon(segmentation: object, annotation_id: int, report: Report) -> None:
    if segmentation in ([], None):
        return
    if not isinstance(segmentation, list):
        report.error(f"anotación {annotation_id}: segmentation debe ser una lista")
        return
    for index, polygon in enumerate(segmentation):
        if not isinstance(polygon, list):
            report.error(f"anotación {annotation_id}: el polígono {index} debe ser una lista")
            continue
        if len(polygon) < 6 or len(polygon) % 2 != 0:
            report.error(
                f"anotación {annotation_id}: el polígono {index} debe tener un número par "
                f"de coordenadas y al menos 3 puntos (tiene {len(polygon)})"
            )
            continue
        if not all(is_number(value) for value in polygon):
            report.error(f"anotación {annotation_id}: el polígono {index} tiene valores no numéricos")


def check_dataset(data: dict, path: Path, images_root: Path | None,
                  expected: set[str], report: Report) -> dict:
    stats = {"images": 0, "annotations": 0, "per_class": Counter(),
             "per_scene": Counter(), "empty_images": 0, "missing_images": 0,
             "heights": Counter(), "scenes": set()}

    categories = data.get("categories")
    if not isinstance(categories, list) or not categories:
        report.error(f"{path}: falta la lista 'categories'")
        return stats

    category_names: dict[int, str] = {}
    for category in categories:
        if not isinstance(category, dict):
            report.error(f"{path}: categoría no válida: {category!r}")
            continue
        category_id = category.get("id")
        name = category.get("name")
        if not is_number(category_id):
            report.error(f"{path}: categoría sin id numérico: {category!r}")
            continue
        if not isinstance(name, str) or not name.strip():
            report.error(f"{path}: categoría {category_id} sin nombre")
            continue
        category_names[int(category_id)] = name

    missing = expected - set(category_names.values())
    if missing:
        report.error(f"{path}: faltan categorías esperadas: {', '.join(sorted(missing))}")

    images = data.get("images")
    if not isinstance(images, list):
        report.error(f"{path}: falta la lista 'images'")
        return stats

    image_by_id: dict[int, dict] = {}
    for image in images:
        if not isinstance(image, dict):
            report.error(f"{path}: imagen no válida: {image!r}")
            continue
        image_id = image.get("id")
        file_name = image.get("file_name")
        width = image.get("width")
        height = image.get("height")
        if not is_number(image_id):
            report.error(f"{path}: imagen sin id numérico: {file_name!r}")
            continue
        image_id = int(image_id)
        if image_id in image_by_id:
            report.error(f"{path}: id de imagen duplicado: {image_id}")
            continue
        if not isinstance(file_name, str) or not file_name.strip():
            report.error(f"{path}: imagen {image_id} sin file_name")
            continue
        if not is_number(width) or not is_number(height) or width <= 0 or height <= 0:
            report.error(f"{path}: imagen {image_id} con tamaño inválido: {width}x{height}")
            continue
        image_by_id[image_id] = image
        stats["images"] += 1
        stats["scenes"].add(scene_of(file_name))
        if images_root is not None and resolve_image(images_root, file_name) is None:
            stats["missing_images"] += 1

    annotations = data.get("annotations")
    if not isinstance(annotations, list):
        report.error(f"{path}: falta la lista 'annotations'")
        return stats

    annotation_ids: set[int] = set()
    annotated_images: set[int] = set()

    for annotation in annotations:
        if not isinstance(annotation, dict):
            report.error(f"{path}: anotación no válida: {annotation!r}")
            continue
        annotation_id = annotation.get("id")
        image_id = annotation.get("image_id")
        category_id = annotation.get("category_id")
        if not is_number(annotation_id):
            report.error(f"{path}: anotación sin id numérico")
            continue
        annotation_id = int(annotation_id)
        if annotation_id in annotation_ids:
            report.error(f"{path}: id de anotación duplicado: {annotation_id}")
            continue
        annotation_ids.add(annotation_id)

        if not is_number(image_id) or int(image_id) not in image_by_id:
            report.error(f"{path}: anotación {annotation_id} apunta a image_id inexistente: {image_id}")
            continue
        if not is_number(category_id) or int(category_id) not in category_names:
            report.error(f"{path}: anotación {annotation_id} usa category_id inexistente: {category_id}")
            continue

        image = image_by_id[int(image_id)]
        category_name = category_names[int(category_id)]
        annotated_images.add(int(image_id))

        bbox = annotation.get("bbox")
        if not isinstance(bbox, list) or len(bbox) != 4 or not all(is_number(v) for v in bbox):
            report.error(f"{path}: anotación {annotation_id} con bbox inválido: {bbox!r}")
            continue
        x, y, w, h = (float(v) for v in bbox)
        if w <= 0 or h <= 0:
            report.error(f"{path}: anotación {annotation_id} con ancho o alto no positivo: {w}x{h}")
            continue

        image_w = float(image["width"])
        image_h = float(image["height"])
        if x < -TOLERANCE_PX or y < -TOLERANCE_PX:
            report.error(f"{path}: anotación {annotation_id} empieza fuera del cuadro: ({x}, {y})")
        if x + w > image_w + TOLERANCE_PX or y + h > image_h + TOLERANCE_PX:
            report.error(
                f"{path}: anotación {annotation_id} excede el cuadro "
                f"({x + w:.1f}x{y + h:.1f} > {image_w:.0f}x{image_h:.0f})"
            )

        check_polygon(annotation.get("segmentation"), annotation_id, report)

        area = annotation.get("area")
        if is_number(area) and area <= 0:
            report.error(f"{path}: anotación {annotation_id} con area no positiva: {area}")

        stats["annotations"] += 1
        stats["per_class"][category_name] += 1
        stats["per_scene"][scene_of(image["file_name"])] += 1
        for low, high in HEIGHT_BUCKETS:
            if low <= h < high:
                label = f"{low}-{high}" if high < 10 ** 9 else f"{low}+"
                stats["heights"][label] += 1
                break

    stats["empty_images"] = len(image_by_id) - len(annotated_images)

    duplicated_names = Counter(
        image["file_name"] for image in image_by_id.values()
    )
    for file_name, count in duplicated_names.items():
        if count > 1:
            report.error(f"{path}: file_name repetido {count} veces: {file_name}")

    return stats


def main(argv: list[str]) -> int:
    args = parse_args(argv)
    report = Report()
    expected = {name.strip() for name in args.expected_categories.split(",") if name.strip()}

    scene_splits = read_manifest(args.manifest, report) if args.manifest else {}

    totals = {"images": 0, "annotations": 0, "empty": 0, "missing": 0}
    per_class: Counter = Counter()
    per_scene: Counter = Counter()
    per_file: list[tuple[Path, dict]] = []

    for path in args.annotations:
        data = load_json(path, report)
        if data is None:
            continue
        stats = check_dataset(data, path, args.images_root, expected, report)
        per_file.append((path, stats))
        totals["images"] += stats["images"]
        totals["annotations"] += stats["annotations"]
        totals["empty"] += stats["empty_images"]
        totals["missing"] += stats["missing_images"]
        per_class.update(stats["per_class"])
        per_scene.update(stats["per_scene"])

    if len(args.annotations) > 1:
        seen: dict[str, str] = {}
        for path, stats in per_file:
            split = path.stem
            for scene in stats["scenes"]:
                if scene in seen and seen[scene] != split:
                    report.error(
                        f"escena '{scene}' aparece en dos particiones: "
                        f"{seen[scene]} y {split}"
                    )
                seen[scene] = split

    for scene, splits in scene_splits.items():
        if len(splits) > 1:
            report.error(f"escena '{scene}' tiene varias particiones en el manifest: "
                         f"{', '.join(sorted(splits))}")

    if totals["missing"]:
        message = f"{totals['missing']} imágenes no encontradas bajo {args.images_root}"
        if args.strict:
            report.error(message)
        else:
            report.warn(message)

    if totals["empty"]:
        report.warn(f"{totals['empty']} imágenes sin ninguna anotación")

    print("Resumen del conjunto")
    print(f"  Archivos COCO:      {len(per_file)}")
    print(f"  Imágenes:           {totals['images']}")
    print(f"  Anotaciones:        {totals['annotations']}")
    for name, count in sorted(per_class.items()):
        print(f"    {name:<12} {count}")
    if per_scene:
        print("  Escenas:")
        for scene, count in sorted(per_scene.items()):
            print(f"    {scene:<40} {count} anotaciones")
    for path, stats in per_file:
        if stats["heights"]:
            print(f"  Alturas de caja en {path.name}:")
            for label, count in sorted(stats["heights"].items()):
                print(f"    {label:<12} {count}")

    for warning in report.warnings:
        print(f"AVISO: {warning}", file=sys.stderr)
    for error in report.errors:
        print(f"ERROR: {error}", file=sys.stderr)

    if report.errors:
        print(f"\nFalló la validación con {len(report.errors)} error(es).", file=sys.stderr)
        return 1
    print("\nValidación correcta.")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
