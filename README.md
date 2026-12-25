# ASHA Saathi v5 — Production PostgreSQL + Sarvam AI (Track 8: Bulbul v4 Pro)

> “ASHA Saathi turns voice into action, helping India's frontline health workers spend less time on paperwork and more time caring for people.”

**Zero sample or demo data.** ASHA Saathi v5 runs on a real, persistent **PostgreSQL 16** Docker database (`asha_pgdata` volume) with indexed relational tables (`beneficiaries`, `visits`, `audit_entries`, `beta_eval_runs`) and full CRUD. Every spoken visit registers real beneficiaries, automatically links newborns and children to their mothers (`motherId`), transitions mothers cleanly from `PREGNANT` → `POSTNATAL` on delivery, and preserves every visit and Bulbul v4 Pro evaluation across restarts.

---

## Core Architecture (3 Real Sarvam Models + PostgreSQL 16)

1. **Saaras v4 (`saaras:v4`)** — Primary mobile mic capture (`MediaRecorder` → `POST /api/transcribe`, `codemix` mode), dynamically boosted with your live registered beneficiary & village names from PostgreSQL (up to 50 keyterms).
2. **Sarvam-105B (`sarvam-105b`)** — Context-aware structured JSON extractor (`POST /v2/chat/completions`, `max_tokens: 2048`) that sees the live registered roster, prevents duplicate people, extracts demographics (`village`, `age`, `gender`, `deliveryPlace`), and links newborns/children to mothers without ever allowing a baby visit to overwrite or hijack a registered mother's row.
3. **Deterministic Java Rules (`RulesEngine` + `VisitService`)** — Evaluates all clinical danger signs (never LLM-generated), enforces hard Mother/Newborn separation invariants, transitions `PREGNANT` → `POSTNATAL` on newborn delivery (stopping stale ANC alerts), powers Devanagari-aware natural-language queries (`QueryService`), and requires worker confirmation before persisting.
4. **Bulbul v4 Pro (`bulbul:v4-pro`)** — Native Devanagari Hindi visit read-back + dedicated **Bulbul v4 Pro Voice Lab** (12 expressive tags, pre-flight tag guard, 500-char auto-chunking with WAV stitching, REST + HTTP Streaming, 90s timeout, parallel 3-speaker A/B/C compare, 10-case ASHA test suite, persisted human ratings, and CSV/JSON/Markdown exports).

---

## Quick Start (Persistent PostgreSQL + Backend + Frontend)

```powershell
Copy-Item .env.example .env
notepad .env   # Add SARVAM_API_KEY=your_key_here (NEVER commit .env)

docker compose down
docker compose up --build
```

- **Frontend (mobile-first UI):** `http://localhost:3001`
- **Backend health & DB status:** `http://localhost:8081/api/health`
- **PostgreSQL 16 data volume:** `asha_pgdata` (survives `docker compose down` / restarts; only removed if you run `docker compose down -v`).

### Verify Live Sarvam Access & Unit Tests

```powershell
# Live API check (Bulbul Pro REST + Stream + Sarvam-105B)
python scripts_live_smoke_test.py

# Static architecture & Track 8 verification
python scripts_test_sarvam.py
python scripts_test_track8.py

# Backend JUnit 5 tests (Mother-ID hijack fix, POSTNATAL transition, zero-seed DB, Devanagari queries, Bulbul chunker)
cd backend && mvn test
```
