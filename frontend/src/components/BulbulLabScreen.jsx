import { useEffect, useMemo, useState } from 'react'
import {
  Sparkles, Sliders, Layers, FileText, Download, Play, CheckCircle2,
  AlertTriangle, Radio, Trash2, Activity, RefreshCw, ShieldCheck
} from 'lucide-react'
import { api } from '../api.js'
import AudioPlayerPro from './AudioPlayerPro.jsx'
import { soundFx } from '../utils/soundFx.js'

const SUBTABS = [
  { id: 'studio', label: 'Studio', icon: Sparkles },
  { id: 'compare', label: 'A/B Compare', icon: Layers },
  { id: 'cases', label: 'Test Suite', icon: FileText },
  { id: 'evals', label: 'Feedback Log', icon: Activity },
  { id: 'tf', label: 'Token Factory', icon: ShieldCheck }
]

const RATING_FIELDS = [
  { key: 'ratingPronunciation', label: 'Pronunciation (names & Hindi)' },
  { key: 'ratingClarity', label: 'Phone-speaker clarity' },
  { key: 'ratingNaturalness', label: 'Naturalness & flow' },
  { key: 'ratingPace', label: 'Pacing & pauses' },
  { key: 'ratingTone', label: 'Tone / tag adherence' },
  { key: 'ratingSuitability', label: 'ASHA field suitability' }
]

const INITIAL_RATINGS = {
  ratingPronunciation: 4,
  ratingClarity: 4,
  ratingNaturalness: 4,
  ratingPace: 4,
  ratingTone: 4,
  ratingSuitability: 4,
  mispronouncedWords: '',
  expectedBehavior: '',
  actualBehavior: '',
  severity: 'minor',
  reproducible: true,
  suggestedFix: ''
}

