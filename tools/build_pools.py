#!/usr/bin/env python3
"""Convert the official NCVEC question-pool PDFs into the app's validated JSON format."""

from __future__ import annotations

import argparse
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "app" / "src" / "main" / "assets" / "pools"

POOL_CONFIG = {
    "technician": {
        "element": "TECHNICIAN",
        "label": "Technician",
        "version": "2026-2030",
        "effectiveFrom": "2026-07-01",
        "effectiveTo": "2030-06-30",
        "errataAsOf": "2026-02-19",
        "expectedActiveQuestions": 408,
        "errataChecks": {
            "T1C01": {"questionText": "For which classes of amateur radio licenses does the FCC currently issue new licenses?"},
            "T5A05": {"questionText": "A difference in which of the following causes electron flow?"},
            "T7A09": {"questionText": "What is the function of the switch which selects either SSB or CW-FM on some VHF power amplifiers?"},
            "T0A10": {"questionText": "What hazard exists when rapidly charging or discharging an unprotected battery?"},
        },
        "sourceUrl": "https://www.ncvec.org/index.php/2026-2030-technician-question-pool",
        "pdfUrl": (
            "https://www.ncvec.org/downloads/2026-2030%20Technician%20Pool%20and%20Syllabus"
            "%20Public%20Release%20Feb%2019%202026.pdf"
        ),
        "withdrawnQuestions": [],
    },
    "general": {
        "element": "GENERAL",
        "label": "General",
        "version": "2023-2027",
        "effectiveFrom": "2023-07-01",
        "effectiveTo": "2027-06-30",
        "errataAsOf": "2026-02-04",
        "expectedActiveQuestions": 423,
        "errataChecks": {
            "G1A05": {"choiceD": "All these choices are correct"},
            "G2E12": {"choiceD": "All these choices are correct"},
        },
        "sourceUrl": "https://www.ncvec.org/index.php/2023-2027-general-question-pool-release",
        "pdfUrl": (
            "https://www.ncvec.org/downloads/General%20Class%20Pool%20and%20Syllabus"
            "%202023-2027%20Public%20Release%20with%206th%20Errata%20Feb%204%202026.pdf"
        ),
        "withdrawnQuestions": [
            ("G1A04", "2026-02-04"),
            ("G1C09", "2026-02-04"),
            ("G8C01", "2024-11-08"),
            ("G1E09", "2024-03-06"),
            ("G1C08", "2023-12-01"),
            ("G1C10", "2023-12-01"),
            ("G6B09", "2023-04-10"),
            ("G9C06", None),
            ("G9D13", None),
        ],
    },
    "extra": {
        "element": "EXTRA",
        "label": "Amateur Extra",
        "version": "2024-2028",
        "effectiveFrom": "2024-07-01",
        "effectiveTo": "2028-06-30",
        "errataAsOf": "2026-02-04",
        "expectedActiveQuestions": 599,
        "errataChecks": {
            "E1D07": {"questionText": "Which of the following HF amateur bands include allocations for space stations?"},
            "E1F03": {"choiceD": "The amplifier is constructed or modified by an amateur radio operator for use at an amateur station"},
            "E4D12": {"questionContains": "transmit power level of 10 W (+40 dBm)"},
            "E4D13": {"questionContains": "transmit power of 10 W (+40 dBm)"},
            "E6A06": {"choiceB": "The change in collector current with respect to the change in base current"},
        },
        "sourceUrl": "https://www.ncvec.org/index.php/2024-2028-extra-class-question-pool-release",
        "pdfUrl": (
            "https://www.ncvec.org/downloads/2024-2028%20Extra%20Class%20Question%20Pool%20and"
            "%20Syllabus%20Public%20Release%20with%204th%20Errata%20Feb%204%202026.pdf"
        ),
        "withdrawnQuestions": [
            ("E4D05", "2026-02-04"),
            ("E6D07", "2025-09-24"),
            ("E2A13", "2024-11-08"),
            ("E9E10", "2024-01-31"),
        ],
    },
}

