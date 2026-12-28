import { useEffect, useState } from 'react'
import {
  Home, Mic, Sparkles, ClipboardList, AlertTriangle, Wallet,
  Sun, Volume2, VolumeX, RefreshCw, Copy, Check, Play
} from 'lucide-react'
import { api } from './api.js'
import { soundFx } from './utils/soundFx.js'
import Dashboard from './components/Dashboard.jsx'
import SpeakScreen from './components/SpeakScreen.jsx'
import BulbulLabScreen from './components/BulbulLabScreen.jsx'
import DueScreen from './components/DueScreen.jsx'
import RiskScreen from './components/RiskScreen.jsx'
import ClaimScreen from './components/ClaimScreen.jsx'
import HistoryScreen from './components/HistoryScreen.jsx'
import HandoverScreen from './components/HandoverScreen.jsx'
import StatusStrip from './components/StatusStrip.jsx'

const TABS = [
  { id: 'home', label: 'Ghar', icon: Home },
  { id: 'speak', label: 'Bolkar', icon: Mic },
  { id: 'lab', label: 'Voice Lab', icon: Sparkles },
  { id: 'due', label: 'Aaj', icon: ClipboardList },
  { id: 'risk', label: 'Risk', icon: AlertTriangle },
  { id: 'claim', label: 'Hisaab', icon: Wallet }
]

const HIGH_RISK_SAMPLES = [
  {
    tag: 'Maternal · Fever + Swelling',
    text: 'Rampur ki Riya Tiwari ko high fever aur peron me soojan hai.'
  },
  {
    tag: 'ANC · Severe BP + Headache',
    text: 'Sitapur ki Kavita Devi ka 7va mahina hai, BP 164/108, vajan 58 kg, sir me tez dard aur dhundhla dikhna hai.'
  },
  {
    tag: 'ANC · Abdominal Pain',
    text: 'Barauli ki Rekha Devi 7 mahine ki garbhvati hain aur unke pet me tez dard ho raha hai.'
  },
  {
    tag: 'Emergency · Chest Pain',
    text: 'Rampur ke Suresh Yadav ko aaj subah se seene me dard aur saans phoolne ki takleef hai.'
  },
  {
    tag: 'ANC · Bleeding Emergency',
    text: 'Barauli ki Pooja Verma 6 mahine ki garbhvati hain aur unhe khoon aana shuru ho gaya hai.'
  },
  {
    tag: 'ANC · Severe Anaemia',
    text: 'Kalyanpur ki Meera Devi ka 8va mahina hai, BP 118/76, Hb 5.8 hai aur chakkar aa raha hai.'
  },
  {
    tag: 'ANC · Fits / Eclampsia',
    text: 'Mohanpur ki Sunita Devi ko garbhavastha mein daura pada hai aur behoshi aa rahi hai.'
  },
  {
    tag: 'HBNC · Newborn Sepsis',
    text: 'Neha Sharma ke 3 din ke navjat bachche ka vajan 2.4 kg hai, doodh nahi pi raha aur badan thanda hai.'
  },
  {
    tag: 'HBNC · Fast Breathing + Jaundice',
    text: 'Aarav 5 din ka navjat shishu hai, saans tez chal rahi hai aur hatheli aur talwe peele hain.'
  },
  {
    tag: 'NCD · High Sugar + BP',
    text: 'Sitapur ki Geeta Devi ka blood sugar 268 aur BP 154/94 aa raha hai.'
  }
]

function buildShuffledOrder(avoidFirst = -1) {
  const order = HIGH_RISK_SAMPLES.map((_, i) => i)
  for (let i = order.length - 1; i > 0; i -= 1) {
    const j = Math.floor(Math.random() * (i + 1))
    ;[order[i], order[j]] = [order[j], order[i]]
  }
  if (order.length > 1 && order[0] === avoidFirst) {
    const swapIdx = 1 + Math.floor(Math.random() * (order.length - 1))
    ;[order[0], order[swapIdx]] = [order[swapIdx], order[0]]
  }
  return order
}

function shortRules(version) {
  if (!version) return '...'
  const parts = version.split('+').map((p) => p.trim()).filter(Boolean)
  if (parts.length <= 1) return version
  return `${parts[0]} +${parts.length - 1} more`
}

