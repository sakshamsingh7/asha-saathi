# Bulbul v4 Pro Beta Test Plan & Live Evidence — ASHA Saathi

## Purpose
Evaluate whether **Bulbul v4 Pro (`bulbul:v4-pro`)** delivers clear, natural, trustworthy Hindi/Indic voice read-back for a frontline community-health register. This is a product-quality & reliability evaluation — **not** a clinical decision system. The ASHA worker reviews and confirms every record; expressive tags are never used to dramatize medical emergencies.

## API Configuration (Verified Working Setup)
- **Model:** `bulbul:v4-pro`
- **Endpoints:** `POST https://api.sarvam.ai/text-to-speech` (REST) & `POST https://api.sarvam.ai/text-to-speech/stream` (HTTP streaming)
- **Auth:** Regular Indus API key via `api-subscription-key` header (entitlement is account-whitelisted on Sarvam's side; HTTP `422` indicates `bulbul:v4-pro` is not yet enabled for the account).
- **Required fields:** `text` (single string, **≤ 500 characters including tags**), `language_code`, `model`, `speaker`
- **Recommended timeout:** `>= 90` seconds (`SARVAM_TTS_TIMEOUT_SECONDS=90`)
- **Starter Hindi speaker:** `roopa_hi_companion` (plus regional Pro speakers across Marathi, Tamil, Telugu, Kannada, Punjabi, and English)

```bash
curl -X POST "https://api.sarvam.ai/text-to-speech" \
  -H "api-subscription-key: YOUR_INDUS_API_KEY" \
  -H "Content-Type: application/json" \
  -d '{
    "text": "आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया जाँच लें।",
    "language_code": "hi-IN",
    "model": "bulbul:v4-pro",
    "speaker": "roopa_hi_companion",
    "speech_sample_rate": 22050,
    "output_audio_codec": "wav"
  }'
```

## Live Evaluation Evidence Log (Completed Dec 27, 2026)

Tested on a 490–491 character synthetic Devanagari maternal + newborn read-back containing Indian names (*रामपुर*, *नेहा शर्मा*, *विवान*), clinical numbers & decimals (`126 बटा 82`, `एचबी 11.4`, `58 किलो`, `2.9 किलो`, `10 बजे`), and official tags (`<happy>`, `<confused>`, `[SIGH]`, `[LAUGH]`):

| Run | Speaker | Mode | Chars | Latency | Request ID | Scores (P/C/N/Pa/T/S) | Findings |
|---|---|---|---:|---:|---|---|---|
| **#2 (Take 1)** | `roopa_hi_companion` | REST (`hi-IN`) | 490 | `6573 ms` | `20261227_dc42cc82-335c-410c-9f19-7a5e714b10f4` | `5 / 5 / 4 / 3 / 4 / 5` | Adjacent `[SIGH] <confused>लेकिन...` emitted a sigh, hallucinated a garbled syllable (*"नरस"*), and emitted a second sigh. Mild `ब → प` devoicing on *"126 बटा 82"* (*"पटा"*). |
| **#3 (Take 2)** | `roopa_hi_companion` | REST (`hi-IN`) | 491 | `6433 ms` | `20261227_c2309625-e7d6-44be-967b-b1bcd71c8b06` | `5 / 5 / 4 / 4 / 4 / 5` | Hallucinated syllable resolved & *"126 बटा 82"* clean, but `[SIGH]` still bled mid-sentence as an unprompted extra sigh after *"और"* inside `<confused>`. Same `ब → प` devoicing shifted to *"एचबी 11.4"* (*"एचपी"*). |

**Actionable recommendations submitted to Sarvam:**
1. Stabilize back-to-back `[SOUND] <emotion>` tag boundaries and tighten `[SIGH]` decay inside `<confused>`.
2. Improve voiced bilabial (`ब`) stability in short Hindi tokens and transliterated medical acronyms (`बटा`, `एचबी`, `बीपी`).
3. Add a deterministic `seed` parameter, `GET /voices?model=bulbul:v4-pro` discovery endpoint, clearer 422 sub-error codes, and higher single-request character limits / WebSocket support.

## Structured Test Matrix (`HI-01` – `HI-10`)
| ID | Scenario | What to assess |
|---|---|---|
| HI-01 | Short Hindi visit confirmation | Pronunciation, naturalness, intelligibility |
| HI-02 | Hindi with English clinical abbreviations | Code-mix handling and acronym pronunciation |
| HI-03 | Indian names and village names | Name pronunciation in native Devanagari script |
| HI-04 | Dates and numeric measurements | Correct spoken rendering and pacing |
| HI-05 | Calm reminder | Warm, non-alarming delivery |
| HI-06 | Missing-field prompt | Clear question without inventing data |
| HI-07 | 490–500 character input | Boundary behaviour (tags counted toward 500) |
| HI-08 | > 500 characters | Sentence-boundary auto-chunking & WAV stitching |
| HI-09 | Supported/unsupported voice | Error clarity & HTTP 422 diagnostics |
| HI-10 | Repeat generation | Consistency across multiple takes |

## Safety & Privacy
- Only synthetic/demo records are used during beta evaluation — zero real beneficiary PII is ever sent to beta endpoints.
- All generated clips carry an explicit **AI-generated voice** disclosure inside `AudioPlayerPro`.
