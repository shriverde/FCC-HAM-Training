#!/usr/bin/env python3
"""Render and crop the official NCVEC diagram PDFs for offline use in the app."""

from __future__ import annotations

import argparse
import subprocess
import tempfile
from pathlib import Path

from PIL import Image


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "app" / "src" / "main" / "assets" / "diagrams"
EXTRA_CROPS = {
    "E5-1": (0.04, 0.15, 0.49, 0.48, 1),
    "E6-1": (0.50, 0.15, 0.97, 0.46, 1),
    "E6-2": (0.04, 0.49, 0.49, 0.91, 1),
    "E6-3": (0.50, 0.49, 0.97, 0.91, 1),
    "E7-1": (0.03, 0.02, 0.50, 0.55, 2),
    "E7-2": (0.50, 0.02, 0.98, 0.55, 2),
    "E7-3": (0.03, 0.54, 0.51, 0.96, 2),
    "E9-1": (0.03, 0.03, 0.49, 0.48, 3),
    "E9-2": (0.49, 0.03, 0.97, 0.48, 3),
    "E9-3": (0.03, 0.47, 0.50, 0.98, 3),
}


def render(pdf: Path, prefix: Path) -> list[Path]:
    if not pdf.is_file():
        raise ValueError(f"Diagram PDF not found: {pdf}")
    subprocess.run(
        ["pdftoppm", "-png", "-r", "150", str(pdf), str(prefix)],
        check=True,
        capture_output=True,
        text=True,
    )
    return sorted(prefix.parent.glob(f"{prefix.name}-*.png"))


def crop_to_file(source: Path, destination: Path, box: tuple, page: int | None = None) -> None:
    with Image.open(source) as image:
        if page is not None and image.width > image.height:
            raise ValueError(f"Expected a portrait Extra figure sheet: {source}")
        left, top, right, bottom = box[:4]
        crop = image.crop(
            (
                round(image.width * left),
                round(image.height * top),
                round(image.width * right),
                round(image.height * bottom),
            ),
        )
        crop.save(destination, format="PNG", optimize=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--technician", type=Path, required=True)
    parser.add_argument("--general", type=Path, required=True)
    parser.add_argument("--extra", type=Path, required=True)
    args = parser.parse_args()

    OUTPUT.mkdir(parents=True, exist_ok=True)
    try:
        with tempfile.TemporaryDirectory(prefix="ncvec-diagrams-") as directory:
            temporary = Path(directory)
            technician_pages = render(args.technician, temporary / "technician")
            general_pages = render(args.general, temporary / "general")
            extra_pages = render(args.extra, temporary / "extra")
            if len(technician_pages) != 3 or len(general_pages) != 1 or len(extra_pages) != 3:
                raise ValueError("Unexpected number of pages in the supplied NCVEC diagram PDFs.")

            for index, page in enumerate(technician_pages, start=1):
                crop_to_file(page, OUTPUT / f"T-{index}.png", (0.03, 0.03, 0.97, 0.97))
            crop_to_file(general_pages[0], OUTPUT / "G7-1.png", (0.03, 0.03, 0.97, 0.97))
            for name, (left, top, right, bottom, page_number) in EXTRA_CROPS.items():
                crop_to_file(
                    extra_pages[page_number - 1],
                    OUTPUT / f"{name}.png",
                    (left, top, right, bottom),
                    page=page_number,
                )
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Diagram rendering failed: {error}\n")

    print(f"Rendered 14 official diagrams to {OUTPUT}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
