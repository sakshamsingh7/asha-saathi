"""
Live smoke test for Sarvam Year-End Hackathon (Track 8: Bulbul v4 Pro).
Reads SARVAM_API_KEY from environment or local .env file (never hardcode keys).
Tests:
  1. Bulbul v4 Pro REST (/text-to-speech) — saves smoke_bulbul_v4_pro.wav
  2. Bulbul v4 Pro HTTP Stream (/text-to-speech/stream) — checks separate stream entitlement
  3. Sarvam-105B (/v2/chat/completions) — JSON extraction check
"""
import os, sys, json, time, base64
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError

def load_env():
    env_path = Path(__file__).parent / ".env"
    if env_path.exists():
        for line in env_path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip().strip('"').strip("'"))

load_env()
API_KEY = os.environ.get("SARVAM_API_KEY", "").strip()
if not API_KEY:
    print("ERROR: SARVAM_API_KEY not found in environment or .env file.")
    print("Run: cp .env.example .env  and add SARVAM_API_KEY=... locally.")
    sys.exit(1)

MODEL = os.environ.get("SARVAM_TTS_MODEL", "bulbul:v4-pro")
SPEAKER = os.environ.get("SARVAM_TTS_SPEAKER", "roopa_hi_companion")
LANG = os.environ.get("SARVAM_TTS_LANGUAGE", "hi-IN")
TEXT = "<happy>नमस्ते आशा दीदी!</happy> आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया एक बार जाँच लें।"

def call_json(url, payload, headers, timeout=90):
    t0 = time.time()
    req = Request(url, data=json.dumps(payload).encode("utf-8"), headers=headers, method="POST")
    try:
        with urlopen(req, timeout=timeout) as resp:
            raw = resp.read()
            return resp.status, dict(resp.headers), raw, int((time.time() - t0) * 1000)
    except HTTPError as e:
        return e.code, dict(e.headers), e.read(), int((time.time() - t0) * 1000)
    except URLError as e:
        return 0, {}, str(e).encode("utf-8"), int((time.time() - t0) * 1000)

print("=== 1. Bulbul v4 Pro REST Smoke Test ===")
st, hdrs, raw, ms = call_json(
    "https://api.sarvam.ai/text-to-speech",
    {
        "text": TEXT,
        "language_code": LANG,
        "model": MODEL,
        "speaker": SPEAKER,
        "speech_sample_rate": 22050,
        "output_audio_codec": "wav",
    },
    {"api-subscription-key": API_KEY, "Content-Type": "application/json"},
    timeout=90,
)
print(f"HTTP {st} ({ms} ms)")
if st == 200:
    data = json.loads(raw.decode("utf-8"))
    print("request_id:", data.get("request_id"))
    print("warnings:", data.get("warnings"))
    audio_b64 = (data.get("audios") or [""])[0]
    out_wav = Path("smoke_bulbul_v4_pro.wav")
    out_wav.write_bytes(base64.b64decode(audio_b64))
    print(f"PASS — saved {out_wav} ({out_wav.stat().st_size} bytes)")
elif st == 422:
    print("ENTITLEMENT NEEDED (HTTP 422): Your key is valid, but bulbul:v4-pro is not enabled on your account yet.")
    print("Details:", raw.decode("utf-8", errors="ignore")[:300])
elif st == 403:
    print("AUTH FAILED (HTTP 403): Check SARVAM_API_KEY.")
else:
    print("FAILED:", raw.decode("utf-8", errors="ignore")[:400])

print("\n=== 2. Bulbul v4 Pro HTTP Stream Smoke Test ===")
st2, hdrs2, raw2, ms2 = call_json(
    "https://api.sarvam.ai/text-to-speech/stream",
    {
        "text": "आपकी विज़िट सुरक्षित हो गई है।",
        "language_code": LANG,
        "model": MODEL,
        "speaker": SPEAKER,
        "speech_sample_rate": 22050,
        "output_audio_codec": "mp3",
    },
    {"api-subscription-key": API_KEY, "Content-Type": "application/json"},
    timeout=90,
)
print(f"HTTP {st2} ({ms2} ms) | x-tts-warnings: {hdrs2.get('x-tts-warnings')}")
if st2 == 200 and len(raw2) > 100:
    Path("smoke_bulbul_v4_pro_stream.mp3").write_bytes(raw2)
    print(f"PASS — saved smoke_bulbul_v4_pro_stream.mp3 ({len(raw2)} bytes)")
else:
    print("INFO — HTTP streaming not enabled or returned:", raw2.decode("utf-8", errors="ignore")[:240])

print("\n=== 3. Sarvam-105B Extraction Smoke Test ===")
st3, _, raw3, ms3 = call_json(
    "https://api.sarvam.ai/v2/chat/completions",
    {
        "model": "sarvam-105b",
        "temperature": 0,
        "max_tokens": 512,
        "response_format": {"type": "json_object"},
        "messages": [
            {"role": "system", "content": "Extract JSON with keys beneficiaryName, bpSys, bpDia only."},
            {"role": "user", "content": "Aaj Pooja Verma ka BP 120 by 80 tha."}
        ]
    },
    {"api-subscription-key": API_KEY, "Authorization": f"Bearer {API_KEY}", "Content-Type": "application/json"},
    timeout=30,
)
print(f"HTTP {st3} ({ms3} ms)")
if st3 == 200:
    d3 = json.loads(raw3.decode("utf-8"))
    print("PASS — content:", d3["choices"][0]["message"]["content"])
else:
    print("FAILED:", raw3.decode("utf-8", errors="ignore")[:300])
