# Bulbul v4 Pro beta test plan — ASHA Saathi

## Purpose
Evaluate whether Bulbul v4 Pro can provide clear, trustworthy Hindi read-back for a field-work assistant. This is a product-quality test, not a clinical decision system. The ASHA worker must confirm every record; the generated voice must never imply diagnosis or treatment.

## API configuration
- Model: `bulbul:v4-pro`
- Endpoint: `POST https://api.sarvam.ai/text-to-speech`
- Auth: `api-subscription-key`
- Required request fields: `text`, `language_code`, `model`, `speaker`
- Pro-specific limit: 500 characters per request, including tags.
- Timeout: 90 seconds or greater.
- REST or HTTP streaming only; Pro is not available on WebSocket.
- Pro access must be enabled for the account. An API key alone does not establish entitlement.
- Starter Hindi voice: `roopa_hi_companion`. Verify the actual Pro-supported voice IDs with the beta voice guide/Sarvam contact before treating it as guaranteed.

## Product pipeline
1. Saaras v4 transcribes the ASHA worker's Hindi/Hinglish recording.
2. Sarvam 105B may propose structured fields from the transcript.
3. Deterministic backend validation checks field types, required fields and mother/newborn separation.
4. The worker reviews and confirms the draft before saving.
5. Bulbul v4 Pro reads back a concise summary and follow-up reminder. No clinical advice or diagnosis is generated.

## Test cases
For every case, save the exact text, language code, speaker, model, request ID, warnings, generation time, and human rating. Never include identifiable beneficiary data in feedback shared publicly.

| ID | Scenario | What to assess |
|---|---|---|
| HI-01 | Short Hindi visit confirmation | Pronunciation, naturalness, intelligibility |
| HI-02 | Hindi with English clinical abbreviations | Code-mix handling and acronym pronunciation |
| HI-03 | Indian names and village names | Name pronunciation; use native script |
| HI-04 | Dates and numeric measurements | Correct spoken rendering and pacing |
| HI-05 | Calm reminder | Appropriate neutral/warm delivery; no alarming tone |
| HI-06 | Missing-field prompt | Clear question without inventing data |
| HI-07 | 490–500 character input | Boundary behaviour; count tags too |
| HI-08 | More than 500 characters | App splits at sentence boundaries and preserves order |
| HI-09 | Supported/unsupported voice | Error clarity and accepted-speaker diagnostics |
| HI-10 | Repeat generation | Consistency across 2–3 takes |

## Suggested Hindi test script
`आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया जाँच लें। आपका अगला फॉलो-अप सोमवार को है।`

Use native Devanagari for Hindi words and names. Use only documented tags: `<happy>`, `<sad>`, `<angry>`, `<fear>`, `<confused>`, `<lust>`, `<whisper>`, `<shout>`, `[LAUGH]`, `[CRY]`, `[SIGH]`, `[COUGH]`. Do not send SSML, HTML or Markdown.

## Feedback rubric (1–5)
- Pronunciation of Hindi words and Indian names
- Clarity at normal phone-speaker volume
- Naturalness / human-likeness
- Emotional tag adherence (only where appropriate)
- Stability across repeated takes
- Latency and failure rate
- Suitability for a community-health field setting

## Safety and privacy
Use synthetic/demo records only during beta testing. Do not send real beneficiary names, phone numbers, addresses, medical records or other personal data to the beta endpoint. Label generated audio as AI-generated where a listener could mistake it for a human recording. Do not use expressive tags to dramatize health risks. Keep the worker in control of record confirmation.

## Known constraints
- Bulbul v4 Pro has a 500-character request limit and a 90-second-or-greater timeout recommendation.
- Emotion can fade across sentences; split important lines into separate requests and repeat the tag where appropriate.
- Listen to every clip; the model can occasionally miss a tag or word.
- Pro access and HTTP streaming are separately enabled; this project uses REST first.
