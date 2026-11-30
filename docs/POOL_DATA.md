# Official Question Pool Data

## Data integrity and provenance

The app must present official pool questions as published, not as generated or paraphrased content. Pool source is the NCVEC Question Pool Committee's official releases, including the current published pool PDFs, errata, withdrawal notices, and official figure PDFs.

NCVEC has released these pool PDFs into the public domain. The corresponding official release pages are:

- [2026–2030 Technician pool](https://www.ncvec.org/index.php/2026-2030-technician-question-pool)
- [2023–2027 General pool](https://www.ncvec.org/index.php/2023-2027-general-question-pool-release)
- [2024–2028 Extra Class pool](https://www.ncvec.org/index.php/2024-2028-extra-class-question-pool-release)

The bundled pool metadata at this project revision is:

| JSON file / element | Pool version | Effective dates | Errata applied through | Active question count | Withdrawn notice count |
| --- | --- | --- | --- | ---: | ---: |
| `technician.json` / Technician | 2026–2030 | 2026-07-01–2030-06-30 | 2026-02-19 | 408 | 0 |
| `general.json` / General | 2023–2027 | 2023-07-01–2027-06-30 | 2026-02-04 | 423 | 9 |
| `extra.json` / Amateur Extra | 2024–2028 | 2024-07-01–2028-06-30 | 2026-02-04 | 599 | 4 |

The Technician errata changes T1C01, T5A05, T7A09, and T0A10. The bundled General PDF includes its sixth errata; General withdrawal IDs are G1A04, G1C09, G8C01, G1E09, G1C08, G1C10, G6B09, G9C06, and G9D13. The General first-errata page does not specify a calendar date for G9C06 and G9D13, so those notice records intentionally store a null date. The Extra PDF includes its fourth errata; withdrawn IDs are E4D05, E6D07, E2A13, and E9E10.

The authoritative date/version values and selected errata checks also live in `tools/build_pools.py`. Update those values when NCVEC publishes a newer pool, erratum, or withdrawal notice. A date shown as the latest applied errata is a source snapshot, not an automatically refreshed network status.

## Asset layout and question schema

The Android app loads each element independently from:

```text
app/src/main/assets/pools/technician.json
app/src/main/assets/pools/general.json
app/src/main/assets/pools/extra.json
```

Each file is UTF-8 JSON with a top-level schema version. Pool-level fields:

| Field | Meaning |
| --- | --- |
| `schemaVersion` | App pool-file schema; currently integer `1`. |
| `element` | Stable app enum ID: `TECHNICIAN`, `GENERAL`, or `EXTRA`. |
| `elementLabel` | Display name. |
| `poolVersion` | Official pool's four-year version range. |
| `effectiveFrom`, `effectiveTo` | ISO `YYYY-MM-DD` dates. |
| `errataAsOf` | Date of the latest included official errata/notice snapshot. |
| `sourceUrl` | NCVEC element release page; each active question repeats this. |
| `pdfUrl` | URL of the authoritative source PDF used to generate the file. |
| `withdrawnQuestions` | Withdrawal notice records; these IDs must not occur in `questions`. |
| `questions` | Active question records only. |

Each active question has the following shape:

```json
{
  "id": "T1A01",
  "element": "TECHNICIAN",
  "poolVersion": "2026-2030",
  "effectiveFrom": "2026-07-01",
  "effectiveTo": "2030-06-30",
  "subelement": "T1",
  "topicId": "T1A",
  "topic": "Purpose and permissible use of the Amateur Radio Service; ...",
  "questionText": "Which of the following is part of the Basis and Purpose of the Amateur Radio Service?",
  "choices": [
    {"label": "A", "text": "Providing personal radio communications for as many citizens as possible"},
    {"label": "B", "text": "Providing communications for international contesting"},
    {"label": "C", "text": "Advancing skills in the technical and communication phases of the radio art"},
    {"label": "D", "text": "All these choices are correct"}
  ],
  "correctAnswer": "C",
  "explanation": null,
  "diagramAssetReference": null,
  "sourceUrl": "https://www.ncvec.org/index.php/2026-2030-technician-question-pool",
  "withdrawn": false
}
```

`id` is the permanent pool ID and encodes the element, subelement, topic, and question number. `topic` is the official syllabus description for `topicId`. `choices` must be exactly four nonempty options in A–D order. `correctAnswer` is the label from the official key. `explanation` is null unless a study explanation is supplied by an authoritative source; the app does not infer an explanation from an answer key. `diagramAssetReference` is either null or the filename stem of a bundled figure in `assets/diagrams/`. Active questions must have `withdrawn: false`.

A withdrawn notice is separate from the active practice records:

```json
{
  "id": "G1A04",
  "withdrawn": true,
  "noticeDate": "2026-02-04",
  "sourceUrl": "https://www.ncvec.org/index.php/2023-2027-general-question-pool-release"
}
```

`noticeDate` may be null if the current official source does not publish the withdrawal date. Preserve the withdrawn ID, date when published, and official source, but do not copy withdrawn question text into the active list.

The pool JSON schema version is separate from the Android/Room schema version and from the official pool version. A compatible new pool can normally replace the JSON file without changes to study logic. If the record schema changes, update `schemaVersion` and `QuestionPoolRepository` together.

## Diagram files

Question figures are bundled as PNGs in `app/src/main/assets/diagrams/`. The current assets include Technician T-1 through T-3, General G7-1, and Extra E5-1, E6-1 through E6-3, E7-1 through E7-3, and E9-1 through E9-3. Every non-null question figure reference must have a matching `{reference}.png` file.

`tools/build_diagrams.py` converts the official figure PDFs to page images using Poppler's `pdftoppm`, then crops each referenced figure using fixed normalized page-coordinate boxes. If a new official PDF changes page count or figure positions, inspect each crop and update the coordinate mapping before replacing bundled assets. The script requires Python 3 and Pillow. It accepts all three official figure PDFs; the Technician diagram PDF is normally linked from the Technician release page, the General figure is published by NCVEC, and the Extra figures are published on the Extra release page.

## Rebuild or update pool JSON

### Requirements

- Python 3.10 or later.
- Poppler's `pdftotext` command, which extracts the official PDF text while preserving line layout.
- The latest official NCVEC PDF for each element. The generator requires PDFs for Technician, General, and Extra in a single run.

The input PDFs are source material for the conversion; the tool does not download them or select a source on its own. Download them from NCVEC, save them outside the generated asset directory, and inspect them against the release page before updating the pool configuration.

### Update procedure

1. Read the NCVEC release page and published errata/withdrawal notice for each element. Confirm which PDF is the current final pool and its effective dates.
2. Review `POOL_CONFIG` in `tools/build_pools.py`. Update the pool version, dates, errata snapshot, expected active question count, official page and PDF URLs, withdrawn ID/date list, and explicit `errataChecks` for changed questions/answers.
3. Download all three current PDFs, then generate the JSON:

   ```sh
   python3 tools/build_pools.py \
     --technician /path/to/technician-pool.pdf \
     --general /path/to/general-pool.pdf \
     --extra /path/to/extra-pool.pdf
   ```

4. If the official figures changed, download the corresponding three figure PDFs and rebuild the offline PNGs:

   ```sh
   python3 tools/build_diagrams.py \
     --technician /path/to/technician-diagrams.pdf \
     --general /path/to/general-diagrams.pdf \
     --extra /path/to/extra-diagrams.pdf
   ```

5. Run validation and inspect the generated differences:

   ```sh
   python3 tools/build_pools.py --validate-only
   git diff -- app/src/main/assets/pools app/src/main/assets/diagrams tools/build_pools.py
   ```

6. Compare the newly generated question text and choices, especially all entries named in errata, directly against the official NCVEC PDFs/web notices. Confirm that figure-based questions point to the right diagram. Build and exercise the app before shipping updated assets.

### What the importer checks

`tools/build_pools.py` locates the actual question-pool section in each PDF, reads syllabus subtopic descriptions, and extracts each question ID, correct-answer letter, prompt, and four A–D choices. It rejects missing PDFs, unknown pool boundaries, missing syllabus topics, malformed questions, duplicate IDs, wrong element/version/effective dates, unexpected active-question counts, incorrect withdrawal separation, missing figures, and discrepancies in configured errata spot checks. It serializes null explanations and figure references explicitly.

`--validate-only` checks the checked-in JSON independently of the PDFs: schema and pool identity, expected record counts, IDs and topic classification, pool metadata, four nonempty ordered choices, correct answer, source URL, withdrawn IDs/date/source, errata spot checks, and availability of every referenced diagram file.

The generated counts are deliberate safeguards. When a legitimately updated NCVEC pool changes the count, first confirm the release and deleted-question notices, then update the expected count and withdrawal list; never bypass a validation failure by accepting a partial parse.

## Progress-file export formats

These user progress files are separate from the bundled official question-pool JSON files. They use their own schema version (`1`) and are read or written through Android's Storage Access Framework.

### JSON

The top-level object contains arrays named `attempts`, `reviewMarkers`, and `sessions`:

```json
{
  "schemaVersion": 1,
  "attempts": [
    {
      "questionId": "T1A01",
      "element": "TECHNICIAN",
      "subelement": "T1",
      "selectedAnswer": "C",
      "isCorrect": true,
      "attemptedAt": 1796064000000
    }
  ],
  "reviewMarkers": [
    {"questionId": "T1A01", "element": "TECHNICIAN", "markedAt": 1796064000000}
  ],
  "sessions": [
    {
      "sessionId": "generated-unique-session-id",
      "mode": "TOPIC",
      "element": "TECHNICIAN",
      "startedAt": 1796064000000,
      "finishedAt": 1796067600000,
      "score": 1,
      "totalQuestions": 1
    }
  ]
}
```

Timestamps are Unix epoch milliseconds. `selectedAnswer` is the label A–D or the empty string for an unanswered exam question. `finishedAt` may be JSON null for an active session. Session modes are `TOPIC`, `RANDOM`, `MISSED`, and `EXAM`.

### CSV

CSV uses one header and one row per attempt, review marker, or session. Fields follow standard double-quote escaping (embedded `"` is written as `""`); timestamps remain Unix epoch milliseconds.

```text
recordType,id,questionId,element,subelement,selectedAnswer,isCorrect,attemptedAt,mode,startedAt,finishedAt,score,totalQuestions
```

For `attempt`, `questionId`, `element`, `subelement`, `selectedAnswer`, `isCorrect`, and `attemptedAt` are populated. For `review`, `questionId`, `element`, and `attemptedAt` contain the question ID, element, and mark date. For `session`, `id`, `element`, `mode`, `startedAt`, `finishedAt`, `score`, and `totalQuestions` are populated. Unused columns are empty. The importer validates recognized record types, answer labels, element/question ID consistency, timestamps, and scores before the database replacement transaction.
