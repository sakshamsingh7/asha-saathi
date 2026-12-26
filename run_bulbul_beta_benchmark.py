"""
ASHA Saathi — Automated Beta Tester Benchmark Harness (Track 8: Beta Testers)
-----------------------------------------------------------------------------
Runs 12 reproducible stress tests against Sarvam's latest TTS model (configured via
SARVAM_TTS_MODEL, defaulting to bulbul:v4-pro), saves every audio clip to
`beta_outputs/` so you can listen and rate them, and generates:
  1. beta_outputs/beta_benchmark_results.csv  (machine-readable metrics + request_ids)
  2. beta_outputs/beta_feedback_report.md     (ready-to-paste Sarvam feedback summary)

Usage (PowerShell / Bash):
  # Ensure .env contains SARVAM_API_KEY=... (or set $env:SARVAM_API_KEY)
  python run_bulbul_beta_benchmark.py
"""
import base64
import csv
import json
import os
import statistics
import sys
import time
from datetime import datetime
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen


def load_env():
    for candidate in [Path(__file__).parent / ".env", Path.cwd() / ".env"]:
        if candidate.exists():
            for line in candidate.read_text(encoding="utf-8").splitlines():
                line = line.strip()
                if not line or line.startswith("#") or "=" not in line:
                    continue
                k, v = line.split("=", 1)
                os.environ.setdefault(k.strip(), v.strip().strip('"').strip("'"))
            break