export default function App() {
  const [tab, setTab] = useState('home')
  const [config, setConfig] = useState(null)
  const [status, setStatus] = useState(null)
  const [error, setError] = useState(null)
  const [refreshKey, setRefreshKey] = useState(0)
  const [drill, setDrill] = useState(null)
  const [sunlight, setSunlight] = useState(false)
  const [fxOn, setFxOn] = useState(true)
  const [labPrefill, setLabPrefill] = useState(null)
  const [labSubtab, setLabSubtab] = useState('studio')
  const [sampleDeck, setSampleDeck] = useState(() => ({ order: buildShuffledOrder(-1), pos: 0 }))
  const [samplePaused, setSamplePaused] = useState(false)
  const [sampleCopied, setSampleCopied] = useState(false)
  const [speakPrefill, setSpeakPrefill] = useState(null)
  const sampleIdx = sampleDeck.order[sampleDeck.pos] ?? 0

  const loadAll = () => {
    api.config()
      .then((c) => { setConfig(c); setError(null) })
      .catch(() => setError('Server se baat nahi ho payi. Backend chalu hai?'))
    api.status().then(setStatus).catch(() => setStatus(null))
  }

  useEffect(() => { loadAll() }, [])

  useEffect(() => {
    document.documentElement.dataset.theme = sunlight ? 'sunlight' : 'default'
  }, [sunlight])

  const advanceDeck = () => {
    setSampleDeck((prev) => {
      const nextPos = prev.pos + 1
      if (nextPos < prev.order.length) {
        return { order: prev.order, pos: nextPos }
      }
      const lastShown = prev.order[prev.order.length - 1]
      return { order: buildShuffledOrder(lastShown), pos: 0 }
    })
    setSampleCopied(false)
  }

  // Fresh random high-risk guide every time the user opens the Bolkar tab
  useEffect(() => {
    if (tab === 'speak' && !drill) {
      advanceDeck()
    }
  }, [tab, drill])

  useEffect(() => {
    if (samplePaused || tab !== 'speak' || drill) return undefined
    const timer = setInterval(() => {
      advanceDeck()
    }, 9000)
    return () => clearInterval(timer)
  }, [samplePaused, tab, drill])

  const shuffleSample = () => {
    soundFx.tap()
    advanceDeck()
  }

  const copySample = () => {
    const sample = HIGH_RISK_SAMPLES[sampleIdx]
    if (!sample) return
    soundFx.tap()
    navigator.clipboard?.writeText(sample.text).then(() => {
      setSampleCopied(true)
      setTimeout(() => setSampleCopied(false), 2000)
    }).catch(() => {})
  }

  const trySample = () => {
    const sample = HIGH_RISK_SAMPLES[sampleIdx]
    if (!sample) return
    soundFx.tap()
    setDrill(null)
    setTab('speak')
    setSpeakPrefill({ id: Date.now(), text: sample.text })
  }

  const toggleFx = () => {
    const next = !fxOn
    setFxOn(next)
    soundFx.setEnabled(next)
    if (next) soundFx.tap()
  }

  const afterSave = () => { setRefreshKey((k) => k + 1); setError(null) }

  const openReportInLab = (issuePayload) => {
    setLabPrefill(issuePayload)
    setDrill(null)
    setTab('lab')
  }

  return (
    <div className="shell">
      <header className="top">
        <div className="row-top">
          <div className="head-text">
            <div className="brand-line">
              <h1>ASHA Saathi</h1>
              <span className="pro-chip">Bulbul v4 Pro</span>
            </div>
            <p className="tagline">Voice-first fieldwork register · Persistent PostgreSQL</p>
          </div>
          <div className="top-actions">
            <button
              type="button"
              className="icon-pill"
              onClick={toggleFx}
              aria-label={fxOn ? 'Mute UI sound effects' : 'Enable UI sound effects'}
              title={fxOn ? 'Sound cues ON' : 'Sound cues OFF'}
            >
              {fxOn ? <Volume2 size={15} /> : <VolumeX size={15} />}
            </button>
            <button
              type="button"
              className={`icon-pill ${sunlight ? 'active' : ''}`}
              onClick={() => { soundFx.tap(); setSunlight((v) => !v) }}
              aria-label="Toggle outdoor sunlight high-contrast mode"
              title="Sunlight high-contrast mode"
            >
              <Sun size={15} />
            </button>
          </div>
        </div>
        <span className="rules-pill" title={config?.rulesVersion ?? ''}>
          Deterministic Rules: {shortRules(config?.rulesVersion)}
        </span>
      </header>

      <StatusStrip status={status} apiError={error} onRetry={loadAll} />

      <div className="meta-strip">
        <span className="live-db-badge">LIVE PERSISTENT REGISTER · {status?.database || 'PostgreSQL'}</span>
        <span className="meta-note">Worker confirms every record · Not a clinical diagnosis</span>
      </div>

      {error && <div className="banner">{error}</div>}
      {!drill && tab === 'speak' && HIGH_RISK_SAMPLES[sampleIdx] && (
        <div
          className="banner starter-banner"
          onMouseEnter={() => setSamplePaused(true)}
          onMouseLeave={() => setSamplePaused(false)}
          onFocus={() => setSamplePaused(true)}
          onBlur={() => setSamplePaused(false)}
        >
          <div className="starter-head">
            <span className="starter-label">
              <AlertTriangle size={13} style={{ verticalAlign: '-2px', marginRight: 4 }} />
              Try saying (High-Risk Demo {sampleIdx + 1}/{HIGH_RISK_SAMPLES.length})
            </span>
            <span className="starter-tag">{HIGH_RISK_SAMPLES[sampleIdx].tag}</span>
          </div>
          <div className="starter-quote">&ldquo;{HIGH_RISK_SAMPLES[sampleIdx].text}&rdquo;</div>
          <div className="starter-actions">
            <span className="starter-hint">New to the app? Speak this below or tap &ldquo;Try this&rdquo; to trigger a live RED alert.</span>
            <div className="starter-btns">
              <button type="button" className="chip-sm" onClick={shuffleSample} title="Show another high-risk sentence">
                <RefreshCw size={12} /> Shuffle
              </button>
              <button type="button" className="chip-sm" onClick={copySample} title="Copy sentence">
                {sampleCopied ? <><Check size={12} /> Copied</> : <><Copy size={12} /> Copy</>}
              </button>
              <button type="button" className="chip-sm starter-try" onClick={trySample} disabled={!!error}>
                <Play size={12} /> Try this
              </button>
            </div>
          </div>
        </div>
      )}

      {drill?.type === 'history' && (
        <HistoryScreen
          beneficiaryId={drill.id}
          onClose={() => setDrill(null)}
          onOpenHistory={(id) => setDrill({ type: 'history', id })}
          onOpenHandover={(visitId) => setDrill({ type: 'handover', id: visitId })}
          onDataChanged={afterSave}
        />
      )}
      {drill?.type === 'handover' && (
        <HandoverScreen visitId={drill.id} onClose={() => setDrill(null)} />
      )}

      {!drill && tab === 'home' && (
        <Dashboard
          refreshKey={refreshKey}
          config={config}
          onStartVisit={() => { soundFx.tap(); setTab('speak') }}
          onOpenTab={(t, opts) => {
            soundFx.tap()
            if (opts?.labSubtab) setLabSubtab(opts.labSubtab)
            setTab(t)
          }}
          onOpenHistory={(id) => setDrill({ type: 'history', id })}
          onDataChanged={afterSave}
        />
      )}
      {!drill && tab === 'speak' && (
        <SpeakScreen
          config={config}
          prefillSample={speakPrefill}
          onClearPrefillSample={() => setSpeakPrefill(null)}
          onSaved={afterSave}
          onReportAudioIssue={openReportInLab}
        />
      )}
      {!drill && tab === 'lab' && (
        <BulbulLabScreen
          config={config}
          initialSubtab={labSubtab}
          prefillIssue={labPrefill}
          onClearPrefill={() => setLabPrefill(null)}
        />
      )}
      {!drill && tab === 'due' && (
        <DueScreen
          config={config}
          refreshKey={refreshKey}
          onOpenHistory={(id) => setDrill({ type: 'history', id })}
          onDataChanged={afterSave}
        />
      )}
      {!drill && tab === 'risk' && (
        <RiskScreen
          refreshKey={refreshKey}
          onOpenHistory={(id) => setDrill({ type: 'history', id })}
          onDataChanged={afterSave}
        />
      )}
      {!drill && tab === 'claim' && <ClaimScreen refreshKey={refreshKey} />}

      <nav className="tabs" aria-label="Primary navigation">
        {TABS.map((t) => {
          const Icon = t.icon
          const isActive = tab === t.id && !drill
          return (
            <button
              key={t.id}
              type="button"
              onClick={() => { soundFx.tap(); setTab(t.id); setDrill(null) }}
              aria-current={isActive ? 'page' : undefined}
            >
              <span className="nav-icon"><Icon size={18} /></span>
              <span>{t.label}</span>
            </button>
          )
        })}
      </nav>
    </div>
  )
}
