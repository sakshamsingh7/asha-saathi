# ASHA Saathi — Voice-First Fieldwork Register for India's Frontline Health Workers

[![Live App](https://img.shields.io/badge/Live%20App-Render%20(No%20Login)-0b7a6b?style=for-the-badge)](https://asha-saathi-saph.onrender.com)
[![Sarvam AI](https://img.shields.io/badge/Sarvam%20AI-8%20Live%20Products-1e3a8a?style=for-the-badge)](https://asha-saathi-saph.onrender.com/api/status)
[![Track](https://img.shields.io/badge/Hackathon-Beta%20Testers%20Track-b45309?style=for-the-badge)](#bulbul-v4-pro-beta-testers-evidence--voice-lab)
[![Tests](https://img.shields.io/badge/Tests-18%20JUnit%205%20%C2%B7%2027%20Checks-15803d?style=for-the-badge)](#automated-verification--test-suite)
[![Stack](https://img.shields.io/badge/Stack-Java%2021%20%C2%B7%20Spring%20Boot%203.3%20%C2%B7%20React%2018%20%C2%B7%20PostgreSQL%2016-334155?style=for-the-badge)](#architecture--safety-boundary)

> **ASHA Saathi is a zero-typing fieldwork register for India's 10.29+ lakh ASHA workers — Sarvam AI listens, extracts, scans, and speaks in Indian languages, while 38 deterministic MoHFW clinical rules and PostgreSQL 16 own patient safety, immunization schedules, and monthly ₹ claims.**

Built for the **Sarvam Year-End Hackathon 2026 (Beta Testers Track)**, **ASHA Saathi** is a live, production-deployed maternal and newborn health system of record (not a generic health chatbot). It starts with zero dummy/seed rows, requires no login to test, and puts a hard engineering boundary between generative perception and deterministic clinical/programme state.

### Quick Links
- **Live App (No Login Required):** https://asha-saathi-saph.onrender.com
- **Backend Health Check:** https://asha-saathi-saph.onrender.com/api/health
- **Live 8-Product Sarvam Telemetry:** https://asha-saathi-saph.onrender.com/api/status
- **Live UIP & HBNC Due API:** https://asha-saathi-saph.onrender.com/api/due
- **Monthly NHM Claim API:** https://asha-saathi-saph.onrender.com/api/claims
- **Repository:** https://github.com/sakshamsingh7/asha-saathi

---

## What It Does & Why It Matters

Every day, over **10.29 lakh Accredited Social Health Activists (ASHAs)** conduct door-to-door antenatal (ANC), newborn (HBNC), young child (HBYC), immunization (UIP), TB, and NCD visits across rural India while juggling heavy paper registers:

1. **Evening Re-Entry Burnout:** Workers spend hours manually rewriting field notes in Hindi/regional scripts after long field days.
2. **Missed Danger Signs:** Real-world code-mixed complaints (*"high fever aur peron me soojan hai"*, *"pet me tez dard"*, *"seene me dard"*, *"bachcha doodh nahi pi raha"*) stay buried in unstructured notes without instant referral alerts or 108/PHC slips.
3. **Broken Mother–Newborn Continuity:** Logging a birth often leaves the mother stuck as `PREGNANT` (triggering stale ANC reminders) or overwrites the baby's name with the mother's profile.
4. **Lost & Double-Counted Monthly Incentives:** Manual tallying delays NHM payouts, and exporting a sheet without locking claimed visits creates reconciliation errors with ANMs.

**ASHA Saathi solves all four end-to-end while keeping human confirmation and deterministic rules strictly in control.**

---

## Architecture & Safety Boundary

```text
 ┌──────────────────────────────────────────────────────────────────────────────┐
 │  MOBILE / DESKTOP PWA (React 18 + Vite 5 · Outdoor Sunlight Contrast Mode)  │
 │  • Bolkar: Boot-Shuffled 10 High-Risk Guide · Voice Orb (10 Indian Langs)   │
 │            Live Camera Viewfinder & Photo/PDF MCP Card Scan (Document AI)   │
 │  • Aaj & Ghar: UIP/HBNC Due Norms · Voice "Ask Your Register"               │
 │  • Hisaab: Monthly NHM Sheet · Export & Reset · Shared Batch History        │
 │  • Voice Lab: Bulbul v4 Pro Studio · 3-Speaker A/B/C · Script Coach · Arena │
 └───────────────────────────────────┬──────────────────────────────────────────┘
                                     │ REST + Multipart (API keys stay server-side)
                                     ▼
 ┌──────────────────────────────────────────────────────────────────────────────┐
 │  SPRING BOOT 3.3 / JAVA 21 BACKEND (45 REST Endpoints)                       │
 │                                                                              │
 │  AI Perception & Speech Layer (8 Live Sarvam AI Products)                    │
 │  ├── Saaras v4 (/speech-to-text, codemix + live DB beneficiary keyterms)     │
 │  ├── Dictate (/v2/dictate — filler-free field dictation in noisy settings)   │
 │  ├── Document AI (sarvam-vision-v1 — Live Camera & PDF MCP Card OCR)         │
 │  ├── Sarvam Prism (/v2/systemone — non-clinical intake & split-record guard) │
 │  ├── Sarvam-105B (/v2/chat/completions — vitals, symptoms & otherComplaint)  │
 │  ├── Token Factory (deepseekv4.1-flash-1214 — Script Coach & Model Arena)    │
 │  ├── Mayura (/translate + /transliterate — 10 Indian langs + handover)       │
 │  └── Bulbul v4 Pro (/text-to-speech & /stream — native read-back + Lab)      │
 │                                                                              │
 │  ═══════════════════ HARD DETERMINISTIC SAFETY BOUNDARY ═══════════════════  │
 │  (No LLM output ever sets severity, danger flags, schedules, or ₹ totals)    │
 │                                                                              │
 │  Deterministic Clinical & Programme Core (Pure Java + JSON Rules)            │
 │  ├── RulesEngine + clinical-rules.json (38 MoHFW/HBNC/NTEP/CBAC rules)       │
 │  │   • 3-Tier Safety Funnel: 38 rules -> free-text notes -> Tier-3 AMBER     │
 │  │   • Raw-text backup scan + clause-bounded negation + safe extractTempF()  │
 │  ├── ScheduleService + schedule.json (Govt of India MoHFW & UIP Norms)       │
 │  │   • UIP cutoffs: Hep B-0 ≤24h, OPV-0 ≤15d, BCG ≤1yr, 6w/10w/14w/9m/16m    │
 │  │   • HBNC: Facility (6 visits) vs Home (7 visits) · Post-visit advance     │
 │  ├── VisitService (Mother/Newborn separation + PREGNANT → POSTNATAL)         │
 │  ├── QueryService (Zero-hallucination DB Q&A + Devanagari spoken answers)    │
 │  └── ClaimService + incentives.json (Export-and-Reset + Batch History)       │
 └───────────────────────────────────┬──────────────────────────────────────────┘
                                     │ JPA / Hibernate
                                     ▼
 ┌──────────────────────────────────────────────────────────────────────────────┐
 │  PERSISTENT POSTGRESQL 16 (Zero seed/dummy rows — H2 fallback for local dev) │
 │  Tables: beneficiaries | visits | claim_exports | audit_entries |            │
 │          beta_eval_runs                                                      │
 └──────────────────────────────────────────────────────────────────────────────┘
```

---

## 8 Sarvam AI Products Integrated End-to-End

Every Sarvam product is wired into a real frontline workflow (no mock cards) and live-verified at `GET /api/status`:

| # | Sarvam Product | Model & Endpoint | Frontline Workflow in ASHA Saathi | Key Engineering Safeguards |
|---|---|---|---|---|
| 1 | **Saaras v4** | `saaras:v4` (`POST /speech-to-text`, `codemix`) | Primary voice capture for visits & **Voice "Ask Your Register"** across 10 Indian languages + Hinglish. | Injects up to 50 live beneficiary & village names from PostgreSQL as dynamic keyterms; auto-stops at 28s inside the 30s REST cap. |
| 2 | **Dictate** | `dictate-v1-2026-11-05` (`POST /v2/dictate`) | Clean field-note dictation toggle on **Bolkar** for noisy rural environments. | Strips hesitations, fillers, and verbal restarts while surfacing raw vs. cleaned transcript for transparency. |
| 3 | **Sarvam-105B** | `sarvam-105b` (`POST /v2/chat/completions`) | Structured JSON extractor mapping natural speech to vitals, symptoms, villages, family links, and `otherComplaint`. | Allow-listed schema validation in `ExtractionService`; **Mother-ID Hijack Guard** detaches mother IDs during baby visits so newborn names are never overwritten; fills blanks only without overwriting deterministic parser values. |
| 4 | **Bulbul v4 Pro (Beta)** | `bulbul:v4-pro` (`POST /text-to-speech` & `/stream`) | Calm Hindi/regional read-back on Confirm Card, spoken answers in Voice Q&A, plus the embedded **Beta Voice Lab**. | 12-tag pre-flight validator, 500-char sentence auto-chunker with PCM/WAV header stitching, 90s timeout, 3-speaker A/B/C compare, HTTP 422 diagnostics, and CSV/JSON/MD exports. |
| 5 | **Sarvam Prism** | `sarvam-prism` (`POST /v2/systemone`) | Non-clinical **Intake Guard** classifying intent (`visit_log`/`query`/`correction`) & completeness. | Flags mixed mother+baby utterances (`separationReviewFlag`) so the worker confirms separate rows before saving. |
| 6 | **Token Factory** | `deepseekv4.1-flash-1214` / `qwen38-27b` (`POST /v2/chat/completions`) | **Expressive Script Coach** (rewrites plain notes into valid `<460`-char Bulbul Pro scripts) + **Model Arena**. | Side-by-side latency & JSON fidelity benchmark against Sarvam-105B inside Voice Lab. |
| 7 | **Mayura Translate** | `mayura:v1` (`POST /translate` + `POST /transliterate`) | Multilingual UI & voice support across **10 Indian languages** (`hi-IN`, `mr-IN`, `bn-IN`, `ta-IN`, `te-IN`, `gu-IN`, `kn-IN`, `ml-IN`, `pa-IN`, `od-IN` + `en-IN`). | Translates visit read-backs, spoken register Q&A, and 1-tap ANM handover summaries with per-language regional speaker routing. |
| 8 | **Document AI** | `sarvam-vision-v1` (`POST /doc-ai/v1/job/extract`) | **Live Camera Viewfinder + Photo/PDF Upload** on **Bolkar** for scanning paper MCP cards & lab slips. | In-app `getUserMedia` viewfinder with framing guide, front/rear camera flip, deterministic `cameraOpen` stream attachment, native camera fallback, async job polling, and Confirm Card pre-fill. |

---

## Core Clinical Safety & Frontline Features

### 1. 3-Tier Clinical Safety Funnel (38 Deterministic Rules + 28 Symptom Codes)
- **Tier 1 — Deterministic MoHFW / Emergency Rules (`clinical-rules.json`):** Pure-Java `RulesEngine` evaluates vitals and symptoms across MoHFW MCP Card, HBNC/HBYC, NTEP TB, CBAC NCD, and emergency triage — including severe BP (`≥160/110`, `≥140/90`), `high fever + peron me soojan`, vaginal bleeding, eclampsia/fits, **`pet me dard` / severe abdominal pain (`RED`)**, **`seene me dard` / acute chest pain (`RED`)**, **`sir me dard` (`AMBER`)**, **`lagatar ulti` / persistent vomiting (`AMBER`)**, newborn sepsis, fast breathing, jaundice, hypothermia, VLBW (`<2.0 kg`), TB haemoptysis, and high blood sugar (`≥200 mg/dL`).
- **Tier 2 — Open-Ended Complaint Capture:** Any complaint outside the standard checklists (e.g., back pain, acidity, rash, ear pain) is captured via `Sarvam-105B` (`otherComplaint`) into structured visit notes alongside the verbatim `rawText` transcript.
- **Tier 3 — Unmapped Urgency Guardrail (`UNMAPPED_URGENT_COMPLAINT_AMBER`):** General severe-distress cues (*"tabiyat bahut kharab"*, *"bahut tez dard"*, *"kamar me tez dard"*, *"emergency"*) automatically flag **AMBER — ANM Review Recommended** instead of silently marking a visit normal.
- **Hardened Field Parser (`VoiceParser.java`):**
  - Raw-text backup symptom scan ensures danger signs are never lost even if an LLM omits them, with **clause-bounded negation** (*"bukhar nahi hai, lekin peron me soojan hai"* cancels only fever, never swelling).
  - Safe physiological `extractTempF()` (`34.0–43.0 °C` → `°F` or `93.0–109.0 °F`) strips adjacent BP/weight/Hb/sugar numbers so `"bukhar hai, BP 152/96"` or `"bukhar aur vajan 58 kg"` never corrupts temperature.
  - Multi-digit `extractWeightKg()` preserves `58 kg`, `62.5 kilo`, `104 kgs`, and `2800 gram` (`2.8 kg`), and blocks single-word false-positive traps (`"pila diya"`, `"nabhi saaf hai"`, `"thanda paani"`, `"saans normal"`).
- **Emergency Referral UX:** Any **RED** flag displays a pulsing top **RED DANGER ALERT** with a **1-tap Copy 108 / PHC Referral Slip**, marks `highRisk = true`, and exposes live symptom toggle chips on the Confirm Card.

### 2. Zero-Friction Onboarding on **Bolkar** (Boot-Shuffled High-Risk Guide)
- A dedicated **Try saying (High-Risk Demo X/10)** starter card sits directly above the voice orb on the **Bolkar** tab.
- Uses a **Fisher-Yates shuffle** on every page boot, advances on every visit to **Bolkar** and every 9s (pausing on hover/focus), and provides **Shuffle**, **Copy**, and 1-tap **Try this** to trigger a live **RED** alert and Hindi voice read-back immediately — covering maternal fever+swelling, severe BP+headache, abdominal pain, chest pain, bleeding, severe anaemia, eclampsia, newborn sepsis, fast breathing+jaundice, and high sugar.

### 3. Official Govt of India UIP Immunization & HBNC Schedules
- **UIP Birth-Dose Age Cutoffs:** `Hepatitis B-0` (`≤24h`), `OPV-0` (`≤15 days`), `BCG` (`≤1 year`), followed by full **6w / 10w / 14w / 9–12m / 16–24m** schedules.
- **HBNC Delivery-Place Norms:** **6 visits** for facility deliveries (`Days 3, 7, 14, 21, 28, 42`) and **7 visits** for home deliveries (`Days 1, 3, 7, 14, 21, 28, 42`).
- **Post-Visit Smart Advancement:** Saving a visit immediately clears the covered milestone and schedules the next due date cleanly.

### 4. Mother–Newborn Separate-Row Lifecycle (`PREGNANT` → `POSTNATAL`)
- Mothers and newborns/children are always stored as separate PostgreSQL rows linked via `motherId`.
- Registering a newborn transitions a `PREGNANT` mother to `POSTNATAL` (stopping stale ANC reminders) and routes any mother-specific symptoms mentioned during the baby visit to `motherSeparateNote` on the mother's profile.

### 5. Monthly NHM Claim Sheet (`Hisaab`) with Export-and-Reset & Batch History
- Calculates monthly activity counts strictly from unexported PostgreSQL visits with **Verified national NHM rates** (`₹250` HBNC, `₹50` HBYC) and clearly labeled **indicative state-NHM reference rates** (`est.`).
- Clicking **Download ANM Claim Sheet (CSV) & Reset** (`POST /api/claims/export`) downloads the batch CSV, locks exported visits in PostgreSQL (`claimExportId`, `claimExportedAt`), persists an immutable `ClaimExport` batch (`EXP-YYYY-MM-01`) in `claim_exports`, and immediately resets the active pending sheet to **`0 pending / ₹0`**.
- Displays all submitted batches under **Exported & Shared Records** with timestamps, visit counts, rupee totals, and **Re-download CSV** (`GET /api/claims/exports/{id}.csv`). `Bolkar Poochhiye` voice Q&A reports both pending and already-exported totals.

---

## Bulbul v4 Pro Beta Testers Evidence & Voice Lab

ASHA Saathi includes an embedded **Track 8 Voice Lab** (`/api/bulbul/*`) and completed **7 systematic audio evaluations (`1a`–`3c`)** across **3 Indian languages (`hi-IN`, `mr-IN`, `ta-IN`) + Hinglish and 5 voices** (`22050 Hz`, mono, 16-bit PCM WAV), submitted with a public audio bundle to the Sarvam Beta Feedback program:

| File / Run | Lang & Voice | Duration | Peak / Clipped | Key Reproducible Finding |
|---|---|---:|---:|---|
| **1a** | `mr-IN` · `mrunal_mr_narration` | `19.92 s` | `0.0 dBFS` (1) | **Cross-lingual number leak:** Marathi prose clean, but ASCII numbers (`126 छेद 82`, `11.4`, `2.9`) switched mid-sentence into **Hindi** words (*"ग्यारह पॉइंट चार"*, *"दो पॉइंट नौ"*). |
| **1b** | `ta-IN` · `gokul_ta_narration` | `15.12 s` | `-0.5 dBFS` (0) | **Cross-lingual number leak:** Cleanest waveform & Tamil prose, same Hindi numeral leak on `126/82` (*"एक्सो छब्बीस बाय बयासी"*) and `2.9` (*"दो पॉइंट नौ"*). |
| **2a** | `hi-IN` Hinglish · `simran_hi_news` | `38.26 s` | `0.0 dBFS` (1) | **Clinical acronym normalizer errors:** `ANC` → *"एनसी"* (dropped *"A"* twice), `SNCU` → *"एस एम सी यू"* (`N→M`), `mmHg` → *"एम एम एन एच"*, `/` → *"बाय"*, `schedule` → *"स्केड्यूल"*. |
| **2b** | `hi-IN` Hinglish · `aparna_hi_customer` | `36.50 s` | `0.0 dBFS` (**10**) | **Confirmed across 2nd voice + peak clipping:** Identical `ANC`/`SNCU`/`mmHg`/`/` bugs proving normalizer-level root cause, `schedule` → *"शेड्यूल"*, plus **10 digitally clipped samples**. |
| **3a (Run #2)** | `hi-IN` (490 chars) · `roopa_hi_companion` | `37.34 s` (`6573 ms`) | `0.0 dBFS` (2) | `req_id: 20261227_dc42cc82-335c-410c-9f19-7a5e714b10f4` — Adjacent `[SIGH] <confused>` hallucinated *"नरस"* + double sigh (`~22.25–24.50 s`); mild `ब → प` devoicing (`एचबी → एचपी`, `बटा → पटा`). |
| **3b (Run #3)** | `hi-IN` (491 chars) · `roopa_hi_companion` | `35.18 s` (`6433 ms`) | `-0.0 dBFS` (0) | `req_id: 20261227_c2309625-e7d6-44be-967b-b1bcd71c8b06` — Identical prompt repeat take: *"नरस"* vanished (non-determinism), but `[SIGH]` bled mid-sentence after *"और"* (`~24.00–24.50 s`); `ब → प` persisted on `एचबी`. |
| **3c (Control)** | `hi-IN` (232 chars) · `roopa_hi_companion` | `17.90 s` | `-0.2 dBFS` (0) | **Positive baseline:** Stacked 7 tags (`[COUGH]`, `<fear>`, `[CRY]`, `<sad>`, `<shout>`, `[LAUGH]`, `<happy>`) — zero literal tag reads, zero clipping even on `<shout>`, `-21.8` to `-11.9 dBFS` dynamic range. |

- **Verified strengths:** Natural companion warmth, accurate Indian proper nouns (*रामपुर*, *सीतापुर*, *नेहा शर्मा*, *विवान*, *ராம்பூர் நேஹா சர்மா*), clean dates/rupees/vaccines (`28 दिसंबर 2026`, `₹250`, `BCG`, `OPV-0`, `Hep B-0`, `HBNC`, `PHC`), and natural `0.26–0.46 s` pauses.
- Full test plan, API setup, and all 7 CSV telemetry rows live in [`docs/BULBUL_BETA_TEST_PLAN.md`](docs/BULBUL_BETA_TEST_PLAN.md) and [`docs/BULBUL_BETA_FEEDBACK.csv`](docs/BULBUL_BETA_FEEDBACK.csv).

---

## 60-Second Judge Walkthrough (Live App)

Open **https://asha-saathi-saph.onrender.com** (no login needed):

1. **Instant RED Alert via Bolkar Shuffling Guide:** Open **Bolkar** → observe the boot-shuffled **Try saying (High-Risk Demo X/10)** card → tap **Try this** (or speak `"Rampur ke Suresh ko seene me dard hai"` / `"Sitapur ki Rekha ko pet me dard hai"`) → see the pulsing **RED DANGER ALERT**, hear the **Hindi voice read-back**, and tap **Confirm & Refer to ANM / PHC**.
2. **Mother–Newborn Linking & Lifecycle Transition:** Log `"Rampur ki Neha Sharma ka 7va mahina hai, BP 126/82 aur vajan 58 kg"`, then `"Rampur ki Neha Sharma ne 3 din pehle hospital mein bete Vivaan ko janm diya, bachche ka vajan 2.9 kg hai aur maa ko halka chakkar aa raha hai"` → verify on **Ghar** that Neha transitioned `PREGNANT` → `POSTNATAL`, Vivaan is a linked separate row, and Neha's dizziness note stayed on Neha's profile.
3. **Live Camera / Upload Document AI:** On **Bolkar**, tap **Take Photo** (live viewfinder with framing guide + flip) or **Upload Photo / PDF** to scan a paper MCP card via `sarvam-vision-v1`.
4. **UIP Norms & Voice Q&A:** Open **Aaj** to view UIP/HBNC norm badges, then tap **Bolkar Poochhiye** and ask *"Is mahine mera kitna hisaab bana?"* or *"Kitni high risk hain?"*.
5. **Hisaab Export-and-Reset + Voice Lab:** Open **Hisaab** → click **Download ANM Claim Sheet (CSV) & Reset** → watch the `.csv` download, pending sheet reset to `₹0 pending`, and the batch appear under **Exported & Shared Records** with **Re-download CSV**. Finally, inspect **Voice Lab** (3-speaker compare, Script Coach, Model Arena, CSV/MD exports).

---

## REST API Overview (45 Endpoints)

| Group | Endpoints |
|---|---|
| **Health & Telemetry** | `GET /api/health`, `GET /api/status`, `GET /api/config`, `GET /api/audit` |
| **Voice, AI & OCR** | `POST /api/transcribe` (Saaras v4), `POST /api/dictate` (Dictate), `POST /api/doc-ai/extract` (Document AI), `POST /api/prism/route` (Prism), `POST /api/parse` (Rules + 105B), `POST /api/parse/correct`, `POST /api/preview` |
| **TTS & Translation** | `POST /api/speak`, `POST /api/translate`, `POST /api/transliterate` (Mayura) |
| **Beta Voice Lab & Arena** | `GET /api/bulbul/catalog`, `POST /api/bulbul/synthesize`, `POST /api/bulbul/validate-tags`, `POST /api/bulbul/compare`, `POST /api/bulbul/smoke-test`, `GET/POST/PUT/DELETE /api/bulbul/runs`, `GET /api/bulbul/export.{csv,md,json}`, `POST /api/token-factory/coach`, `POST /api/token-factory/arena` |
| **Register, Due & Claims** | `GET/POST/PUT/DELETE /api/beneficiaries`, `GET /api/beneficiaries/{id}/history`, `GET/POST/DELETE /api/visits`, `GET /api/handover/{visitId}`, `GET /api/due`, `POST /api/due/complete`, `GET /api/high-risk`, `POST /api/ask`, `GET /api/claims`, `GET /api/claims/export.csv`, `POST /api/claims/export`, `GET /api/claims/exports/{id}.csv` |

---

## How to Run Locally

### Option 1: Docker Compose + PostgreSQL 16 (Recommended)

```bash
# 1. Create local env file and set your Sarvam API key (NEVER commit .env)
cp .env.example .env      # PowerShell: Copy-Item .env.example .env
# Edit .env and set SARVAM_API_KEY=your_key_here

# 2. Build & start PostgreSQL 16 + Spring Boot 3 (Java 21) + React/Vite
docker compose up --build
```

- **App UI:** `http://localhost:3001`
- **Backend Health:** `http://localhost:8081/api/health`
- **Persistent Volume:** `asha_pgdata` survives restarts (reset with `docker compose down -v`).

### Option 2: Run Without Docker (Java 21 + Node 18+ · Zero-Setup Embedded H2)

```bash
# Terminal 1 — Backend (uses file-backed H2 in PostgreSQL compatibility mode by default)
export SARVAM_API_KEY="your_key_here"   # PowerShell: $env:SARVAM_API_KEY="your_key_here"
cd backend && mvn spring-boot:run

# Terminal 2 — Frontend (proxies /api -> http://localhost:8080)
cd frontend && npm install && npm run dev
```

- **App UI:** `http://localhost:3000` (backend runs on `http://localhost:8080`; deterministic rules & browser speech fallback still work even if `SARVAM_API_KEY` is omitted).

### Option 3: 1-Click Render Deployment (Blueprint)
Ships with `render.yaml`, multi-stage `Dockerfile`, and `start.sh` (auto-wires Render PostgreSQL credentials into Spring Boot):
1. In Render Dashboard, select **New + → Blueprint** and connect this repository.
2. Add `SARVAM_API_KEY` under Render → **Environment** and deploy.
3. Confirm `/api/health` returns `"status": "up"` and `"database": "PostgreSQL (persistent)"`.

---

## Automated Verification & Test Suite

```bash
# 1. Backend JUnit 5 Suite (18 tests: zero-seed DB, Mother-ID hijack guard,
#    PREGNANT->POSTNATAL transition, high fever + swelling RED alert,
#    chest pain / abdominal pain / headache / Tier-3 urgency rules,
#    safe extractTempF() & false-positive trap blocking, clause-bounded negation,
#    post-visit due advancement, UIP 24h/15d/1yr cutoffs, claim export-and-reset
#    batch history, Devanagari/Voice Q&A, 10 Indian langs, Bulbul chunker & WAV stitcher)
cd backend && mvn test && cd ..

# 2. Architecture & 8-Product Wiring Checks (13/13)
python scripts_test_sarvam.py

# 3. Beta Testers Track Verification Checks (14/14)
python scripts_test_track8.py

# 4. Optional Live Sarvam Cloud Smoke Test (uses SARVAM_API_KEY from .env)
python scripts_live_smoke_test.py
```

---

## Security, Privacy & Known Limitations

- **Zero Secrets in Code:** Verified clean across the entire repository — `.env` is gitignored, `.env.example` holds only empty/local placeholders, and all Sarvam API calls proxy through Spring Boot so keys never reach the browser.
- **Clinical & AI Disclosure:** Deterministic rules provide decision support only — never a medical diagnosis. Workers review and confirm every record, and generated voice clips display an explicit **AI-generated voice** badge. Only synthetic/demo records are used in beta evaluations (zero real beneficiary PII).
- **Known Limitations & Next Steps:**
  - Free-tier Render instances sleep after inactivity (~30s cold start on first request).
  - Offline PWA queue sync (IndexedDB → background replay when rural 2G/3G reconnects) and multi-ASHA role authentication are planned next milestones.
  - Indicative state-NHM rupee lines (`est.`) require state-order verification per district before official ANM payout submission.

---

## Documentation
- [`docs/SARVAM_MODEL_DECISIONS.md`](docs/SARVAM_MODEL_DECISIONS.md) — Architectural rationale & endpoint specs for all 8 Sarvam AI products.
- [`docs/BULBUL_BETA_TEST_PLAN.md`](docs/BULBUL_BETA_TEST_PLAN.md) — Bulbul v4 Pro beta methodology, API setup, rubric, and 7-run live evaluation summary.
- [`docs/BULBUL_BETA_FEEDBACK.csv`](docs/BULBUL_BETA_FEEDBACK.csv) — Structured 7-run beta telemetry log (`1a`–`3c`).