TEST_CASES = [
    {
        "id": "BT-01",
        "category": "Hindi Visit Confirmation (REST)",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "roopa_hi_companion",
        "codec": "wav",
        "text": "आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया एक बार जाँच लें। क्या यह जानकारी सही है?",
        "focus": "Baseline Hindi clarity, warm cadence, phone-speaker intelligibility.",
    },
    {
        "id": "BT-02",
        "category": "Hindi Visit Confirmation (HTTP Stream)",
        "mode": "stream",
        "lang": "hi-IN",
        "speaker": "roopa_hi_companion",
        "codec": "mp3",
        "text": "आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया एक बार जाँच लें। क्या यह जानकारी सही है?",
        "focus": "Streaming latency vs REST latency and x-tts-warnings header check.",
    },
    {
        "id": "BT-03",
        "category": "Code-Mix Medical Acronyms (ANC/HBNC/BP/Hb)",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "shubh_enhi_companion",
        "codec": "wav",
        "text": "पूजा वर्मा की आज की ANC विज़िट दर्ज हो गई है। नवजात शिशु की पहली HBNC विज़िट सोमवार को तय है।",
        "focus": "Pronunciation of English acronyms embedded in Devanagari Hindi.",
    },
    {
        "id": "BT-04",
        "category": "Rural Indian Names & Villages (Synthetic)",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "aparna_hi_customer",
        "codec": "wav",
        "text": "वडगाँव की सुनीता पवार और कोलेवाड़ी की रेखा जाधव का फॉलो-अप रिकॉर्ड सुरक्षित किया गया है।",
        "focus": "Devanagari proper-noun pronunciation accuracy.",
    },
    {
        "id": "BT-05",
        "category": "Dates, Decimals & Vitals",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "simran_hi_news",
        "codec": "wav",
        "text": "तारीख 26 दिसंबर। ब्लड प्रेशर 120 बटा 80, तापमान 98.4 डिग्री और वज़न 3.1 किलो दर्ज हुआ है।",
        "focus": "Numeric phrasing, decimal reading (98.4, 3.1), and pacing.",
    },
    {
        "id": "BT-06",
        "category": "Expressive Tag: <happy> + [LAUGH] + </happy>",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "roopa_hi_companion",
        "codec": "wav",
        "text": "<happy>बहुत बढ़िया! इस महीने आपकी सभी सात विज़िट समय पर पूरी हो गई हैं। [LAUGH]</happy> अब आप क्लेम शीट डाउनलोड कर सकती हैं।",
        "focus": "Adherence to emotion tag, inline sound tag, and early close tag.",
    },
    {
        "id": "BT-07",
        "category": "Expressive Tag: <confused> Missing-Field Prompt",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "simran_hi_assistant",
        "codec": "wav",
        "text": "<confused>माफ़ कीजिए, आज का तापमान और वज़न रिकॉर्ड में नहीं मिला।</confused> कृपया सेव करने से पहले जोड़ दें।",
        "focus": "Subtle questioning tone without sounding robotic or over-dramatic.",
    },
    {
        "id": "BT-08",
        "category": "Boundary Test (490-500 chars)",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "roopa_hi_narration",
        "codec": "wav",
        "text": "आज वडगाँव में तीन घर की मुलाक़ातें पूरी हुईं। पहली मुलाक़ात सुनीता पवार के घर हुई, जिनका सातवाँ महीना चल रहा है और ब्लड प्रेशर 120 बटा 80 दर्ज हुआ। दूसरी मुलाक़ात शोभा काले के नवजात शिशु की थी, जो छह दिन का है और वज़न 3.1 किलो है। तीसरी मुलाक़ात विठ्ठल कांबले की जाँच के लिए थी। सभी रिकॉर्ड आशा दीदी की पुष्टि के बाद सुरक्षित किए गए हैं। अगला फॉलो-अप 28 दिसंबर को तय किया गया है। कृपया जाने से पहले एक बार अपनी रजिस्टर सूची ज़रूर मिला लें। धन्यवाद।",
        "focus": "Stability and prosody fade near the 500-character per-request cap.",
    },
    {
        "id": "BT-09",
        "category": "Over-Limit Edge Case (>500 chars, expect clear 4xx)",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "roopa_hi_narration",
        "codec": "wav",
        "text": "सुप्रभात आशा दीदी! " + ("आज की मुलाक़ात का विवरण सुरक्षित किया गया है और अगला फॉलो-अप तय है। " * 10),
        "focus": "Verify API error clarity & status code when caller exceeds 500-char limit.",
    },
    {
        "id": "BT-10",
        "category": "Regional Language: Marathi (mr-IN)",
        "mode": "rest",
        "lang": "mr-IN",
        "speaker": "mrunal_mr_narration",
        "codec": "wav",
        "text": "आज सुनीता पवार यांच्या घरी भेट नोंदवली आहे. सातवा महिना सुरू आहे आणि रक्तदाब 120 बाय 80 आहे. कृपया माहिती तपासा.",
        "focus": "Marathi Devanagari accent, rhythm, and number pronunciation.",
    },
    {
        "id": "BT-11",
        "category": "Regional Language: Tamil (ta-IN)",
        "mode": "rest",
        "lang": "ta-IN",
        "speaker": "gokul_ta_narration",
        "codec": "wav",
        "text": "இன்றைய வீட்டு வருகை பதிவு தயாராக உள்ளது. தயவுசெய்து விவரங்களை சரிபார்க்கவும்.",
        "focus": "South Indian regional clarity & latency on non-Hindi script.",
    },
    {
        "id": "BT-12",
        "category": "Repeat Consistency Check (Take 2 of BT-01)",
        "mode": "rest",
        "lang": "hi-IN",
        "speaker": "roopa_hi_companion",
        "codec": "wav",
        "text": "आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया एक बार जाँच लें। क्या यह जानकारी सही है?",
        "focus": "Compare BT-12 vs BT-01 for voice consistency and latency variance.",
    },
]


def call_tts(api_key: str, model: str, case: dict, timeout: int = 95):
    is_stream = case["mode"] == "stream"
    url = "https://api.sarvam.ai/text-to-speech/stream" if is_stream else "https://api.sarvam.ai/text-to-speech"
    payload = {
        "text": case["text"],
        "language_code": case["lang"],
        "model": model,
        "speaker": case["speaker"],
        "speech_sample_rate": 22050,
        "output_audio_codec": case["codec"],
    }
    headers = {
        "api-subscription-key": api_key,
        "Content-Type": "application/json",
    }
    t0 = time.time()
    req = Request(url, data=json.dumps(payload).encode("utf-8"), headers=headers, method="POST")
    try:
        with urlopen(req, timeout=timeout) as resp:
            raw = resp.read()
            ms = int((time.time() - t0) * 1000)
            return resp.status, dict(resp.headers), raw, ms
    except HTTPError as e:
        ms = int((time.time() - t0) * 1000)
        return e.code, dict(e.headers), e.read(), ms
    except URLError as e:
        ms = int((time.time() - t0) * 1000)
        return 0, {}, str(e).encode("utf-8"), ms


