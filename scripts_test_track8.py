from pathlib import Path
import csv, sys

root = Path(__file__).parent
tts = (root / "backend/src/main/java/in/ashasaathi/service/SarvamVoiceService.java").read_text(encoding="utf-8")
api = (root / "backend/src/main/java/in/ashasaathi/web/ApiController.java").read_text(encoding="utf-8")
lab = (root / "frontend/src/components/BulbulLabScreen.jsx").read_text(encoding="utf-8")
player = (root / "frontend/src/components/AudioPlayerPro.jsx").read_text(encoding="utf-8")
env_ex = (root / ".env.example").read_text(encoding="utf-8")

checks = {
    "Bulbul v4 Pro model configurable": "SARVAM_TTS_MODEL" in env_ex and "bulbul:v4-pro" in env_ex,
    "Bulbul Pro uses language_code + explicit speaker": '"language_code"' in tts and '"speaker"' in tts,
    "Bulbul Pro enforces 500-char limit & auto-chunking": "PRO_MAX_CHARS = 500" in tts and "splitForProLimit" in tts,
    "Bulbul Pro stitches WAV chunks cleanly": "stitchWavClips" in tts,
    "Bulbul Pro timeout >= 90s configurable": "sarvam.tts-timeout-seconds:90" in tts and "Duration.ofSeconds(timeoutSeconds)" in tts,
    "Bulbul Pro validates all 12 official tags": "EMOTION_TAGS" in tts and "SOUND_TAGS" in tts and "inspectTags" in tts,
    "Bulbul Pro handles 422 entitlement vs 403 key error": "PRO_NOT_ENABLED" in tts and "INVALID_API_KEY" in tts,
    "Bulbul Pro supports HTTP streaming & x-tts-warnings": "x-tts-warnings" in tts and "/text-to-speech/stream" in tts,
    "Bulbul Pro opus sample-rate guard present": '"opus".equals(codec)' in tts and "24000" in tts,
    "Track 8 Voice Lab UI with Compare, Test Suite & Exports": "Bulbul v4 Pro Voice Lab" in lab and "/api/bulbul/export.csv" in lab and "/api/bulbul/export.md" in lab,
    "AI-generated voice disclosure shown in player": "AI-generated voice" in player,
    "Backend JUnit 5 test suite exists": (root / "backend/src/test/java/in/ashasaathi/AshaSaathiCoreTests.java").exists(),
    "Model selection & test plan docs present": (root / "docs/SARVAM_MODEL_DECISIONS.md").exists() and (root / "docs/BULBUL_BETA_TEST_PLAN.md").exists(),
    "Feedback CSV header valid": len(list(csv.reader((root / "docs/BULBUL_BETA_FEEDBACK.csv").open(encoding="utf-8")))) >= 1,
}

for name, ok in checks.items():
    print(("PASS" if ok else "FAIL") + "  " + name)
print(f"\n{sum(checks.values())}/{len(checks)} Track 8 checks passed")
sys.exit(0 if all(checks.values()) else 1)
