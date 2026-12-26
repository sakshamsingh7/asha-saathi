from pathlib import Path
import sys

root = Path(__file__).parent
checks = []
def check(name, ok): checks.append((name, bool(ok)))

cfg = (root / 'backend/src/main/resources/application.yml').read_text(encoding='utf-8')
api_c = (root / 'backend/src/main/java/in/ashasaathi/web/ApiController.java').read_text(encoding='utf-8')

check('Zero SeedData / Demo files', not (root / 'backend/src/main/java/in/ashasaathi/config/SeedData.java').exists())
check('PostgreSQL + Render Blueprint + start.sh', (root / 'start.sh').exists() and 'fromDatabase:' in (root / 'render.yaml').read_text(encoding='utf-8'))
check('1. Saaras v4 STT wired', 'saaras:v4' in cfg and '/transcribe' in api_c)
check('2. Sarvam-105B + Mother-ID hijack guard', 'sarvam-105b' in cfg and 'detached-from-mother' in (root / 'backend/src/main/java/in/ashasaathi/service/ExtractionService.java').read_text(encoding='utf-8'))
check('3. Bulbul v4 Pro + Voice Lab wired', 'bulbul:v4-pro' in cfg and '/bulbul/compare' in api_c)
check('4. Sarvam Prism (/v2/systemone) wired', 'https://api.sarvam.ai/v2/systemone' in (root / 'backend/src/main/java/in/ashasaathi/service/SarvamPrismService.java').read_text(encoding='utf-8') and '/prism/route' in api_c)
check('5. Token Factory (deepseekv4.1-flash-1214) wired', 'deepseekv4.1-flash-1214' in cfg and '/token-factory/coach' in api_c and '/token-factory/arena' in api_c)
check('6. Mayura Translate + 10 Indian Languages wired', 'mayura:v1' in cfg and '/translate' in api_c and 'od-IN' in api_c)
check('7. Dictate (/v2/dictate) wired', 'dictate-v1-2026-11-05' in cfg and '/dictate' in api_c)
check('8. Document AI (sarvam-vision-v1) wired', 'sarvam-vision-v1' in cfg and '/doc-ai/extract' in api_c)
check('PREGNANT -> POSTNATAL lifecycle transition', 'MOTHER_DELIVERY_RECORDED' in (root / 'backend/src/main/java/in/ashasaathi/service/VisitService.java').read_text(encoding='utf-8'))
check('Dynamic multi-digit weightKg parser (no 58->8 truncation)', 'extractWeightKg' in (root / 'backend/src/main/java/in/ashasaathi/service/VoiceParser.java').read_text(encoding='utf-8') and r'\d{1,3}' in (root / 'backend/src/main/java/in/ashasaathi/service/VoiceParser.java').read_text(encoding='utf-8'))
check('JUnit 5 test suite & Track 8 docs present', (root / 'backend/src/test/java/in/ashasaathi/AshaSaathiCoreTests.java').exists() and (root / 'docs/BULBUL_BETA_FEEDBACK.csv').exists())

for name, ok in checks:
    print(('PASS' if ok else 'FAIL') + '  ' + name)
print(f'\n{sum(x[1] for x in checks)}/{len(checks)} final all-in-one checks passed')
sys.exit(0 if all(x[1] for x in checks) else 1)