QUESTION_HEADER = re.compile(r"^([TGE]\d[A-Z]\d{2})\s+\(([A-D])\)(?:\s+\[[^\]]+\])?\s*$")
SUBTOPIC_HEADER = re.compile(r"^([TGE]\d[A-Z])\s+(.*)$")
OPTION_LINE = re.compile(r"^([A-D])\.\s*(.*)$")
DIAGRAM_REF = re.compile(r"\b(?:Figure|Diagram)\s+([TGE]-\d+|[TGE]\d+-\d+|\d+-\d+)\b", re.IGNORECASE)


def plain_line(line: str) -> str:
    return line.replace("\f", "").strip()


def collapsed(lines: list[str]) -> str:
    return re.sub(r"\s+", " ", " ".join(part.strip() for part in lines if part.strip())).strip()


def read_pdf_text(pdf: Path) -> list[str]:
    if not pdf.is_file():
        raise ValueError(f"PDF not found: {pdf}")
    with tempfile.NamedTemporaryFile(suffix=".txt") as extracted:
        subprocess.run(
            ["pdftotext", "-layout", str(pdf), extracted.name],
            check=True,
            capture_output=True,
            text=True,
        )
        return Path(extracted.name).read_text(encoding="utf-8").splitlines()


def parse_topics(lines: list[str], first_question: int) -> dict[str, str]:
    topics: dict[str, str] = {}
    current: str | None = None
    parts: list[str] = []

    def save() -> None:
        if current and parts:
            topics[current] = collapsed(parts)

    for raw in lines[:first_question]:
        line = plain_line(raw)
        match = SUBTOPIC_HEADER.match(line)
        if match:
            save()
            current = match.group(1)
            parts = [match.group(2).lstrip(" –—-")]
        elif current and line and not line.startswith(
            ("SUBELEMENT", "FCC Element", "Effective", "Question Pool", "Released")
        ):
            parts.append(line)
        elif line.startswith("SUBELEMENT"):
            save()
            current = None
            parts = []
    save()
    return topics


def parse_questions(lines: list[str], config: dict, pool_key: str) -> list[dict]:
    normalized = [plain_line(line) for line in lines]
    pool_start = next(
        (
            index
            for index, line in enumerate(normalized)
            if re.fullmatch(r"FCC Element \d Question Pool", line)
        ),
        None,
    )
    if pool_start is None:
        raise ValueError(f"Could not locate the question section for {pool_key}.")
    question_indexes = [
        index
        for index, line in enumerate(normalized)
        if index > pool_start and QUESTION_HEADER.match(line)
    ]
    if not question_indexes:
        raise ValueError(f"No question records found for {pool_key}.")

    first_pool_question = next(
        (
            index
            for index in question_indexes
            if any(
                OPTION_LINE.match(line)
                for line in normalized[index + 1 : next_question_index(normalized, index)]
            )
        ),
        None,
    )
    if first_pool_question is None:
        raise ValueError(f"No complete question record found for {pool_key}.")
    topics = parse_topics(normalized, first_pool_question)
    questions = []
    for index in question_indexes:
        match = QUESTION_HEADER.match(normalized[index])
        assert match is not None
        question_id, correct_answer = match.groups()
        if not question_id.startswith({"technician": "T", "general": "G", "extra": "E"}[pool_key]):
            raise ValueError(f"Unexpected question ID {question_id} in {pool_key} pool.")

        prompt_lines: list[str] = []
        choice_parts: dict[str, list[str]] = {}
        current_choice: str | None = None
        for line in normalized[index + 1 :]:
            if line == "~~" or QUESTION_HEADER.match(line):
                break
            option = OPTION_LINE.match(line)
            if option:
                current_choice, text = option.groups()
                choice_parts[current_choice] = [text]
            elif current_choice is None:
                if line:
                    prompt_lines.append(line)
            elif line:
                choice_parts[current_choice].append(line)

        if not choice_parts:
            continue
        if list(choice_parts) != ["A", "B", "C", "D"]:
            raise ValueError(f"{question_id} does not have exactly four A-D answer choices.")
        prompt = collapsed(prompt_lines)
        if not prompt:
            raise ValueError(f"{question_id} has no question text.")

        topic_id = question_id[:3]
        topic = topics.get(topic_id)
        if not topic:
            raise ValueError(f"No syllabus topic was found for {question_id} ({topic_id}).")
        diagram = DIAGRAM_REF.search(prompt)
        questions.append(
            {
                "id": question_id,
                "element": config["element"],
                "poolVersion": config["version"],
                "effectiveFrom": config["effectiveFrom"],
                "effectiveTo": config["effectiveTo"],
                "subelement": question_id[:2],
                "topicId": topic_id,
                "topic": topic,
                "questionText": prompt,
                "choices": [
                    {"label": label, "text": collapsed(choice_parts[label])}
                    for label in "ABCD"
                ],
                "correctAnswer": correct_answer,
                "explanation": None,
                "diagramAssetReference": diagram.group(1) if diagram else None,
                "sourceUrl": config["sourceUrl"],
                "withdrawn": False,
            }
        )
    return questions


