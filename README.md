# ASHA Saathi — Voice-First Fieldwork Register (Day 1 Core)

> "ASHA Saathi turns voice into action, helping India's frontline health workers spend less time on paperwork and more time caring for people."

Built for the **Sarvam Year-End Hackathon 2026 (Beta Testers Track)**. ASHA Saathi starts with a clean, persistent **PostgreSQL** database (zero sample/seed data) and wires **three live Sarvam AI products** into a mobile-first fieldwork workflow:

- **Live deployment:** https://asha-saathi-saph.onrender.com
- **Health endpoint:** https://asha-saathi-saph.onrender.com/api/health
- **Status endpoint:** https://asha-saathi-saph.onrender.com/api/status

## Sarvam AI Stack (Active in Code)

| Layer | Model / API | Purpose |
|---|---|---|
| **Speech-to-Text** | **Saaras** (`saaras:v4`, `POST /speech-to-text`, `codemix`) | Primary mobile mic capture (`MediaRecorder`), dynamically boosted with registered beneficiary & village names from PostgreSQL (up to 50 keyterms). |
| **Structured Extraction** | **Sarvam 105B** (`sarvam-105b`, `POST /v2/chat/completions`) | Extracts JSON visit fields against the live roster, resolves existing people, registers new beneficiaries, and links newborns/children to their mother (`motherId`). Never makes clinical decisions. |
| **Expressive TTS** | **Sarvam's latest TTS model** (`POST /text-to-speech` & `/text-to-speech/stream`, configured via `SARVAM_TTS_MODEL`) | Calm, native-Devanagari read-back for worker confirmation with 500-char sentence chunking, WAV stitching, 12-tag pre-flight validation, and 90s timeout. |

## Core Safety & Data Invariants

- **AI extracts; deterministic Java rules decide.** Clinical RED/AMBER flags come strictly from `RulesEngine` (`clinical-rules.json`).
- **Mother & newborn separation:** Mothers (`PREGNANT` / `POSTNATAL`) and newborns/children (`NEWBORN` / `CHILD`) are separate rows linked via `motherId`. Registering a newborn automatically transitions a `PREGNANT` mother to `POSTNATAL`, stopping stale ANC alerts.
- **Zero hidden writes:** Workers review every extracted field (with `extracted` / `Sarvam-105B` / `corrected` / `manual` provenance badges) and confirm before saving.
- **No secrets in repo:** `SARVAM_API_KEY` stays strictly in backend environment variables (`.env` locally or Render dashboard).

## Run Locally (Docker Compose)

```powershell
Copy-Item .env.example .env
notepad .env   # Add SARVAM_API_KEY=... locally (never commit .env)
docker compose up --build
```

- Frontend UI: `http://localhost:3001`
- Backend health: `http://localhost:8081/api/health`
- Persistent DB volume: `asha_pgdata` (survives restarts; removed only by `docker compose down -v`).

## Deploy on Render (Blueprint)

This repo includes a single-container `Dockerfile` (React/Vite + Spring Boot 3 + JRE 21) and `render.yaml` Blueprint wiring managed PostgreSQL (`asha-saathi-db`) to the web service (`asha-saathi`). Set `SARVAM_API_KEY` in the Render Environment dashboard.

## Key API Endpoints

- `GET /api/health`, `/api/status`, `/api/config`
- `POST /api/transcribe` (multipart `audio`, Saaras v4 + dynamic DB keyterms)
- `POST /api/parse`, `/api/parse/correct`, `/api/preview`
- `GET / POST /api/visits`, `DELETE /api/visits/{id}`
- `GET / POST /api/beneficiaries`, `PUT / DELETE /api/beneficiaries/{id}`, `GET /api/beneficiaries/{id}/history`
- `POST /api/speak` (Sarvam TTS with `request_id`, warnings, latency)
- `GET /api/due`, `POST /api/due/complete`, `GET /api/high-risk`, `GET /api/handover/{visitId}`
- `GET /api/claims`, `GET /api/claims/export.csv`, `POST /api/ask`, `GET /api/audit`

## Verify Static Architecture Checks

```bash
python scripts_test_sarvam.py
```

## Roadmap (Days 2–5)

- **Day 2:** Dedicated Voice Lab (side-by-side speaker compare, 12-tag composer, structured feedback export)
- **Day 3:** Expansion to 10 Indian languages + translation & dictation workflows
- **Day 4:** Automated JUnit 5 suite, edge-case hardening, and documented beta evaluation feedback
- **Day 5:** Final polish, demo video, and full submission
