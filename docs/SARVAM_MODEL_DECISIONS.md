# Sarvam model selection

| Product | Use in this project | Priority | Reason |
|---|---|---|---|
| Saaras v4 (`saaras:v4`) | ASHA worker audio → transcript | Core | Supports Indic languages and code-mixed transcription. Use REST for short clips (up to 30 seconds); Batch for longer recordings. |
| Sarvam 105B (`sarvam-105b`) | Transcript → candidate structured visit fields | Core, only if output is schema-constrained and reviewed | Indian-language reasoning. Do not let the LLM make diagnoses or autonomously save records. |
| Bulbul v4 Pro (`bulbul:v4-pro`) | Concise Hindi voice read-back | Track-defining | Beta track; test expressive performance, voices, pronunciation, latency and reliability. |
| Sarvam Vision (`sarvam-vision-v1` for Document AI) | Optional extraction from uploaded paper forms | Later | Useful only if document upload is a demonstrated workflow. Do not add just to increase product count. |
| Mayura (`mayura:v1`) | Optional translation between supported languages | Later | Add only if a real worker-facing translation workflow is needed. |
| Sarvam Prism | Not planned | Exclude | A yes/no, choice or score API adds little to the current deterministic validation workflow. |
| Token Factory open models | Not planned | Exclude | Avoid introducing a second LLM unless a measured need exists. |

## API version notes
- New chat integrations use `POST /v2/chat/completions`; `sarvam-105b` is the current model ID.
- New speech recognition uses `saaras:v4`; Saaras v3 is legacy.
- Bulbul v4 Pro is a limited-access beta and has its own 500-character request limit and voice constraints in the beta guide. Do not apply the public Bulbul v4 Flash limits or voice list to Pro.
- Document AI uses the Document AI endpoints and `sarvam-vision-v1` as the accepted model value for Parse/Extract workflows; do not assume the general VLM model label is the endpoint model parameter.

## Principle
Use the smallest set of Sarvam products that creates a coherent end-to-end workflow. The beta track is won through a strong Bulbul v4 Pro experience and useful evidence-based feedback, not by listing every available product.
