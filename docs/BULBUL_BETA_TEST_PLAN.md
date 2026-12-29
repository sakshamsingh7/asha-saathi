# Bulbul v4 Pro Beta Test Plan & Live Evidence — ASHA Saathi

## Purpose
Evaluate whether **Bulbul v4 Pro (`bulbul:v4-pro`)** delivers clear, natural, trustworthy Hindi/Indic voice read-back for a frontline community-health register. This is a product-quality & reliability evaluation — **not** a clinical decision system. The ASHA worker reviews and confirms every record; expressive tags are never used to dramatize medical emergencies.

## API Configuration (Verified Working Setup)
- **Model:** `bulbul:v4-pro`
- **Endpoints:** `POST https://api.sarvam.ai/text-to-speech` (REST) & `POST https://api.sarvam.ai/text-to-speech/stream` (HTTP streaming)
- **Auth:** Regular Indus API key via `api-subscription-key` header (entitlement is account-whitelisted on Sarvam's side; HTTP `422` indicates `bulbul:v4-pro` is not yet enabled for the account).
- **Required fields:** `text` (single string, **≤ 500 characters including tags**), `language_code`, `model`, `speaker`
- **Recommended timeout:** `>= 90` seconds (`SARVAM_TTS_TIMEOUT_SECONDS=90`)
- **Evaluated speakers (5):** `roopa_hi_companion`, `simran_hi_news`, `aparna_hi_customer`, `mrunal_mr_narration`, `gokul_ta_narration`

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

## Live Evaluation Evidence Log (7 Systematic Runs · Dec 27–28, 2026)

Evaluated across **3 languages (`hi-IN`, `mr-IN`, `ta-IN`) + Hinglish and 5 voices** (`22050 Hz` mono 16-bit PCM WAV):

| File / Run | Lang & Speaker | Chars | Duration / Latency | Peak / Clipped | Findings |
|---|---|---:|---:|---:|---|
| **1a** | `mr-IN` · `mrunal_mr_narration` | 207 | `19.92 s` | `0.0 dBFS` (1) | Marathi prose natural, but **all ASCII numbers (`126 छेद 82`, `11.4`, `2.9`) leaked Hindi number words** (*"ग्यारह पॉइंट चार"*, *"दो पॉइंट नौ"*) instead of Marathi numerals. |
| **1b** | `ta-IN` · `gokul_ta_narration` | 166 | `15.12 s` | `-0.5 dBFS` (0) | Cleanest waveform (`0` clipping) & Tamil prose, **same Hindi numeral leak** on `126/82` (*"एक्सो छब्बीस बाय बयासी"*) and `2.9` (*"दो पॉइंट नौ"*). |
| **2a** | `hi-IN` Hinglish · `simran_hi_news` | 254 | `38.26 s` | `0.0 dBFS` (1) | `ANC` → *"एनसी"* (dropped *"A"* twice), `SNCU` → *"एस एम सी यू"* (`N→M`), `mmHg` → *"एम एम एन एच"*, `/` → *"बाय"*, `schedule` → *"स्केड्यूल"*. Dates, `₹250`/`₹100`, `BCG`, `OPV-0`, `Hep B-0`, `HBNC`, `PHC` rendered cleanly. |
| **2b** | `hi-IN` Hinglish · `aparna_hi_customer` | 254 | `36.50 s` | `0.0 dBFS` (**10**) | **Confirms identical acronym bugs on a 2nd voice** (`ANC`→*"एनसी"*, `SNCU`→*"एस एम सी यू"*, `mmHg`→*"एम एम एन ची"*, `/`→*"बाय"*), `schedule` → *"शेड्यूल"*, plus **10 digitally clipped samples at `0.0 dBFS`**. |
| **3a (Run #2)** | `hi-IN` · `roopa_hi_companion` | 490 | `37.34 s` / `6573 ms` | `0.0 dBFS` (2) | `req_id: 20261227_dc42cc82-335c-410c-9f19-7a5e714b10f4` · Scores `5/5/4/3/4/5`. Adjacent `[SIGH] <confused>` hallucinated *"नरस"* + double sigh (`~22.25–24.50 s`); mild `ब → प` devoicing (`एचबी`→*"एचपी"*, `बटा`→*"पटा"*). |
| **3b (Run #3)** | `hi-IN` · `roopa_hi_companion` | 491 | `35.18 s` / `6433 ms` | `-0.0 dBFS` (0) | `req_id: 20261227_c2309625-e7d6-44be-967b-b1bcd71c8b06` · Scores `5/5/4/4/4/5`. Identical prompt repeat: *"नरस"* vanished (non-determinism), but `[SIGH]` bled mid-sentence after *"और"* (`~24.00–24.50 s`); `ब → प` persisted on `एचबी`. |
| **3c (Control)** | `hi-IN` · `roopa_hi_companion` | 232 | `17.90 s` | `-0.2 dBFS` (0) | Stacked 7 expressive tags (`[COUGH]`, `<fear>`, `[CRY]`, `<sad>`, `<shout>`, `[LAUGH]`, `<happy>`) — zero literal tag reads, zero clipping even on `<shout>`, `-21.8` to `-11.9 dBFS` dynamic range. |

**Actionable recommendations submitted to Sarvam:**
1. **Locale-aware text normalization:** Convert ASCII digits, decimals, and slashes (`126/82`, `11.4`, `2.9`) into the active `language_code` numerals (`mr-IN`, `ta-IN`) instead of falling back to Hindi words.
2. **Clinical acronym & unit normalization:** Harden English medical acronyms and units in Hinglish (`ANC`, `SNCU`, `mmHg`, `g/dL`, `/`).
3. **Tag-boundary & voiced bilabial stability:** Stabilize back-to-back `[SOUND] <emotion>` transitions (especially `[SIGH] <confused>` near 500 chars) and voiced `ब` on short tokens (`बटा`, `एचबी`).
4. **Audio mastering & DX:** Add gentle peak limiting below `0.0 dBFS` (avoiding clipping like `aparna_hi_customer`), a deterministic `seed` parameter, and `GET /voices?model=bulbul:v4-pro`.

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
| HI-10 | Multi-language & repeat generation | Marathi/Tamil locale fidelity & repeat determinism |

## Safety & Privacy
- Only synthetic/demo records are used during beta evaluation — zero real beneficiary PII is ever sent to beta endpoints.
- All generated clips carry an explicit **AI-generated voice** disclosure inside `AudioPlayerPro`.
