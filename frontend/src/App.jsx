import { useEffect, useState } from 'react'
import {
  Home, Mic, Sparkles, ClipboardList, AlertTriangle, Wallet,
  Sun, Volume2, VolumeX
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
  const [speakJump, setSpeakJump] = useState(null)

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
      {config && !drill && tab !== 'lab' && (
        <div className={`banner ${config.sarvamEnabled ? 'sarvam' : ''}`}>
          {config.sarvamEnabled
            ? `8 Sarvam AI products live: Saaras v4 · Dictate · Sarvam-105B · ${config.voiceModel || 'bulbul:v4-pro'} · Prism · Token Factory · Mayura (10 Indian langs) · Document AI. Clinical danger flags remain deterministic.`
            : 'SARVAM_API_KEY not configured on backend. Deterministic rules and browser speech fallback active.'}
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
            if (opts?.speakJump) setSpeakJump({ ...opts.speakJump, ts: Date.now() })
            setTab(t)
          }}
          onOpenHistory={(id) => setDrill({ type: 'history', id })}
          onDataChanged={afterSave}
        />
      )}
      {!drill && tab === 'speak' && (
        <SpeakScreen
          config={config}
          jumpAction={speakJump}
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