def next_question_index(lines: list[str], index: int) -> int:
    for next_index in range(index + 1, len(lines)):
        if lines[next_index] == "~~" or QUESTION_HEADER.match(lines[next_index]):
            return next_index
    return len(lines)


def build_pool(pool_key: str, pdf: Path) -> dict:
    config = POOL_CONFIG[pool_key]
    lines = read_pdf_text(pdf)
    questions = parse_questions(lines, config, pool_key)
    if len(questions) != config["expectedActiveQuestions"]:
        raise ValueError(
            f"{pool_key} expected {config['expectedActiveQuestions']} active questions, "
            f"found {len(questions)}. Verify the source PDF and update the pool configuration."
        )
    ids = [question["id"] for question in questions]
    if len(ids) != len(set(ids)):
        raise ValueError(f"The {pool_key} pool contains duplicate question IDs.")

    withdrawn = [
        {
            "id": question_id,
            "withdrawn": True,
            "noticeDate": notice_date,
            "sourceUrl": config["sourceUrl"],
        }
        for question_id, notice_date in config["withdrawnQuestions"]
    ]
    if set(ids) & {item["id"] for item in withdrawn}:
        raise ValueError(f"The {pool_key} pool lists a withdrawn question as active.")

    return {
        "schemaVersion": 1,
        "element": config["element"],
        "elementLabel": config["label"],
        "poolVersion": config["version"],
        "effectiveFrom": config["effectiveFrom"],
        "effectiveTo": config["effectiveTo"],
        "errataAsOf": config["errataAsOf"],
        "sourceUrl": config["sourceUrl"],
        "pdfUrl": config["pdfUrl"],
        "withdrawnQuestions": withdrawn,
        "questions": questions,
    }


