# ASHA Saathi — Voice-First Fieldwork Register for India's Frontline Health Workers

[![Live App](https://img.shields.io/badge/Live%20App-Render-0b7a6b?style=for-the-badge)](https://asha-saathi-saph.onrender.com)
[![Sarvam AI](https://img.shields.io/badge/Sarvam%20AI-8%20Live%20Products-1e3a8a?style=for-the-badge)](https://asha-saathi-saph.onrender.com/api/status)
[![Track](https://img.shields.io/badge/Hackathon-Beta%20Testers%20Track-b45309?style=for-the-badge)](#bulbul-v4-pro-beta-testers-evidence--voice-lab)
[![Stack](https://img.shields.io/badge/Stack-Java%2021%20%C2%B7%20Spring%20Boot%203%20%C2%B7%20React%20%C2%B7%20PostgreSQL%2016-334155?style=for-the-badge)](#architecture--safety-boundary)

> **"ASHA Saathi turns voice and a quick photo into verified health records — helping India's 10.29+ lakh ASHA workers spend less time copying paper registers and more time saving mothers and newborns."**

Built for the **Sarvam Year-End Hackathon 2026 (Beta Testers Track)**, **ASHA Saathi** is a production-deployed, zero-typing maternal and newborn health register backed by persistent **PostgreSQL 16**, **8 live Sarvam AI products**, and a **100% deterministic MoHFW clinical safety & Government of India UIP/HBNC scheduling engine**.

- **Live Deployment (Render):** https://asha-saathi-saph.onrender.com
- **Backend Health Check:** https://asha-saathi-saph.onrender.com/api/health
- **Live 8-Product Telemetry:** https://asha-saathi-saph.onrender.com/api/status
- **Live Due Schedule API:** https://asha-saathi-saph.onrender.com/api/due
- **Monthly NHM Claim API:** https://asha-saathi-saph.onrender.com/api/claims

---

## Why This Matters (Real Rural Field Problem)

Every day, over **10.29 lakh Accredited Social Health Activists (ASHAs)** walk door-to-door across rural India tracking antenatal checkups (ANC), newborn visits (HBNC), childhood immunizations (UIP), and high-risk danger signs. Yet their workflow is still trapped in heavy physical registers:

1. **Evening Re-Entry Burnout:** Workers spend hours rewriting field notes by hand in Hindi/regional scripts after long field visits.
2. **Missed Danger Signs & Delays:** Real-world code-mixed complaints (*"high fever aur peron me soojan hai"*, *"bachcha doodh nahi pi raha"*) sit buried in free text without immediate referral flags or 108/PHC handover summaries.
3. **Broken Mother–Newborn Continuity:** Registering a newborn often fails to transition the mother from `PREGNANT` → `POSTNATAL`, leaving stale ANC reminders and merged records.
4. **Lost Monthly NHM Incentives:** Unrecorded visits and uncalculated claim lines directly delay or reduce an ASHA worker's monthly payout.

**ASHA Saathi solves all four without ever letting an LLM make a clinical decision.**

---

## Architecture & Safety Boundary

```text
 ┌───────────────────────────────────────────────────────────────────────────┐
 │  MOBILE / DESKTOP PWA (React + Vite · Sunlight Outdoor Contrast Mode)     │
 │  [1] Voice Visit (10 Indian Langs)  [2] Live Camera / Upload MCP Card     │
 │  [3] Voice "Ask Your Register"      [4] Bulbul v4 Pro Beta Voice Lab      │
 └───────────────────────────────┬───────────────────────────────────────────┘
                                 │ REST + Multipart (Secrets stay on backend)
                                 ▼
 ┌───────────────────────────────────────────────────────────────────────────┐
 │  SPRING BOOT 3 / JAVA 21 BACKEND                                          │
 │                                                                           │
 │  AI Perception & Speech Layer (8 Live Sarvam AI Products)                 │
 │  ├── Saaras v4 (/speech-to-text, codemix + live DB keyterm boosting)      │
 │  ├── Dictate (/v2/dictate — clean field-note dictation without fillers)   │
 │  ├── Document AI (sarvam-vision-v1 — Live Camera & PDF MCP Card OCR)      │
 │  ├── Sarvam Prism (/v2/systemone — non-clinical intake & split guard)     │
 │  ├── Sarvam-105B (/v2/chat/completions — JSON vitals & family linking)    │
 │  ├── Token Factory (deepseekv4.1-flash-1214 — Script Coach & Model Arena) │
 │  ├── Mayura (/translate + /transliterate — 10 Indian langs + handover)    │
 │  └── Bulbul v4 Pro (/text-to-speech & /stream — native read-back + Lab)   │
 │                                                                           │
 │  ═════════════════ HARD DETERMINISTIC SAFETY BOUNDARY ═════════════════   │
 │  (No LLM output ever sets severity, danger flags, schedules, or claims)   │
 │                                                                           │
 │  Deterministic Clinical & Programme Core (Pure Java + JSON Rules)         │
 │  ├── RulesEngine + clinical-rules.json (MoHFW MCP Card / HBNC / NTEP)     │
 │  │   • Raw-text backup scan + clause-bounded negation                     │
 │  │   • Pulsing RED alert banner + 1-tap 108/PHC Referral Slip             │
 │  ├── ScheduleService + schedule.json (Govt of India MoHFW & UIP Norms)    │
 │  │   • UIP cutoffs: Hep B-0 ≤24h, OPV-0 ≤15d, BCG ≤1yr, 6w/10w/14w/9m/16m │
 │  │   • HBNC: Facility (6 visits) vs Home (7 visits) · Post-visit advance  │
 │  ├── VisitService (Mother/Newborn separation + PREGNANT → POSTNATAL)      │
 │  ├── QueryService (Zero-hallucination DB Q&A + Devanagari spoken reply)   │
 │  └── ClaimService + incentives.json (Verified + Indicative NHM ₹ Sheet)   │
 └───────────────────────────────┬───────────────────────────────────────────┘
                                 ▼
 ┌───────────────────────────────────────────────────────────────────────────┐
 │  PERSISTENT POSTGRESQL 16 (Zero seed/dummy rows — 100% real CRUD)         │
 │  Tables: beneficiaries | visits | audit_entries | beta_eval_runs          │
 └───────────────────────────────────────────────────────────────────────────┘
```

---

## 8 Live Sarvam AI Products Integrated End-to-End

Every Sarvam product is wired into a **real frontline workflow** (not a dummy demo tile) and independently verified via `/api/status`:

| # | Sarvam Product | Model & Endpoint | Frontline Workflow in ASHA Saathi | Key Engineering Safeguards |
|---|---|---|---|---|
| 1 | **Saaras v4** | `saaras:v4` (`POST /speech-to-text`, `codemix`) | Primary voice capture for visits & **Voice "Ask Your Register"** across 10 Indian languages + Hinglish. | Dynamically injects up to 50 live beneficiary & village names from PostgreSQL as keyterms; auto-stops at 28s inside the 30s REST cap. |
| 2 | **Dictate** | `dictate-v1-2026-11-05` (`POST /v2/dictate`) | Clean field-note dictation toggle on **Bolkar** for noisy rural environments. | Strips hesitations, fillers, and verbal restarts; displays both raw and cleaned transcript for worker transparency. |
| 3 | **Sarvam-105B** | `sarvam-105b` (`POST /v2/chat/completions`) | Context-aware JSON extractor mapping speech to vitals, symptoms, villages, and existing family rows. | Schema-validated allow-lists in `ExtractionService`; **Mother-ID Hijack Guard** detaches mother IDs during baby visits so newborn names are never overwritten. |
| 4 | **Bulbul v4 Pro (Beta)** | `bulbul:v4-pro` (`POST /text-to-speech` & `/stream`) | Calm native read-back on Confirm Card, spoken answers in Voice Q&A, plus the full **Beta Voice Lab**. | 12-tag pre-flight validator, 500-char sentence auto-chunker with PCM/WAV header stitching, 90s timeout, 3-speaker A/B/C compare, HTTP 422 entitlement diagnostics, and CSV/JSON/MD exports. |
| 5 | **Sarvam Prism** | `sarvam-prism` (`POST /v2/systemone`) | Strictly non-clinical **Intake Guard** scoring utterance intent (`visit_log`/`query`/`correction`) & completeness. | Flags mixed mother+baby utterances (`separationReviewFlag`) so the worker verifies separate records before saving. |
| 6 | **Token Factory** | `deepseekv4.1-flash-1214` / `qwen38-27b` (`POST /v2/chat/completions`) | **Expressive Script Coach** (rewrites plain notes into valid `<460`-char Bulbul Pro scripts) + **Model Arena**. | Side-by-side latency & JSON fidelity benchmark against Sarvam-105B inside Voice Lab. |
| 7 | **Mayura Translate** | `mayura:v1` (`POST /translate` + `POST /transliterate`) | Powers **10 Indian languages** (`hi-IN`, `mr-IN`, `bn-IN`, `ta-IN`, `te-IN`, `gu-IN`, `kn-IN`, `ml-IN`, `pa-IN`, `od-IN` + `en-IN`). | Translates visit read-backs, spoken register answers, and 1-tap ANM handover summaries; regional speaker mapping per language. |
| 8 | **Document AI** | `sarvam-vision-v1` (`POST /doc-ai/v1/job/extract`) | **Live Camera Viewfinder + Photo/PDF Upload** for scanning paper MCP cards & lab slips. | In-app `getUserMedia` viewfinder with framing guide, rear/front flip, native mobile camera fallback, preview thumbnail, async job polling, and Confirm Card pre-fill. |

---

## Core Clinical Safety & Government of India Programme Features

### 1. Deterministic MoHFW Clinical Danger Engine (v2 Rebuilt)
- **Zero LLM Clinical Decisions:** `RulesEngine` evaluates `clinical-rules.json` (MoHFW MCP Card, HBNC/HBYC Job Aid, NTEP TB, CBAC NCD) deterministically in Java.
- **Raw-Text Safety Net + Clause-Bounded Negation:** Even if an LLM drops a symptom from JSON, `VoiceParser.scanRawTextSymptoms()` catches real-world Hinglish/Hindi cues (`high fever`, `tez bukhar`, `peron me soojan`, `pairon mein sujan`, `pasli chalna`, `doodh nahi pi raha`) while bounding negation to the same clause (*"bukhar nahi hai, lekin peron me soojan hai"* cancels only fever, never swelling).
- **Emergency Referral UX:** Any RED flag triggers a high-contrast top **RED DANGER ALERT** banner with a **1-tap Copy 108 / PHC Referral Slip** (patient vitals, symptoms, and rule citations), auto-flags `highRisk = true` on the beneficiary, and offers instant symptom toggle chips that re-run rules live.

### 2. Official Govt of India UIP Immunization & HBNC Schedules
- **UIP Birth-Dose Cutoffs Strictly Enforced:**
  - `Hepatitis B-0`: eligible **≤ 24 hours** of birth
  - `OPV-0`: eligible **≤ 15 days** of birth
  - `BCG`: eligible **≤ 1 year** of birth
  - Followed by full **6-Week** (`OPV-1, Pentavalent-1, RVV-1, fIPV-1, PCV-1`), **10-Week**, **14-Week**, **9–12 Month**, and **16–24 Month** schedules.
- **HBNC Delivery-Place Norms:** Automatically schedules **6 visits** for facility deliveries (`Days 3, 7, 14, 21, 28, 42`) and **7 visits** for home deliveries (`Days 1, 3, 7, 14, 21, 28, 42`).
- **Post-Visit Smart Advancement:** Saving a visit immediately clears the covered milestone and advances cleanly to the next due date (never nagging with stale pre-registration overdue alerts).

### 3. Mother–Newborn Separate-Row Lifecycle (`PREGNANT` → `POSTNATAL`)
- Mothers and newborns/children are **always** stored as separate PostgreSQL rows linked via `motherId`.
- Registering a newborn automatically transitions a `PREGNANT` mother to `POSTNATAL` (stopping stale ANC reminders) and stores any mother-specific symptoms mentioned during the baby visit on the mother's profile (`motherSeparateNote`), never polluting the baby's record.

### 4. Voice-Enabled "Ask Your Register" (Zero Hallucinations)
- Tap **Bolkar Poochhiye** on the **Aaj** tab to ask any question in Hindi, Hinglish, English, or 10 Indian languages (*"Riya ke baby ka agla teeka kab hai?"*, *"Is mahine mera kitna hisaab bana?"*, *"Kitni high risk hain?"*).
- Pipeline: **Saaras v4 STT → deterministic PostgreSQL `QueryService` → Bulbul v4 Pro spoken answer (+ Mayura translation)**. Every answer includes the exact supporting record count from PostgreSQL.

### 5. Monthly NHM Claim Sheet (Verified + Indicative ₹ Totals)
- Computes monthly activity counts strictly from saved visits with **Verified national NHM rates** (`₹250` HBNC, `₹50` HBYC) and clearly labeled **indicative state-NHM reference rates** (`est.` — ANC, registration, referral, UIP immunization, HRP follow-up) plus 1-tap **ANM Claim Sheet CSV export**.

---

## Bulbul v4 Pro Beta Testers Evidence & Voice Lab

ASHA Saathi ships an embedded **Track 8 Voice Lab** (`/api/bulbul/*`) used to benchmark `bulbul:v4-pro` systematically on realistic Hindi frontline medical read-backs (490–491 chars, Indian names, BP/Hb/weight decimals, and expressive tags `<happy>`, `<confused>`, `[SIGH]`, `[LAUGH]`):

| Run | Speaker & Mode | Chars | Latency | Request ID | Human Rubric (P / C / N / Pa / T / S) | Key Beta Observation |
|---|---|---:|---:|---|---|---|
| **#2 (Take 1)** | `roopa_hi_companion` · `hi-IN` · REST | 490 | `6573 ms` | `20261227_dc42cc82-335c-410c-9f19-7a5e714b10f4` | `5 / 5 / 4 / 3 / 4 / 5` | Adjacent `[SIGH] <confused>` emitted a sigh, hallucinated a non-word syllable (*"नरस"*), then sighed again; mild `ब → प` devoicing on *"126 बटा 82"*. |
| **#3 (Take 2)** | `roopa_hi_companion` · `hi-IN` · REST | 491 | `6433 ms` | `20261227_c2309625-e7d6-44be-967b-b1bcd71c8b06` | `5 / 5 / 4 / 4 / 4 / 5` | Hallucinated syllable resolved & *"बटा"* clean, but `[SIGH]` bled mid-sentence after *"और"* inside `<confused>`; `ब → प` shifted to *"एचबी 11.4"* (*"एचपी"*). |

- **Strengths verified across takes:** Devanagari Indian names (*रामपुर*, *नेहा शर्मा*, *विवान*), numbers & decimals (*58 किलो*, *2.9 किलो*, *11.4*, *10 बजे*), warm natural delivery, and mid-sentence `[LAUGH]` inside `<happy>...</happy>`.
- Full methodology, test cases (`HI-01`–`HI-10`), and logged CSV rows live in [`docs/BULBUL_BETA_TEST_PLAN.md`](docs/BULBUL_BETA_TEST_PLAN.md) and [`docs/BULBUL_BETA_FEEDBACK.csv`](docs/BULBUL_BETA_FEEDBACK.csv).

---

## 60-Second Judge Walkthrough (Live App)

Open **https://asha-saathi-saph.onrender.com** and verify all core features in under a minute:

1. **Test Deterministic RED Alert + 108 Slip:** Go to **Bolkar**, speak or paste `"Rampur ki Riya Tiwari ko high fever aur peron me soojan hai"` → watch the pulsing **RED DANGER ALERT** (`MATERNAL_FEVER_SWELLING_RED`) and **Copy 108 / PHC Referral Slip** fire immediately → tap **Confirm & Refer to ANM / PHC**.
2. **Test Mother–Newborn Linking & Lifecycle Transition:** Register `"Rampur ki Neha Sharma ka 7va mahina hai, BP 126/82 aur vajan 58 kg"` → then record `"Rampur ki Neha Sharma ne 3 din pehle hospital mein bete Vivaan ko janm diya, bachche ka vajan 2.9 kg hai aur maa ko halka chakkar aa raha hai"` → check **Ghar**: Neha transitioned `PREGNANT` → `POSTNATAL`, Vivaan is a separate linked row, and Neha's dizziness note stayed on Neha's profile.
3. **Test Live Camera / Upload Document AI:** On **Bolkar**, tap **Take Photo** (opens live viewfinder with framing guide + flip) or **Upload Photo / PDF** to scan a paper MCP card via `sarvam-vision-v1`.
4. **Test UIP Norms & Voice "Ask Your Register":** Open **Aaj** → inspect the Govt of India UIP/HBNC norm badges → tap **Bolkar Poochhiye** and ask *"Is mahine mera kitna hisaab bana?"* or *"Kitni high risk hain?"* to hear Bulbul v4 Pro answer live from PostgreSQL.
5. **Test Beta Voice Lab & Claim Export:** Open **Voice Lab** (3-speaker A/B/C compare, Script Coach, Model Arena, CSV/MD exports) and **Hisaab** (Verified + Indicative NHM `₹` totals + CSV download).

---

## REST API Overview

| Group | Endpoints |
|---|---|
| **Health & Telemetry** | `GET /api/health`, `GET /api/status`, `GET /api/config`, `GET /api/audit` |
| **Voice, AI & OCR** | `POST /api/transcribe` (Saaras v4), `POST /api/dictate` (Dictate), `POST /api/doc-ai/extract` (Document AI), `POST /api/prism/route` (Prism), `POST /api/parse` (Rules + 105B), `POST /api/parse/correct`, `POST /api/preview` |
| **TTS & Translation** | `POST /api/speak`, `POST /api/translate`, `POST /api/transliterate` (Mayura) |
| **Beta Voice Lab & Arena** | `GET /api/bulbul/catalog`, `POST /api/bulbul/synthesize`, `POST /api/bulbul/validate-tags`, `POST /api/bulbul/compare`, `POST /api/bulbul/smoke-test`, `GET/POST/PUT/DELETE /api/bulbul/runs`, `GET /api/bulbul/export.{csv,md,json}`, `POST /api/token-factory/coach`, `POST /api/token-factory/arena` |
| **Register, Due & Claims** | `GET/POST/PUT/DELETE /api/beneficiaries`, `GET /api/beneficiaries/{id}/history`, `GET/POST/DELETE /api/visits`, `GET /api/handover/{visitId}`, `GET /api/due`, `POST /api/due/complete`, `GET /api/high-risk`, `POST /api/ask`, `GET /api/claims`, `GET /api/claims/export.csv` |

---

## Setup & Run Locally (Docker Compose + PostgreSQL 16)

```powershell
# 1. Create local env file and set your Sarvam Indus API key (NEVER commit .env)
Copy-Item .env.example .env
notepad .env   # Set SARVAM_API_KEY=your_key_here

# 2. Build & run PostgreSQL 16 + Spring Boot 3 (Java 21) + React/Vite
docker compose up --build
```

- **App UI:** `http://localhost:3001`
- **Backend Health:** `http://localhost:8081/api/health`
- **Persistent Volume:** `asha_pgdata` survives restarts (reset only with `docker compose down -v`).

### Deploy to Render (1-Click Blueprint)
Ships with `render.yaml`, multi-stage `Dockerfile`, and `start.sh` (auto-wires Render PostgreSQL credentials into Spring Boot):
1. In Render Dashboard, click **New + → Blueprint** and select this repository.
2. Add `SARVAM_API_KEY` under Render → **Environment** and deploy.
3. Confirm `/api/health` returns `"status": "up"` and `"database": "PostgreSQL (persistent)"`.

---

## Automated Verification & Test Suite

```powershell
# 1. Backend JUnit 5 Suite (18 tests covering zero-seed DB, Mother-ID hijack guard,
#    PREGNANT->POSTNATAL transition, high fever + peron me soojan RED alert,
#    clause-bounded negation, post-visit due suppression, UIP 24h/15d/1yr cutoffs,
#    indicative NHM claims, Devanagari & Voice Q&A, 10 Indian langs, Bulbul chunker & WAV stitching)
cd backend && mvn test && cd ..

# 2. Architecture & 8-Product Wiring Checks (13/13)
python scripts_test_sarvam.py

# 3. Beta Testers Track Verification Checks (14/14)
python scripts_test_track8.py

# 4. Optional Live Sarvam Cloud Smoke Test (uses SARVAM_API_KEY from .env)
python scripts_live_smoke_test.py
```

---

## Documentation
- [`docs/SARVAM_MODEL_DECISIONS.md`](docs/SARVAM_MODEL_DECISIONS.md) — Architectural rationale & endpoint version specs for all 8 Sarvam AI products.
- [`docs/BULBUL_BETA_TEST_PLAN.md`](docs/BULBUL_BETA_TEST_PLAN.md) — Bulbul v4 Pro beta methodology, API setup, rubric, and live evaluation evidence.
- [`docs/BULBUL_BETA_FEEDBACK.csv`](docs/BULBUL_BETA_FEEDBACK.csv) — Structured beta test run telemetry log.
