# Design documents

| File | What it covers |
|---|---|
| [TradePilot-Architecture-HLD.docx](TradePilot-Architecture-HLD.docx) | Architecture and high-level design: context, containers, modules, runtime flows, data, deployment, security, reliability, observability, evolution path |
| [TradePilot-Technical-Design.docx](TradePilot-Technical-Design.docx) | Low-level design: tech stack, repository layout, coding standards, each module's classes, API and SSE protocol, frontend, database, configuration, testing, CI/CD |

Open the `.docx` files in Word, LibreOffice or Google Docs. Read the HLD first.

## How these files are made

The Word files are **generated**; do not edit them directly, or the next build overwrites the change.

```
docs/design/
├── src/*.md              text of each document (edit these)
├── diagrams/*.mmd        diagram sources (Mermaid) -> *.png next to them
├── tools/build-docs.sh   renders diagrams, then builds both .docx with pandoc
├── tools/reference.docx  Word styles (fonts, colours, table look, A4 page)
└── *.docx                the generated documents (committed)
```

Rebuild after any change:

```bash
docs/design/tools/build-docs.sh                   # diagrams + documents
SKIP_DIAGRAMS=1 docs/design/tools/build-docs.sh   # text-only change
```

Needs [pandoc](https://pandoc.org/installing.html) 3.x and Node 18+ (Mermaid CLI runs through `npx`). Both are free and open
source. If the Mermaid CLI cannot find Chrome, set `PUPPETEER_EXECUTABLE_PATH` to a local Chrome or Chromium.
To change the Word styles, edit and run `tools/make_reference_docx.py` (Python 3).

## Why this setup (instead of writing the .docx by hand)

| Option | Good | Bad |
|---|---|---|
| Hand-edited .docx with pasted diagram images | Familiar | Binary file: pull requests show no diff; diagrams drift from the code because nobody can regenerate them |
| Markdown only | Diffable, renders on GitHub | Not a Word document; Naveen asked for Word |
| **Markdown + Mermaid sources, generated .docx (chosen)** | Text and diagrams are reviewed as normal diffs in the same pull request as the code; Word file always matches; free tools | Needs pandoc and Node to rebuild |

Mermaid was chosen over PlantUML because GitHub renders `.mmd`/Mermaid natively, it needs no Java or Graphviz install, and it
covers every diagram type used here (flowchart, sequence, class, state, ER).

## Diagrams

| Source | Shows | Used in |
|---|---|---|
| `01-system-context.mmd` | C4 level 1: users and external systems | HLD |
| `02-containers.mmd` | C4 level 2: web app, backend, Postgres, Redis, externals | HLD |
| `03-backend-modules.mmd` | Gradle modules and allowed dependencies | HLD |
| `04-deployment.mmd` | Local, CI and planned AWS environments | HLD |
| `05-live-price-sequence.mmd` | Delta WebSocket -> Redis -> SSE -> browser | HLD |
| `06-candle-close-sequence.mmd` | Candle-close detection and backfill | HLD |
| `07-signal-pipeline.mmd` | Planned analysis -> signal -> risk -> order pipeline | HLD |
| `08-exchange-ports.mmd` | Ports in `common` and the Delta adapter classes | Technical Design |
| `09-websocket-states.mmd` | `StreamState` lifecycle of the WebSocket stream | Technical Design |
| `10-data-model.mmd` | Built tables and planned tables | HLD |
| `11-frontend.mmd` | React components, hooks and data flow | Technical Design |

ADRs (`docs/adr/`) and learning notes (`docs/learning/`) stay Markdown: they are short, read on GitHub and change often.