def validate_existing() -> None:
    for pool_key, config in POOL_CONFIG.items():
        path = OUTPUT / f"{pool_key}.json"
        data = json.loads(path.read_text(encoding="utf-8"))
        questions = data.get("questions")
        if data.get("schemaVersion") != 1 or data.get("element") != config["element"]:
            raise ValueError(f"{path}: unsupported schema or incorrect element.")
        if not isinstance(questions, list) or not questions:
            raise ValueError(f"{path}: no question records.")
        if len(questions) != config["expectedActiveQuestions"]:
            raise ValueError(
                f"{path}: expected {config['expectedActiveQuestions']} questions, "
                f"found {len(questions)}."
            )
        ids = set()
        for question in questions:
            question_id = question["id"]
            if question_id in ids:
                raise ValueError(f"{path}: duplicate question ID {question_id}.")
            ids.add(question_id)
            if (
                question["element"] != config["element"]
                or question["poolVersion"] != config["version"]
                or question["effectiveFrom"] != config["effectiveFrom"]
                or question["effectiveTo"] != config["effectiveTo"]
                or question["sourceUrl"] != config["sourceUrl"]
                or question["withdrawn"]
            ):
                raise ValueError(f"{path}: {question_id} is misclassified.")
            if question["subelement"] != question_id[:2] or question["topicId"] != question_id[:3]:
                raise ValueError(f"{path}: {question_id} has an invalid syllabus classification.")
            if len(question["choices"]) != 4 or [a["label"] for a in question["choices"]] != list("ABCD"):
                raise ValueError(f"{path}: {question_id} must have four choices.")
            if question["correctAnswer"] not in {choice["label"] for choice in question["choices"]}:
                raise ValueError(f"{path}: {question_id} has an invalid correct answer.")
            if not all(choice["text"] for choice in question["choices"]):
                raise ValueError(f"{path}: {question_id} has an empty answer choice.")
            if not all(question.get(key) for key in ("questionText", "subelement", "topicId", "topic", "sourceUrl")):
                raise ValueError(f"{path}: {question_id} is missing required content.")
            diagram = question.get("diagramAssetReference")
            if diagram and not (ROOT / "app" / "src" / "main" / "assets" / "diagrams" / f"{diagram}.png").is_file():
                raise ValueError(f"{path}: diagram asset {diagram}.png is missing.")
        withdrawn_ids = {row["id"] for row in data["withdrawnQuestions"]}
        expected_withdrawn = {question_id for question_id, _ in config["withdrawnQuestions"]}
        if withdrawn_ids != expected_withdrawn:
            raise ValueError(f"{path}: withdrawn-question notices do not match pool configuration.")
        if any(not row["withdrawn"] or row["sourceUrl"] != config["sourceUrl"] for row in data["withdrawnQuestions"]):
            raise ValueError(f"{path}: a withdrawal notice is misclassified.")
        if ids & withdrawn_ids:
            raise ValueError(f"{path}: active and withdrawn IDs overlap.")
        question_by_id = {question["id"]: question for question in questions}
        for question_id, checks in config["errataChecks"].items():
            question = question_by_id.get(question_id)
            if question is None:
                raise ValueError(f"{path}: required errata question {question_id} is missing.")
            if "questionText" in checks and question["questionText"] != checks["questionText"]:
                raise ValueError(f"{path}: latest errata text for {question_id} does not match NCVEC.")
            if "questionContains" in checks and checks["questionContains"] not in question["questionText"]:
                raise ValueError(f"{path}: latest errata text for {question_id} does not match NCVEC.")
            for label, key in (("choiceB", "B"), ("choiceD", "D")):
                if label in checks:
                    choice_text = next(choice["text"] for choice in question["choices"] if choice["label"] == key)
                    if choice_text != checks[label]:
                        raise ValueError(f"{path}: latest errata answer for {question_id} does not match NCVEC.")
        print(f"{config['label']}: {len(questions)} active questions, {len(withdrawn_ids)} withdrawn IDs")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    for key in POOL_CONFIG:
        parser.add_argument(f"--{key}", type=Path, help=f"NCVEC {key} pool PDF")
    parser.add_argument("--validate-only", action="store_true", help="Validate the bundled JSON files.")
    args = parser.parse_args()

    try:
        if args.validate_only:
            validate_existing()
            return 0
        missing = [key for key in POOL_CONFIG if getattr(args, key) is None]
        if missing:
            parser.error("Provide the three pool PDFs, or use --validate-only.")
        OUTPUT.mkdir(parents=True, exist_ok=True)
        for key in POOL_CONFIG:
            data = build_pool(key, getattr(args, key))
            destination = OUTPUT / f"{key}.json"
            destination.write_text(
                json.dumps(data, ensure_ascii=False, indent=2) + "\n",
                encoding="utf-8",
            )
            print(f"Wrote {len(data['questions'])} active {key} questions to {destination}")
        validate_existing()
    except (OSError, ValueError, subprocess.CalledProcessError, json.JSONDecodeError) as error:
        print(f"Pool import failed: {error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