export default function BulbulLabScreen({ config, initialSubtab, prefillIssue, onClearPrefill }) {
  const [subtab, setSubtab] = useState(initialSubtab || 'studio')

  useEffect(() => { if (initialSubtab) setSubtab(initialSubtab) }, [initialSubtab])
  const [catalog, setCatalog] = useState(null)
  const [runsData, setRunsData] = useState({ summary: null, runs: [] })

  // Studio composer state
  const [text, setText] = useState('आपकी आज की मुलाक़ात का रिकॉर्ड तैयार है। कृपया एक बार जाँच लें। क्या यह जानकारी सही है?')
  const [testCaseId, setTestCaseId] = useState('HI-01')
  const [languageCode, setLanguageCode] = useState('hi-IN')
  const [speaker, setSpeaker] = useState('roopa_hi_companion')
  const [deliveryMode, setDeliveryMode] = useState('rest')
  const [pace, setPace] = useState(1.0)
  const [pitch, setPitch] = useState(0.0)
  const [loudness, setLoudness] = useState(1.0)
  const [sampleRate, setSampleRate] = useState(22050)
  const [codec, setCodec] = useState('wav')
  const [dictId, setDictId] = useState('')
  const [autoChunk, setAutoChunk] = useState(true)
  const [showAcoustic, setShowAcoustic] = useState(false)

  // Validation & generation results
  const [tagCheck, setTagCheck] = useState(null)
  const [takes, setTakes] = useState([])
  const [activeTakeIdx, setActiveTakeIdx] = useState(0)
  const [busy, setBusy] = useState(false)

  // Day 2: Token Factory Script Coach & Extraction Arena
  const [tfModel, setTfModel] = useState('deepseekv4.1-flash-1214')
  const [coachInput, setCoachInput] = useState('Neha Sharma ka 7va mahina hai, BP 126/82 aur vajan 58 kilo. Record check kar lijiye.')
  const [coachTone, setCoachTone] = useState('Warm, calm ASHA field confirmation with gentle <happy> greeting')
  const [coachResult, setCoachResult] = useState(null)
  const [coachBusy, setCoachBusy] = useState(false)
  const [arenaInput, setArenaInput] = useState('Rampur ki Neha Sharma ne 3 din pehle hospital mein bete Vivaan ko janm diya, vajan 2.9 kg')
  const [arenaResult, setArenaResult] = useState(null)
  const [arenaBusy, setArenaBusy] = useState(false)

  const runCoach = async () => {
    setCoachBusy(true); setCoachResult(null)
    try {
      const res = await api.tokenFactoryCoach(coachInput, coachTone, tfModel)
      setCoachResult(res)
      if (res?.ok) soundFx.aiReady()
      else soundFx.errorSoft()
    } catch (e) {
      setCoachResult({ ok: false, error: e.message })
    } finally {
      setCoachBusy(false)
    }
  }

  const runArena = async () => {
    setArenaBusy(true); setArenaResult(null)
    try {
      const res = await api.tokenFactoryArena(arenaInput, 'hi-IN', tfModel)
      setArenaResult(res)
      if (res?.ok) soundFx.aiReady()
      else soundFx.errorSoft()
    } catch (e) {
      setArenaResult({ ok: false, error: e.message })
    } finally {
      setArenaBusy(false)
    }
  }

  // Compare state
  const [compareSpeakers, setCompareSpeakers] = useState([
    'roopa_hi_companion',
    'aparna_hi_customer',
    'aarti_hi_customer'
  ])
  const [compareResults, setCompareResults] = useState([])
  const [comparing, setComparing] = useState(false)

  // Smoke test
  const [smokeResult, setSmokeResult] = useState(null)
  const [smoking, setSmoking] = useState(false)

  // Rating / issue form for saving a run
  const [ratingForm, setRatingForm] = useState(INITIAL_RATINGS)
  const [savingRun, setSavingRun] = useState(false)
  const [toast, setToast] = useState(null)

  const showToast = (msg) => {
    setToast(msg)
    setTimeout(() => setToast(null), 3200)
  }

  const loadRuns = () => {
    api.bulbulRuns().then(setRunsData).catch(() => {})
  }

  useEffect(() => {
    api.bulbulCatalog().then((cat) => {
      setCatalog(cat)
      if (cat?.defaultSpeaker) setSpeaker(cat.defaultSpeaker)
      if (cat?.defaultLanguage) setLanguageCode(cat.defaultLanguage)
    }).catch(() => {})
    loadRuns()
  }, [])

  // Handle "Report Issue" jump from SpeakScreen/ConfirmCard
  useEffect(() => {
    if (!prefillIssue) return
    if (prefillIssue.text) setText(prefillIssue.text)
    if (prefillIssue.speaker) setSpeaker(prefillIssue.speaker)
    if (prefillIssue.languageCode) setLanguageCode(prefillIssue.languageCode)
    if (prefillIssue.result) {
      setTakes([prefillIssue.result])
      setActiveTakeIdx(0)
    }
    setSubtab('studio')
    showToast('Audio loaded into Bulbul Beta Lab — rate it or log an issue below.')
    onClearPrefill?.()
  }, [prefillIssue, onClearPrefill])

  // Debounced live tag & 500-char chunk inspection (zero API credit cost)
  useEffect(() => {
    const t = setTimeout(() => {
      api.bulbulValidateTags(text).then(setTagCheck).catch(() => {})
    }, 180)
    return () => clearTimeout(t)
  }, [text])

  const allVoices = useMemo(() => {
    if (!catalog?.voiceGroups) return []
    return catalog.voiceGroups.flatMap((g) => g.voices.map((v) => ({ ...v, group: g.group })))
  }, [catalog])

  const insertTag = (tag) => {
    soundFx.tap()
    setText((prev) => {
      const trimmed = prev.trim()
      if (tag.startsWith('<') && !tag.startsWith('</')) {
        return `${tag}${trimmed}`
      }
      return `${trimmed}${trimmed ? ' ' : ''}${tag}`
    })
  }

  const runSynthesize = async (asNewTake = false) => {
    if (!text.trim()) return
    soundFx.tap()
    setBusy(true)
    try {
      const res = await api.bulbulSynthesize({
        text,
        languageCode,
        speaker,
        deliveryMode,
        pace: Number(pace),
        pitch: Number(pitch),
        loudness: Number(loudness),
        sampleRate: Number(sampleRate),
        codec,
        dictId: dictId.trim() || null,
        autoChunk
      })
      if (res.ok) soundFx.aiReady()
      else soundFx.errorSoft()

      setTakes((prev) => {
        const next = asNewTake ? [...prev, res] : [res]
        setActiveTakeIdx(next.length - 1)
        return next
      })
    } catch (e) {
      soundFx.errorSoft()
      setTakes([{ ok: false, errorCode: 'NETWORK_ERROR', error: e.message }])
      setActiveTakeIdx(0)
    } finally {
      setBusy(false)
    }
  }

  const runCompare = async () => {
    if (!text.trim()) return
    soundFx.tap()
    setComparing(true)
    try {
      const data = await api.bulbulCompare({
        text,
        languageCode,
        speakers: compareSpeakers.filter(Boolean),
        pace: Number(pace),
        pitch: Number(pitch),
        loudness: Number(loudness),
        sampleRate: Number(sampleRate),
        codec,
        deliveryMode
      })
      setCompareResults(data.comparisons || [])
      soundFx.aiReady()
    } catch (e) {
      soundFx.errorSoft()
      showToast('Comparison failed: ' + e.message)
    } finally {
      setComparing(false)
    }
  }

  const runSmokeTest = async () => {
    soundFx.tap()
    setSmoking(true)
    try {
      const res = await api.bulbulSmokeTest({ speaker, languageCode, deliveryMode })
      setSmokeResult(res)
      if (res.ok) soundFx.confirmSuccess()
      else soundFx.errorSoft()
    } catch (e) {
      soundFx.errorSoft()
      setSmokeResult({ ok: false, errorCode: 'NETWORK_ERROR', error: e.message })
    } finally {
      setSmoking(false)
    }
  }

  const saveEvaluation = async (targetResult = null, overrideSpeaker = null) => {
    const res = targetResult || takes[activeTakeIdx]
    if (!res) {
      showToast('Generate an audio clip first before logging an evaluation.')
      return
    }
    setSavingRun(true)
    try {
      await api.bulbulSaveRun({
        testCaseId: testCaseId || 'CUSTOM',
        category: subtab,
        model: res.model || config?.voiceModel || 'bulbul:v4-pro',
        speaker: overrideSpeaker || res.speaker || speaker,
        languageCode: res.languageCode || languageCode,
        deliveryMode: res.deliveryMode || deliveryMode,
        inputText: text,
        charCount: res.charCount || text.length,
        chunkCount: res.chunkCount || 1,
        emotionTagsUsed: (res.emotionTagsDetected || []).join(', '),
        soundTagsUsed: (res.soundTagsDetected || []).join(', '),
        pace: Number(pace),
        pitch: Number(pitch),
        loudness: Number(loudness),
        sampleRate: res.sampleRate || Number(sampleRate),
        codec: res.codec || codec,
        dictId: dictId.trim() || null,
        ok: !!res.ok,
        httpStatus: res.httpStatus ?? (res.ok ? 200 : null),
        errorCode: res.errorCode || null,
        errorMessage: res.error || null,
        requestId: res.requestId || null,
        warningsJson: res.warnings?.length ? JSON.stringify(res.warnings) : null,
        latencyMs: res.latencyMs || 0,
        ...ratingForm
      })
      soundFx.confirmSuccess()
      loadRuns()
      showToast('Evaluation saved to Track 8 feedback log!')
      setRatingForm((f) => ({
        ...f,
        mispronouncedWords: '',
        expectedBehavior: '',
        actualBehavior: '',
        suggestedFix: ''
      }))
    } catch (e) {
      soundFx.errorSoft()
      showToast('Could not save evaluation: ' + e.message)
    } finally {
      setSavingRun(false)
    }
  }

  const loadTestCase = (tc, runImmediately = false) => {
    soundFx.tap()
    setTestCaseId(tc.id)
    setText(tc.text)
    setLanguageCode(tc.languageCode)
    setSpeaker(tc.speaker)
    setSubtab('studio')
    if (runImmediately) {
      setTimeout(() => {
        api.bulbulSynthesize({
          text: tc.text,
          languageCode: tc.languageCode,
          speaker: tc.speaker,
          deliveryMode,
          pace: Number(pace),
          pitch: Number(pitch),
          loudness: Number(loudness),
          sampleRate: Number(sampleRate),
          codec,
          autoChunk: true
        }).then((res) => {
          setTakes([res])
          setActiveTakeIdx(0)
          if (res.ok) soundFx.aiReady()
        }).catch(() => {})
      }, 50)
    }
  }

  const currentResult = takes[activeTakeIdx] || null
  const charCount = text.length
  const overLimit = charCount > 500
  const sessionChars = runsData.summary?.totalCharsSynthesized || 0

  return (
    <div className="lab-root">
      {/* Track 8 Hero Strip */}
      <div className="lab-hero">
        <div className="lab-hero-top">
          <div>
            <span className="lab-eyebrow">TRACK 8 · EARLY EXCLUSIVE ACCESS</span>
            <h2>Bulbul v4 Pro Voice Lab</h2>
          </div>
          <button type="button" className="smoke-btn" onClick={runSmokeTest} disabled={smoking}>
            <Radio size={14} className={smoking ? 'spin' : ''} />
            {smoking ? 'Checking…' : 'Check Access'}
          </button>
        </div>
        <p className="lab-hero-sub">
          Expressive Hindi & Indic TTS evaluation harness. Test 12 tags, compare Pro voices side-by-side, inspect request IDs & warnings, and export structured Sarvam feedback.
        </p>

        <div className="lab-kpi-strip">
          <div className="lab-kpi">
            <span>Model</span>
            <strong>{config?.voiceModel || 'bulbul:v4-pro'}</strong>
          </div>
          <div className="lab-kpi">
            <span>Recorded Runs</span>
            <strong>{runsData.summary?.totalRuns ?? 0}</strong>
          </div>
          <div className="lab-kpi">
            <span>Avg Latency</span>
            <strong>{runsData.summary?.avgLatencyMs ? `${runsData.summary.avgLatencyMs}ms` : '—'}</strong>
          </div>
          <div className="lab-kpi">
            <span>Chars Tested (1,100 Cr Pool)</span>
            <strong>{sessionChars.toLocaleString()} ch</strong>
          </div>
        </div>
      </div>

      {toast && <div className="toast-pill">{toast}</div>}

      {/* Smoke Test Diagnostic Result */}
      {smokeResult && (
        <div className={`card ${smokeResult.ok ? 'card-teal-outline' : 'card-red-outline'}`}>
          <div className="row" style={{ justifyContent: 'space-between' }}>
            <strong style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              {smokeResult.ok
                ? <><CheckCircle2 size={16} color="var(--teal)" /> Bulbul v4 Pro Entitlement Verified</>
                : <><AlertTriangle size={16} color="var(--stamp)" /> Access Check: {smokeResult.errorCode || 'Failed'}</>}
            </strong>
            <button type="button" className="chip-sm" onClick={() => setSmokeResult(null)}>Dismiss</button>
          </div>
          {smokeResult.ok ? (
            <div style={{ marginTop: 10 }}>
              <AudioPlayerPro result={smokeResult} title="Live Smoke Test Clip" compact />
            </div>
          ) : (
            <p className="note" style={{ marginTop: 6, color: 'var(--stamp)' }}>{smokeResult.error}</p>
          )}
        </div>
      )}

      {/* Mobile-friendly scrollable sub-tabs */}
      <div className="subtab-bar" role="tablist">
        {SUBTABS.map((t) => {
          const Icon = t.icon
          return (
            <button
              key={t.id}
              type="button"
              role="tab"
              aria-selected={subtab === t.id}
              className="subtab-btn"
              onClick={() => { soundFx.tap(); setSubtab(t.id) }}
            >
              <Icon size={15} />
              <span>{t.label}</span>
              {t.id === 'evals' && (runsData.runs?.length > 0) && (
                <span className="badge-count">{runsData.runs.length}</span>
              )}
            </button>
          )
        })}
      </div>

      {/* ==================== SUBTAB 1: STUDIO ==================== */}
      {subtab === 'studio' && (
        <>
          <div className="card">
            <div className="row" style={{ justifyContent: 'space-between', marginBottom: 8 }}>
              <h3 style={{ margin: 0 }}>Script & 12-Tag Composer</h3>
              <span className={`char-pill ${overLimit ? 'over' : charCount > 440 ? 'warn' : ''}`}>
                {charCount} / 500 chars {overLimit ? `(${tagCheck?.chunkCount || 2} chunks)` : ''}
              </span>
            </div>

            <textarea
              className="lab-textarea"
              value={text}
              onChange={(e) => setText(e.target.value)}
              placeholder="Write Hindi in Devanagari (native script) for best Bulbul v4 Pro pronunciation…"
            />

            {/* 12 Official Tags Strip */}
            <div className="tag-section">
              <div className="tag-label">Emotion tags (place before sentence; close early with &lt;/tag&gt;)</div>
              <div className="tag-rail">
                {(catalog?.emotionTags || []).map((t) => (
                  <button
                    key={t.tag}
                    type="button"
                    className="tag-pill emotion"
                    title={t.use}
                    onClick={() => insertTag(t.tag)}
                  >
                    {t.tag}
                  </button>
                ))}
                <button type="button" className="tag-pill close" onClick={() => insertTag('</happy>')}>&lt;/happy&gt;</button>
                <button type="button" className="tag-pill close" onClick={() => insertTag('</confused>')}>&lt;/confused&gt;</button>
              </div>

              <div className="tag-label" style={{ marginTop: 8 }}>Sound tags (insert at pause — never closed)</div>
              <div className="tag-rail">
                {(catalog?.soundTags || []).map((t) => (
                  <button
                    key={t.tag}
                    type="button"
                    className="tag-pill sound"
                    title={t.use}
                    onClick={() => insertTag(t.tag)}
                  >
                    {t.tag}
                  </button>
                ))}
              </div>
            </div>

            {/* Live Pre-flight Tag Guard */}
            {tagCheck?.warnings?.length > 0 && (
              <div className="warning-box" style={{ marginTop: 10 }}>
                <AlertTriangle size={15} style={{ flexShrink: 0, marginTop: 2 }} />
                <div>
                  <strong>Pre-flight Tag Guard (saves credits):</strong>
                  {tagCheck.warnings.map((w, i) => <div key={i}>• {w}</div>)}
                </div>
              </div>
            )}

            {overLimit && tagCheck?.chunks?.length > 1 && (
              <div className="chunk-preview">
                <div className="row" style={{ justifyContent: 'space-between' }}>
                  <strong>Auto-Chunking Active ({tagCheck.chunks.length} ordered Pro requests)</strong>
                  <label className="inline-toggle">
                    <input type="checkbox" checked={autoChunk} onChange={(e) => setAutoChunk(e.target.checked)} />
                    <span>Auto-split</span>
                  </label>
                </div>
                {tagCheck.chunks.map((c, idx) => (
                  <div key={idx} className="chunk-item">
                    <span>Part {idx + 1} ({c.length} chars):</span> {c.slice(0, 72)}{c.length > 72 ? '…' : ''}
                  </div>
                ))}
              </div>
            )}

            {/* Voice + Language Selectors */}
            <div className="fields" style={{ marginTop: 12 }}>
              <div className="full">
                <label htmlFor="pro-speaker">Bulbul v4 Pro Voice (explicit speaker required)</label>
                <select id="pro-speaker" value={speaker} onChange={(e) => setSpeaker(e.target.value)}>
                  {(catalog?.voiceGroups || []).map((g) => (
                    <optgroup key={g.group} label={g.group}>
                      {g.voices.map((v) => (
                        <option key={v.id} value={v.id}>{v.label} — {v.id}</option>
                      ))}
                    </optgroup>
                  ))}
                </select>
              </div>

              <div>
                <label htmlFor="pro-lang">Language</label>
                <select id="pro-lang" value={languageCode} onChange={(e) => setLanguageCode(e.target.value)}>
                  {(catalog?.languages || [{ code: 'hi-IN', label: 'Hindi (हिन्दी)' }]).map((l) => (
                    <option key={l.code} value={l.code}>{l.label}</option>
                  ))}
                </select>
              </div>

              <div>
                <label htmlFor="pro-mode">Transport</label>
                <select id="pro-mode" value={deliveryMode} onChange={(e) => {
                  const m = e.target.value
                  setDeliveryMode(m)
                  if (m === 'stream') {
                    setCodec('mp3')
                    if (sampleRate > 24000) setSampleRate(22050)
                  } else {
                    setCodec('wav')
                  }
                }}>
                  <option value="rest">REST (/text-to-speech)</option>
                  <option value="stream">HTTP Stream (/stream)</option>
                </select>
              </div>
            </div>

            {/* Collapsible Acoustic Controls */}
            <button
              type="button"
              className="acoustic-toggle"
              onClick={() => setShowAcoustic((v) => !v)}
            >
              <Sliders size={14} />
              <span>Acoustic Controls (pace {pace}x · pitch {pitch} · loudness {loudness} · {codec})</span>
            </button>

            {showAcoustic && (
              <div className="acoustic-panel">
                <div className="slider-row">
                  <label>Pace (0.5 – 2.0): <strong>{pace}x</strong></label>
                  <input type="range" min="0.5" max="2.0" step="0.05" value={pace} onChange={(e) => setPace(Number(e.target.value))} />
                </div>
                <div className="slider-row">
                  <label>Pitch (-0.5 – 0.5, small tweaks): <strong>{pitch}</strong></label>
                  <input type="range" min="-0.5" max="0.5" step="0.05" value={pitch} onChange={(e) => setPitch(Number(e.target.value))} />
                </div>
                <div className="slider-row">
                  <label>Loudness (0.1 – 2.5): <strong>{loudness}</strong></label>
                  <input type="range" min="0.1" max="2.5" step="0.1" value={loudness} onChange={(e) => setLoudness(Number(e.target.value))} />
                </div>
                <div className="fields" style={{ marginTop: 8 }}>
                  <div>
                    <label>Codec</label>
                    <select value={codec} onChange={(e) => setCodec(e.target.value)}>
                      <option value="wav">wav (best editing/stitch)</option>
                      <option value="mp3">mp3</option>
                      <option value="aac">aac</option>
                      <option value="flac">flac</option>
                      <option value="opus">opus (auto 24kHz)</option>
                    </select>
                  </div>
                  <div>
                    <label>Sample Rate (Hz)</label>
                    <select value={sampleRate} onChange={(e) => setSampleRate(Number(e.target.value))}>
                      {(deliveryMode === 'stream' ? [8000, 16000, 22050, 24000] : [8000, 16000, 22050, 24000, 32000, 44100, 48000]).map((sr) => (
                        <option key={sr} value={sr}>{sr} Hz</option>
                      ))}
                    </select>
                  </div>
                  <div className="full">
                    <label>Pronunciation Dictionary ID (dict_id, optional)</label>
                    <input value={dictId} onChange={(e) => setDictId(e.target.value)} placeholder="Optional Sarvam dict_id for brand/village names" />
                  </div>
                </div>
              </div>
            )}

            <div className="row wrap" style={{ marginTop: 14 }}>
              <button
                type="button"
                className="action grow"
                disabled={busy || !text.trim() || tagCheck?.speakableEmpty}
                onClick={() => runSynthesize(false)}
              >
                <Play size={15} />
                {busy ? 'Synthesizing with Bulbul v4 Pro…' : 'Generate Pro Audio'}
              </button>
              {takes.length > 0 && (
                <button
                  type="button"
                  className="action quiet"
                  disabled={busy}
                  onClick={() => runSynthesize(true)}
                  title="Guide best practice: make 2-3 takes of important lines and pick the best"
                >
                  <RefreshCw size={14} /> + Take {takes.length + 1}
                </button>
              )}
            </div>
          </div>

          {/* Multi-Take Switcher & Audio Player */}
          {currentResult && (
            <div className="card">
              {takes.length > 1 && (
                <div className="row wrap" style={{ marginBottom: 10 }}>
                  {takes.map((t, idx) => (
                    <button
                      key={idx}
                      type="button"
                      className="chip"
                      aria-pressed={activeTakeIdx === idx}
                      onClick={() => setActiveTakeIdx(idx)}
                    >
                      Take {idx + 1} {t.ok ? `(${t.latencyMs}ms)` : '(err)'}
                    </button>
                  ))}
                </div>
              )}

              <AudioPlayerPro
                result={currentResult}
                title={`Take ${activeTakeIdx + 1} · ${testCaseId || 'Custom Script'}`}
                onRegenerate={() => runSynthesize(true)}
                regenerating={busy}
              />

              {/* Subjective Human Rating & Structured Issue Reporter */}
              <div className="rating-box">
                <h3>Human Evaluation & Track 8 Feedback</h3>
                <p className="note" style={{ marginTop: 0 }}>
                  Subjective human rubric (1 = poor, 5 = excellent). Saved with exact input, request_id, warnings & latency.
                </p>

                <div className="rating-grid">
                  {RATING_FIELDS.map((rf) => (
                    <div key={rf.key} className="rating-row">
                      <span>{rf.label}</span>
                      <div className="star-pills">
                        {[1, 2, 3, 4, 5].map((n) => (
                          <button
                            key={n}
                            type="button"
                            className={`star-pill ${ratingForm[rf.key] === n ? 'active' : ''}`}
                            onClick={() => setRatingForm((f) => ({ ...f, [rf.key]: n }))}
                          >
                            {n}
                          </button>
                        ))}
                      </div>
                    </div>
                  ))}
                </div>

                <div className="fields" style={{ marginTop: 10 }}>
                  <div className="full">
                    <label>Mispronounced word / acronym / tag issue (exact text)</label>
                    <input
                      value={ratingForm.mispronouncedWords}
                      onChange={(e) => setRatingForm((f) => ({ ...f, mispronouncedWords: e.target.value }))}
                      placeholder="e.g., HBNC read letter-by-letter unevenly, or 'वडगाँव' stress"
                    />
                  </div>
                  <div>
                    <label>Expected behavior</label>
                    <input
                      value={ratingForm.expectedBehavior}
                      onChange={(e) => setRatingForm((f) => ({ ...f, expectedBehavior: e.target.value }))}
                      placeholder="Calm Hindi cadence…"
                    />
                  </div>
                  <div>
                    <label>Actual observed behavior</label>
                    <input
                      value={ratingForm.actualBehavior}
                      onChange={(e) => setRatingForm((f) => ({ ...f, actualBehavior: e.target.value }))}
                      placeholder="What actually happened…"
                    />
                  </div>
                  <div>
                    <label>Severity</label>
                    <select value={ratingForm.severity} onChange={(e) => setRatingForm((f) => ({ ...f, severity: e.target.value }))}>
                      <option value="none">No issue (Great)</option>
                      <option value="minor">Minor</option>
                      <option value="major">Major</option>
                      <option value="blocker">Blocker</option>
                    </select>
                  </div>
                  <div>
                    <label>Suggested improvement</label>
                    <input
                      value={ratingForm.suggestedFix}
                      onChange={(e) => setRatingForm((f) => ({ ...f, suggestedFix: e.target.value }))}
                      placeholder="e.g., Add dict_id for ANC/HBNC"
                    />
                  </div>
                </div>

                <button
                  type="button"
                  className="action teal"
                  style={{ width: '100%', marginTop: 12 }}
                  disabled={savingRun}
                  onClick={() => saveEvaluation(currentResult)}
                >
                  <CheckCircle2 size={15} />
                  {savingRun ? 'Saving evaluation…' : 'Save Evaluation to Track 8 Report'}
                </button>
              </div>
            </div>
          )}
        </>
      )}

      {/* ==================== SUBTAB 2: A/B/C SPEAKER COMPARE ==================== */}
      {subtab === 'compare' && (
        <>
          <div className="card">
            <h3>Side-by-Side Speaker Comparison (Parallel)</h3>
            <p className="note">
              Run the exact same ASHA script across up to 3 Bulbul v4 Pro speakers simultaneously to judge pronunciation, warmth, and phone-speaker clarity.
            </p>
            <textarea
              className="lab-textarea"
              value={text}
              onChange={(e) => setText(e.target.value)}
            />
            <div className="fields" style={{ marginTop: 10 }}>
              {[0, 1, 2].map((idx) => (
                <div key={idx} className={idx === 2 ? 'full' : ''}>
                  <label>Voice {String.fromCharCode(65 + idx)}</label>
                  <select
                    value={compareSpeakers[idx] || ''}
                    onChange={(e) => {
                      const next = [...compareSpeakers]
                      next[idx] = e.target.value
                      setCompareSpeakers(next)
                    }}
                  >
                    {idx === 2 && <option value="">— Optional 3rd voice —</option>}
                    {allVoices.map((v) => (
                      <option key={v.id} value={v.id}>{v.label} ({v.id})</option>
                    ))}
                  </select>
                </div>
              ))}
            </div>
            <button
              type="button"
              className="action"
              style={{ width: '100%', marginTop: 12 }}
              disabled={comparing || !text.trim()}
              onClick={runCompare}
            >
              <Layers size={15} />
              {comparing ? 'Generating parallel clips…' : 'Compare Selected Pro Voices'}
            </button>
          </div>

          {compareResults.map((item, idx) => (
            <div key={item.speaker} className="card">
              <div className="row" style={{ justifyContent: 'space-between', marginBottom: 8 }}>
                <strong>Voice {String.fromCharCode(65 + idx)}: <code>{item.speaker}</code></strong>
                <button
                  type="button"
                  className="chip-sm"
                  onClick={() => saveEvaluation(item.result, item.speaker)}
                >
                  Log this voice
                </button>
              </div>
              <AudioPlayerPro result={item.result} title={item.speaker} compact />
            </div>
          ))}
        </>
      )}

      {/* ==================== SUBTAB 3: 10-CASE ASHA TEST SUITE ==================== */}
      {subtab === 'cases' && (
        <div className="card">
          <h3>Systematic ASHA Track 8 Test Matrix (Synthetic Data Only)</h3>
          <p className="note">
            Covers Hindi read-back, ANC/HBNC code-mixing, village names, numbers, calm reminders, expressive tags, 495-char boundary, &gt;500-char auto-chunking, and Marathi.
          </p>
          <div className="testcase-list">
            {(catalog?.testCases || []).map((tc) => (
              <div key={tc.id} className="testcase-card">
                <div className="row" style={{ justifyContent: 'space-between' }}>
                  <span className="tc-id">{tc.id} · {tc.title}</span>
                  <span className="pill-metric">{tc.languageCode} · {tc.text.length} ch</span>
                </div>
                <p className="tc-script">{tc.text}</p>
                <p className="note" style={{ margin: '4px 0 8px' }}>Focus: {tc.focus} · Default: <code>{tc.speaker}</code></p>
                <div className="row wrap">
                  <button type="button" className="chip-sm" onClick={() => loadTestCase(tc, false)}>
                    Load in Studio
                  </button>
                  <button type="button" className="chip-sm primary" onClick={() => loadTestCase(tc, true)}>
                    <Play size={12} /> Load &amp; Run
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* ==================== SUBTAB 4: FEEDBACK LOG & EXPORTS ==================== */}
      {subtab === 'evals' && (
        <>
          <div className="card">
            <h3>Export Reproducible Track 8 Report</h3>
            <p className="note">
              All metrics are computed strictly from actual recorded runs in this session. Zero synthetic metrics.
            </p>
            <div className="row wrap" style={{ marginTop: 10 }}>
              <a className="action quiet" href="/api/bulbul/export.csv" download style={{ textDecoration: 'none' }}>
                <Download size={14} /> Export CSV
              </a>
              <a className="action quiet" href="/api/bulbul/export.md" download style={{ textDecoration: 'none' }}>
                <Download size={14} /> Export Markdown
              </a>
              <a className="action quiet" href="/api/bulbul/export.json" download style={{ textDecoration: 'none' }}>
                <Download size={14} /> Export JSON
              </a>
            </div>

            {runsData.summary && runsData.summary.totalRuns > 0 && (
              <div className="summary-grid" style={{ marginTop: 14 }}>
                <div className="summary-box">
                  <span>Success Rate</span>
                  <strong>{runsData.summary.successRatePct ?? 0}%</strong>
                </div>
                <div className="summary-box">
                  <span>P50 / P95 Latency</span>
                  <strong>{runsData.summary.p50LatencyMs} / {runsData.summary.p95LatencyMs}ms</strong>
                </div>
                <div className="summary-box">
                  <span>Issues Logged</span>
                  <strong>{runsData.summary.issuesLogged}</strong>
                </div>
                <div className="summary-box">
                  <span>Human Clarity Avg</span>
                  <strong>{runsData.summary.humanRatings?.avgClarity ?? '—'} / 5</strong>
                </div>
              </div>
            )}
          </div>

          <div className="card">
            <h3>Recorded Evaluation Runs ({runsData.runs?.length || 0})</h3>
            {(!runsData.runs || runsData.runs.length === 0) ? (
              <p className="empty">No runs saved yet. Generate a clip in Studio or Test Suite and tap &ldquo;Save Evaluation&rdquo;.</p>
            ) : (
              <ul className="listing">
                {runsData.runs.map((r) => (
                  <li key={r.id}>
                    <div className="grow">
                      <div className="who">
                        #{r.id} · {r.testCaseId} · <code>{r.speaker}</code>
                        <span className={`tag ${r.ok ? 'UPCOMING' : 'OVERDUE'}`} style={{ marginLeft: 6 }}>
                          {r.ok ? `${r.latencyMs}ms` : `FAIL ${r.httpStatus || ''}`}
                        </span>
                      </div>
                      <div className="meta" style={{ marginTop: 3 }}>
                        {r.languageCode} · {r.deliveryMode} · {r.charCount} chars · {r.chunkCount} chunk(s)
                        {r.requestId ? ` · req: ${r.requestId}` : ''}
                      </div>
                      <div className="meta">
                        Human scores (P/C/N/Pa/T/S): <strong>
                          {[r.ratingPronunciation, r.ratingClarity, r.ratingNaturalness, r.ratingPace, r.ratingTone, r.ratingSuitability].map((v) => v ?? '-').join(' / ')}
                        </strong>
                      </div>
                      {r.mispronouncedWords && (
                        <div className="meta" style={{ color: 'var(--stamp)' }}>Issue: {r.mispronouncedWords}</div>
                      )}
                      {r.suggestedFix && (
                        <div className="meta">Fix: {r.suggestedFix}</div>
                      )}
                    </div>
                    <button
                      type="button"
                      className="chip-sm"
                      aria-label="Delete run"
                      onClick={() => api.bulbulDeleteRun(r.id).then(loadRuns)}
                    >
                      <Trash2 size={13} />
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </div>

          <div className="ai-disclosure" style={{ marginBottom: 12 }}>
            <ShieldCheck size={14} />
            <span>Reminder: Use only synthetic beneficiary names during Track 8 beta testing. Never submit real PHI.</span>
          </div>
        </>
      )}
      {/* ==================== SUBTAB 5: TOKEN FACTORY STUDIO ==================== */}
      {subtab === 'tf' && (
        <>
          <div className="card">
            <h3>Token Factory · Expressive Script Coach</h3>
            <p className="note">
              Uses Sarvam Token Factory open-weight models (<code>deepseekv4.1-flash-1214</code> / <code>qwen38-27b</code>) to turn plain notes into valid, &lt;460-char Devanagari TTS scripts.
            </p>
            <div className="fields" style={{ marginBottom: 8 }}>
              <div className="full">
                <label>Token Factory Serverless Model</label>
                <select value={tfModel} onChange={(e) => setTfModel(e.target.value)}>
                  <option value="deepseekv4.1-flash-1214">DeepSeek V4.1 Flash (deepseekv4.1-flash-1214)</option>
                  <option value="qwen38-27b">Qwen 3.8 27B (qwen38-27b)</option>
                  <option value="glm5.3-flash">GLM-5.3 Flash (glm5.3-flash)</option>
                  <option value="gemma4">Gemma 4 31B (gemma4)</option>
                </select>
              </div>
              <div className="full">
                <label>Plain Field Message</label>
                <textarea rows={2} value={coachInput} onChange={(e) => setCoachInput(e.target.value)} />
              </div>
              <div className="full">
                <label>Tone Goal</label>
                <input value={coachTone} onChange={(e) => setCoachTone(e.target.value)} />
              </div>
            </div>
            <button type="button" className="action teal" style={{ width: '100%' }} disabled={coachBusy} onClick={runCoach}>
              <Sparkles size={14} /> {coachBusy ? 'Drafting via Token Factory…' : 'Generate Expressive Script'}
            </button>

            {coachResult && (
              <div className={`banner ${coachResult.ok ? 'teal' : ''}`} style={{ marginTop: 10 }}>
                {coachResult.ok ? (
                  <>
                    <div><strong>{coachResult.model}</strong> ({coachResult.latencyMs}ms · {coachResult.charCount} chars):</div>
                    <p style={{ margin: '6px 0', fontWeight: 600 }}>{coachResult.script}</p>
                    <button
                      type="button"
                      className="chip"
                      onClick={() => {
                        setText(coachResult.script)
                        setSubtab('studio')
                        soundFx.tap()
                      }}
                    >
                      Load into Voice Studio →
                    </button>
                  </>
                ) : (
                  <div>{coachResult.error || 'Token Factory request failed'}</div>
                )}
              </div>
            )}
          </div>

          <div className="card">
            <h3>Model Arena: Sarvam-105B vs Token Factory</h3>
            <p className="note">Side-by-side latency &amp; JSON extraction benchmark on the same Hindi/Hinglish fieldwork utterance.</p>
            <textarea rows={2} value={arenaInput} onChange={(e) => setArenaInput(e.target.value)} />
            <button type="button" className="action" style={{ width: '100%', marginTop: 8 }} disabled={arenaBusy} onClick={runArena}>
              <Layers size={14} /> {arenaBusy ? 'Benchmarking both models…' : 'Run Side-by-Side Benchmark'}
            </button>

            {arenaResult?.ok && (
              <div className="fields" style={{ marginTop: 10 }}>
                <div>
                  <label>Sarvam-105B ({arenaResult.sarvam105b?.latencyMs}ms)</label>
                  <pre style={{ fontSize: 11, overflowX: 'auto', background: 'var(--bg-soft)', padding: 8, borderRadius: 8 }}>
                    {JSON.stringify(arenaResult.sarvam105b?.extracted ?? { error: 'no json' }, null, 2)}
                  </pre>
                </div>
                <div>
                  <label>{arenaResult.tokenFactory?.model} ({arenaResult.tokenFactory?.latencyMs}ms)</label>
                  <pre style={{ fontSize: 11, overflowX: 'auto', background: 'var(--bg-soft)', padding: 8, borderRadius: 8 }}>
                    {JSON.stringify(arenaResult.tokenFactory?.extracted ?? { error: arenaResult.tokenFactory?.error || 'no json' }, null, 2)}
                  </pre>
                </div>
              </div>
            )}
          </div>
        </>
      )}
    </div>
  )
}
