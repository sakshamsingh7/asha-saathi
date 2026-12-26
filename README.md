# ASHA Saathi — Voice-First Fieldwork Register (Final Complete Build)

> "ASHA Saathi turns voice into action, helping India's frontline health workers spend less time on paperwork and more time caring for people."

Built for the **Sarvam Year-End Hackathon 2026 (Beta Testers Track)** to support India's **10.29+ lakh ASHA frontline workers** with zero-typing voice capture, deterministic clinical danger-sign checks, persistent **PostgreSQL** family linking (`PREGNANT` → `POSTNATAL` + separate `NEWBORN`/`CHILD` rows), **10 Indian languages + English**, and a full **Voice Lab** for systematic TTS beta testing.

- **Live Deployment (Render):** https://asha-saathi-saph.onrender.com
- **Health Endpoint:** https://asha-saathi-saph.onrender.com/api/health
- **Status Endpoint:** https://asha-saathi-saph.onrender.com/api/status

---

## 8 Sarvam AI Products Integrated End-to-End

| # | Sarvam Product | Model / API Endpoint | Real Workflow in ASHA Saathi |
|---|---|---|---|
| 1 | **Saaras** | `saaras:v4` (`POST /speech-to-text`, `codemix`) | Primary mobile mic capture dynamically boosted with live registered beneficiary & village names from PostgreSQL (up to 50 keyterms). |
| 2 | **Sarvam 105B** | `sarvam-105b` (`POST /v2/chat/completions`) | Context-aware JSON visit extractor that matches existing families, registers new people, and enforces mother/newborn separation. Never makes clinical decisions. |
| 3 | **Bulbul (Beta)** | `bulbul:v4-pro` (`POST /text-to-speech` & `/stream`) | Native read-back + dedicated **Voice Lab** (12 expressive tags, pre-flight tag guard, 500-char auto-chunking with WAV stitching, 90s timeout, parallel 3-speaker A/B/C compare, 10-case ASHA test suite, persisted ratings, CSV/JSON/MD exports). |
| 4 | **Sarvam Prism** | `sarvam-prism` (`POST /v2/systemone`) | Strictly non-clinical **Intake Guard** returning calibrated probabilities for `visit_log` / `query` / `correction`, completeness score, and flagging mixed mother+baby utterances for review. |
| 5 | **Token Factory** | `deepseekv4.1-flash-1214` / `qwen38-27b` (`POST /v2/chat/completions`) | **Expressive Script Coach** (rewrites plain notes into valid <460-char TTS scripts) + **Model Arena** benchmarking extraction latency & JSON side-by-side against Sarvam-105B. |
| 6 | **Mayura / Translate** | `mayura:v1` (`POST /translate` + `POST /transliterate`) | Powers **10 Indian languages** (`hi-IN`, `mr-IN`, `bn-IN`, `ta-IN`, `te-IN`, `gu-IN`, `kn-IN`, `ml-IN`, `pa-IN`, `od-IN` + `en-IN`) for visit read-backs and 1-tap ANM handover translation. |
| 7 | **Dictate** | `dictate-v1-2026-11-05` (`POST /v2/dictate`) | **Clean Field-Note Dictation** toggle alongside Saaras v4 — strips fillers & self-corrections and returns both raw transcript and cleaned text. |
| 8 | **Document AI** | `sarvam-vision-v1` (`POST /doc-ai/v1/job/extract`) | **Scan Paper MCP Card / Lab Slip** upload → async OCR extraction with confidence annotations pre-filled into the Confirm Card for worker verification. |

---

## Core Safety & Persistence Guarantees

- **Zero sample/seed data:** Starts completely clean on persistent **PostgreSQL** (`beneficiaries`, `visits`, `audit_entries`, `beta_eval_runs`) with full CRUD.
- **AI extracts; deterministic Java rules decide:** Clinical RED/AMBER danger flags come exclusively from `RulesEngine` (`clinical-rules.json`).
- **Mother & Newborn separation:** Mothers and newborns/children are stored as separate rows linked via `motherId`. Registering a newborn transitions a `PREGNANT` mother to `POSTNATAL`, preventing stale ANC overdue alerts.
- **Worker-in-the-loop confirmation:** Every voice or Document AI draft opens on the editable Confirm Card with field provenance badges (`extracted`, `Sarvam-105B`, `corrected`, `manual`) before writing to the database.
- **Secrets stay on backend:** `SARVAM_API_KEY` is never committed or exposed in frontend bundles.

---

## Setup & Run Locally (Docker Compose + PostgreSQL 16)

```powershell
# 1. Create local env file and add your Sarvam key
Copy-Item .env.example .env
notepad .env   # Set SARVAM_API_KEY=your_key_here

# 2. Build & start PostgreSQL 16 + Spring Boot 3 (Java 21) + React/Vite
docker compose up --build
```

- **App UI:** `http://localhost:3001`
- **Backend Health:** `http://localhost:8081/api/health`
- **Persistent Volume:** `asha_pgdata` survives restarts (reset only with `docker compose down -v`).

## Deploy to Render (1-Click Blueprint)

This repository ships with `render.yaml`, multi-stage `Dockerfile`, and `start.sh` (which auto-wires Render's PostgreSQL credentials into Spring Boot):

1. In Render Dashboard, click **New + → Blueprint** and select this repo.
2. Add `SARVAM_API_KEY` in Render → **Environment** and deploy.
3. Verify `/api/health` returns `"status": "up"` and `"database": "PostgreSQL (persistent)"`.

## Verification & Automated Tests

```powershell
# Architecture & Track 8 verification checks
python scripts_test_sarvam.py
python scripts_test_track8.py

# Live Sarvam cloud smoke test (requires SARVAM_API_KEY in .env)
python scripts_live_smoke_test.py

# Backend JUnit 5 test suite (8 tests: zero-seed DB, Mother-ID hijack guard, POSTNATAL lifecycle,
# Devanagari QueryService, 10 Indian languages, Bulbul chunker & WAV stitching)
cd backend && mvn test
```
