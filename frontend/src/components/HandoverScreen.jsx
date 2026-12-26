import { useEffect, useState } from 'react'
import { X, Printer, Languages } from 'lucide-react'
import { api } from '../api.js'

const INDIAN_LANGS = [
  { code: 'hi-IN', label: 'हिन्दी (Hindi)' },
  { code: 'mr-IN', label: 'मराठी (Marathi)' },
  { code: 'bn-IN', label: 'বাংলা (Bengali)' },
  { code: 'ta-IN', label: 'தமிழ் (Tamil)' },
  { code: 'te-IN', label: 'తెలుగు (Telugu)' },
  { code: 'gu-IN', label: 'ગુજરાતી (Gujarati)' },
  { code: 'kn-IN', label: 'ಕನ್ನಡ (Kannada)' },
  { code: 'ml-IN', label: 'മലയാളം (Malayalam)' },
  { code: 'pa-IN', label: 'ਪੰਜਾਬੀ (Punjabi)' },
  { code: 'od-IN', label: 'ଓଡ଼ିଆ (Odia)' }
]

export default function HandoverScreen({ visitId, onClose }) {
  const [data, setData] = useState(null)
  const [error, setError] = useState(null)
  const [targetLang, setTargetLang] = useState('hi-IN')
  const [translated, setTranslated] = useState(null)
  const [translating, setTranslating] = useState(false)

  useEffect(() => {
    setData(null)
    setTranslated(null)
    api.handover(visitId).then(setData).catch(() => setError(true))
  }, [visitId])

  const translateHandover = async () => {
    if (!data) return
    setTranslating(true)
    const summaryText = [
      `Referral Summary: ${data.beneficiaryName}, Village: ${data.village ?? 'Not recorded'}, Visit: ${data.visitKind} on ${data.visitDate}.`,
      `Status: ${data.referralStatus}.`,
      data.symptoms?.length ? `Symptoms: ${data.symptoms.join(', ')}.` : '',
      data.firedRules?.length ? `Triggered rules: ${data.firedRules.map((r) => r.reason).join('; ')}.` : '',
      data.generatedNote || ''
    ].filter(Boolean).join(' ')
    try {
      const res = await api.translate(summaryText, targetLang, 'en-IN', 'formal')
      setTranslated(res)
    } catch (e) {
      setTranslated({ ok: false, error: e.message })
    } finally {
      setTranslating(false)
    }
  }

  if (error) return <div className="card"><p className="empty">Handover summary nahi bani.</p></div>
  if (!data) return <p className="empty">Taiyar ho raha hai...</p>

  return (
    <>
      <div className="row no-print" style={{ justifyContent: 'space-between', margin: '10px 0' }}>
        <h2 style={{ margin: 0 }}>ANM Handover</h2>
        <div className="row">
          <button type="button" className="action quiet" onClick={() => window.print()}>
            <Printer size={14} style={{ verticalAlign: '-2px', marginRight: 4 }} />Print
          </button>
          <button type="button" className="chip" onClick={onClose}><X size={14} /></button>
        </div>
      </div>

      <div className="card no-print">
        <div className="row wrap" style={{ justifyContent: 'space-between', gap: 8 }}>
          <div className="grow">
            <label htmlFor="handover-lang"><Languages size={13} /> Translate Handover (Mayura · 10 Indian Languages)</label>
            <select id="handover-lang" value={targetLang} onChange={(e) => setTargetLang(e.target.value)}>
              {INDIAN_LANGS.map((l) => <option key={l.code} value={l.code}>{l.label}</option>)}
            </select>
          </div>
          <button type="button" className="action teal" style={{ alignSelf: 'flex-end' }} disabled={translating} onClick={translateHandover}>
            {translating ? 'Translating…' : 'Translate'}
          </button>
        </div>
        {translated && (
          <div className={`banner ${translated.ok ? 'teal' : ''}`} style={{ marginTop: 8 }}>
            {translated.ok ? (
              <>
                <div><strong>{translated.model}</strong> ({translated.targetLanguageCode} · {translated.latencyMs}ms):</div>
                <p style={{ margin: '6px 0 0', fontWeight: 600 }}>{translated.translatedText}</p>
              </>
            ) : (
              <div>{translated.error || 'Translation unavailable'}</div>
            )}
          </div>
        )}
      </div>

      <div className="handover-sheet">
        <h2>Referral Summary</h2>
        <div className="kv"><b>Beneficiary</b><span>{data.beneficiaryName}</span></div>
        <div className="kv"><b>Village</b><span>{data.village ?? 'Not recorded'}</span></div>
        <div className="kv"><b>Age</b><span>{data.age ?? 'Not recorded'}</span></div>
        <div className="kv"><b>Visit date</b><span>{String(data.visitDate)}</span></div>
        <div className="kv"><b>Visit type</b><span>{data.visitKind}</span></div>
        <div className="kv"><b>Status</b><span>{data.referralStatus}</span></div>

        <h3>Measurements recorded</h3>
        {Object.keys(data.measurements).length === 0 ? (
          <p className="note">None recorded in this visit.</p>
        ) : (
          Object.entries(data.measurements).map(([k, v]) => (
            <div className="kv" key={k}><b>{k}</b><span>{String(v)}</span></div>
          ))
        )}

        <h3>Symptoms reported</h3>
        <p>{data.symptoms.length ? data.symptoms.join(', ') : 'None recorded.'}</p>

        <h3>Why this was referred</h3>
        {data.firedRules.length === 0 ? (
          <p className="note">No configured rule fired for this visit.</p>
        ) : (
          data.firedRules.map((r, i) => (
            <div key={i} className={`flag ${r.severity}`}>
              <strong>{r.reason}</strong>
              <small>Source: {r.source} · Rules version: {r.rulesVersion}</small>
            </div>
          ))
        )}

        <h3>Missing information</h3>
        <p>{data.missingInformation.length ? data.missingInformation.join(', ') : 'Nothing flagged as missing.'}</p>

        {data.previousVisit && (
          <>
            <h3>Previous visit for context</h3>
            <div className="kv"><b>Date</b><span>{data.previousVisit.date}</span></div>
            <div className="kv"><b>Type</b><span>{data.previousVisit.kind}</span></div>
            <div className="kv"><b>Severity then</b><span>{data.previousVisit.severity}</span></div>
          </>
        )}

        <p className="note" style={{ marginTop: 14 }}>{data.generatedNote}</p>
      </div>
    </>
  )
}