def write_report(out_dir: Path, model: str, rows: list):
    csv_path = out_dir / "beta_benchmark_results.csv"
    fieldnames = [
        "test_id", "timestamp", "model", "category", "mode", "language_code", "speaker",
        "char_count", "http_status", "ok", "latency_ms", "audio_bytes", "request_id",
        "warnings", "audio_file", "error_snippet", "focus",
        "human_pronunciation_1_5", "human_clarity_1_5", "human_naturalness_1_5", "human_notes"
    ]
    with csv_path.open("w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, fieldnames=fieldnames)
        w.writeheader()
        for r in rows:
            w.writerow(r)

    ok_rest = [r["latency_ms"] for r in rows if r["ok"] and r["mode"] == "rest"]
    ok_stream = [r["latency_ms"] for r in rows if r["ok"] and r["mode"] == "stream"]
    passed = sum(1 for r in rows if r["ok"])
    expected_overlimit = next((r for r in rows if r["test_id"] == "BT-09"), None)

    md = []
    md.append("# Beta Testers Track — Systematic TTS Benchmark & Feedback Report\n")
    md.append(f"- **Date:** {datetime.now().strftime('%Y-%m-%d %H:%M')}\n")
    md.append(f"- **Tested Model:** `{model}` (via ASHA Saathi test harness)\n")
    md.append(f"- **Total Cases Run:** {len(rows)} ({passed} HTTP 200 OK)\n")
    if ok_rest:
        md.append(f"- **REST Latency (HTTP 200):** min `{min(ok_rest)} ms` | median `{int(statistics.median(ok_rest))} ms` | max `{max(ok_rest)} ms`\n")
    if ok_stream:
        md.append(f"- **HTTP Stream Latency:** `{ok_stream[0]} ms`\n")
    if expected_overlimit:
        md.append(f"- **>500-char Boundary Behavior (`BT-09`, {expected_overlimit['char_count']} chars):** HTTP `{expected_overlimit['http_status']}` ({expected_overlimit['error_snippet'] or 'accepted'})\n")

    md.append("\n## Per-Case Telemetry Table\n")
    md.append("| ID | Category | Lang | Speaker | Chars | HTTP | Latency | Bytes | Request ID | Warnings |\n")
    md.append("|---|---|---|---|---:|---:|---:|---:|---|---|\n")
    for r in rows:
        md.append(
            f"| {r['test_id']} | {r['category']} | {r['language_code']} | `{r['speaker']}` | "
            f"{r['char_count']} | {r['http_status']} | {r['latency_ms']} ms | {r['audio_bytes']} | "
            f"`{r['request_id'] or '-'}` | {r['warnings'] or '-'} |\n"
        )

    md.append("\n## Ready-to-Paste Summary for Sarvam's Product Feedback Form\n")
    md.append("> *Listen to the clips inside `beta_outputs/`, then fill in the 2 bracketed observations below before pasting into Sarvam's Product Feedback form:*\n\n")
    md.append("```text\n")
    md.append(f"Tested Sarvam's latest TTS model systematically across {len(rows)} real-world Indian frontline health-worker scenarios (Hindi Devanagari, code-mixed ANC/HBNC medical acronyms, rural proper nouns, decimals/dates, <happy>/<confused>/[LAUGH] expressive tags, 495-char boundary, >500-char edge case, Marathi, Tamil, and repeat-take stability).\n\n")
    if ok_rest:
        md.append(f"Measured performance: REST median latency {int(statistics.median(ok_rest))} ms (range {min(ok_rest)}–{max(ok_rest)} ms)")
        if ok_stream:
            md.append(f", HTTP streaming {ok_stream[0]} ms")
        md.append(".\n")
    req_ids = [f"{r['test_id']}={r['request_id']}" for r in rows if r["request_id"]][:6]
    if req_ids:
        md.append("Sample request_ids: " + ", ".join(req_ids) + "\n")
    md.append("\nWhat worked well:\n")
    md.append("- [Add 1-2 things you heard, e.g., warm conversational Hindi cadence on roopa_hi_companion and low streaming latency]\n")
    md.append("\nEdge cases & concrete suggestions:\n")
    md.append("- [Add any mispronounced acronym/village name from BT-03/BT-04/BT-05 or tag fade on BT-08]\n")
    md.append("- The 500-character limit required us to build client/backend sentence-boundary chunking + WAV stitching for full visit summaries; exposing an optional server-side auto-chunk mode or higher limit would simplify production apps.\n")
    md.append("```\n")

    md_path = out_dir / "beta_feedback_report.md"
    md_path.write_text("".join(md), encoding="utf-8")
    return csv_path, md_path


def main():
    load_env()
    if "--dry-run" in sys.argv:
        print(f"DRY RUN OK: {len(TEST_CASES)} structured test cases validated.")
        for c in TEST_CASES:
            print(f"  {c['id']} [{c['mode']:6s}] {c['lang']} {c['speaker']:22s} ({len(c['text']):3d} chars) — {c['category']}")
        return

    api_key = os.environ.get("SARVAM_API_KEY", "").strip()
    if not api_key:
        print("ERROR: SARVAM_API_KEY not found in environment or .env file.")
        print("Set it in .env or run: $env:SARVAM_API_KEY='your_key' ; python run_bulbul_beta_benchmark.py")
        sys.exit(1)

    model = os.environ.get("SARVAM_TTS_MODEL", "bulbul:v4-pro").strip()
    out_dir = Path("beta_outputs")
    out_dir.mkdir(exist_ok=True)
    rows = []

    print(f"Running {len(TEST_CASES)} Beta Tester benchmark cases against model={model}...\n")
    for case in TEST_CASES:
        print(f"[{case['id']}] {case['category']} ({len(case['text'])} chars, {case['speaker']})...", end=" ", flush=True)
        status, headers, raw, ms = call_tts(api_key, model, case)
        hdr_lower = {k.lower(): v for k, v in headers.items()}
        request_id = hdr_lower.get("x-request-id", "")
        warnings = hdr_lower.get("x-tts-warnings", "")
        audio_bytes = 0
        audio_file = ""
        error_snippet = ""
        ok = False

        if status == 200:
            if case["mode"] == "stream":
                if len(raw) > 100:
                    ok = True
                    audio_bytes = len(raw)
                    ext = case["codec"]
                    audio_file = f"{case['id']}_{case['speaker']}.{ext}"
                    (out_dir / audio_file).write_bytes(raw)
            else:
                try:
                    data = json.loads(raw.decode("utf-8"))
                    request_id = data.get("request_id") or request_id
                    if data.get("warnings"):
                        warnings = json.dumps(data.get("warnings"), ensure_ascii=False)
                    b64 = (data.get("audios") or [""])[0]
                    if b64:
                        audio_data = base64.b64decode(b64)
                        audio_bytes = len(audio_data)
                        ok = True
                        audio_file = f"{case['id']}_{case['speaker']}.{case['codec']}"
                        (out_dir / audio_file).write_bytes(audio_data)
                except Exception as ex:
                    error_snippet = f"JSON parse error: {ex}"
        else:
            error_snippet = raw.decode("utf-8", errors="ignore").replace("\n", " ")[:220]

        print(f"HTTP {status} | {ms} ms | {audio_bytes} bytes | req={request_id or '-'}")
        rows.append({
            "test_id": case["id"],
            "timestamp": datetime.now().isoformat(timespec="seconds"),
            "model": model,
            "category": case["category"],
            "mode": case["mode"],
            "language_code": case["lang"],
            "speaker": case["speaker"],
            "char_count": len(case["text"]),
            "http_status": status,
            "ok": ok,
            "latency_ms": ms,
            "audio_bytes": audio_bytes,
            "request_id": request_id,
            "warnings": warnings,
            "audio_file": audio_file,
            "error_snippet": error_snippet,
            "focus": case["focus"],
            "human_pronunciation_1_5": "",
            "human_clarity_1_5": "",
            "human_naturalness_1_5": "",
            "human_notes": "",
        })

    csv_path, md_path = write_report(out_dir, model, rows)
    print(f"\nDone! Listen to audio clips in: {out_dir.resolve()}")
    print(f"CSV metrics saved to:           {csv_path}")
    print(f"Feedback report saved to:       {md_path}")


if __name__ == "__main__":
    main()
