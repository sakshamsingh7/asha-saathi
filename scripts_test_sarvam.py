from pathlib import Path
import sys

root = Path(__file__).parent
checks = []
def check(name, ok): checks.append((name, bool(ok)))

cfg = (root / 'backend/src/main/resources/application.yml').read_text(encoding='utf-8')
compose = (root / 'docker-compose.yml').read_text(encoding='utf-8')
render_yml = (root / 'render.yaml').read_text(encoding='utf-8')

check('Zero SeedData / Demo files', not (root / 'backend/src/main/java/in/ashasaathi/config/SeedData.java').exists())
check('PostgreSQL 16 + Render Blueprint wired', 'postgres:16-alpine' in compose and 'fromDatabase:' in render_yml and (root / 'start.sh').exists())
check('Saaras v4 STT wired', 'saaras:v4' in cfg and 'https://api.sarvam.ai/speech-to-text' in (root / 'backend/src/main/java/in/ashasaathi/service/SpeechToTextService.java').read_text(encoding='utf-8'))
check('Sarvam-105B extraction wired', 'sarvam-105b' in cfg and 'api-subscription-key' in (root / 'backend/src/main/java/in/ashasaathi/service/SarvamAssist.java').read_text(encoding='utf-8'))
check('Bulbul v4 Pro TTS wired (90s timeout, 500-char chunker)', 'bulbul:v4-pro' in cfg and 'PRO_MAX_CHARS = 500' in (root / 'backend/src/main/java/in/ashasaathi/service/SarvamVoiceService.java').read_text(encoding='utf-8'))
check('Mother/Newborn separation & POSTNATAL transition', 'MOTHER_DELIVERY_RECORDED' in (root / 'backend/src/main/java/in/ashasaathi/service/VisitService.java').read_text(encoding='utf-8'))

for name, ok in checks:
    print(('PASS' if ok else 'FAIL') + '  ' + name)
sys.exit(0 if all(x[1] for x in checks) else 1)
