# Sarvam AI Model Selection & Architecture Decisions — ASHA Saathi

Every Sarvam AI product integrated into **ASHA Saathi** serves a distinct, non-overlapping step in the ASHA frontline workflow while keeping **100% of clinical danger flags, schedules, and incentive calculations strictly deterministic in Java**.

## Active 8-Product Integration Matrix

| # | Product & Model ID | Endpoint | Role in ASHA Saathi | Why This Model & Architectural Guard |
|---|---|---|---|---|
| 1 | **Saaras v4** (`saaras:v4`) | `POST /speech-to-text` (`codemix`) | Primary voice capture for visits & Voice "Ask Your Register" | Best Indic + Hinglish code-mix accuracy. Dynamically boosted with up to 50 live registered beneficiary & village names from PostgreSQL; capped at 28s inside the 30s REST limit. |
| 2 | **Dictate** (`dictate-v1-2026-11-05`) | `POST /v2/dictate` | Clean field-note dictation toggle alongside Saaras v4 | Strips verbal fillers, hesitations, and mid-sentence restarts in noisy household visits while preserving both raw and cleaned transcripts for review. |
| 3 | **Sarvam-105B** (`sarvam-105b`) | `POST /v2/chat/completions` | Structured JSON extraction of vitals, symptoms, villages & family links | Strong Indian-language reasoning. Strictly schema-gated by `ExtractionService` allow-lists + Mother-ID Hijack Guard; never decides clinical severity or saves autonomously. |
| 4 | **Bulbul v4 Pro** (`bulbul:v4-pro`) | `POST /text-to-speech` & `/text-to-speech/stream` | Track-defining native Hindi/Indic read-back + Beta Voice Lab | Expressive 12-tag TTS evaluated systematically via Voice Lab (pre-flight tag guard, 500-char auto-chunking with WAV stitching, 90s timeout, 3-speaker A/B/C compare, CSV/MD exports). |
| 5 | **Sarvam Prism** (`sarvam-prism`) | `POST /v2/systemone` | Non-clinical Intake Guard | Zero-output-token calibrated classifier returning `visit_log` / `query` / `correction` confidence, completeness score, and `separationReviewFlag` whenever mother & baby are mentioned together. |
| 6 | **Token Factory** (`deepseekv4.1-flash-1214` / `qwen38-27b`) | `POST /v2/chat/completions` | Expressive Script Coach & Extraction Model Arena | Rewrites plain field notes into valid `<460`-char Bulbul Pro tagged scripts and enables side-by-side latency/JSON benchmarking against Sarvam-105B. |
| 7 | **Mayura** (`mayura:v1`) | `POST /translate` & `POST /transliterate` | 10 Indian language support + 1-tap ANM handover translation | Extends ASHA Saathi across `hi-IN`, `mr-IN`, `bn-IN`, `ta-IN`, `te-IN`, `gu-IN`, `kn-IN`, `ml-IN`, `pa-IN`, `od-IN` + `en-IN` with native speaker routing. |
| 8 | **Document AI** (`sarvam-vision-v1`) | `POST /doc-ai/v1/job/extract` | Live Camera Capture & Photo/PDF OCR for paper MCP cards & lab slips | Async OCR extraction with schema + confidence annotations routed directly into the worker Confirm Card and deterministic `RulesEngine`. |

## API Version & Safety Principles
- **Current endpoints only:** Chat uses `POST /v2/chat/completions` (`sarvam-105b`), STT uses `saaras:v4` (replacing legacy Saaras v3), Dictate uses `/v2/dictate`, Prism uses `/v2/systemone`, and Document AI uses `/doc-ai/v1/job/extract` (`sarvam-vision-v1`).
- **Beta TTS separation:** `bulbul:v4-pro` uses `"text"` (single string, ≤ 500 chars including tags), `language_code`, explicit Pro `speaker`, `>= 90s` timeout, and REST/HTTP streaming only (no WebSocket). HTTP `422` is surfaced distinctly as account entitlement (`PRO_NOT_ENABLED`) rather than an invalid API key.
- **Deterministic safety boundary:** AI proposes structured fields and speaks confirmations; `RulesEngine` (`clinical-rules.json`), `ScheduleService` (`schedule.json`), `QueryService`, and `ClaimService` remain 100% deterministic and auditable in PostgreSQL.
