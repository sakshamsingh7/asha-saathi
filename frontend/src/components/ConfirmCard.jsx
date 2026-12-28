import { useEffect, useState } from 'react'
import { Mic as MicIcon, Volume2, Heart, Baby, ShieldCheck, Link2, UserPlus, AlertTriangle, Copy, Check } from 'lucide-react'

const NUM = (v) => (v === '' || v === null || v === undefined ? null : Number(v))
const SRC_LABEL = { rules: 'extracted', sarvam: 'Sarvam-105B', correction: 'corrected', manual: 'manual' }

function SrcBadge({ source }) {
  if (!source) return null
  return <span className={`src-badge ${source}`}>{SRC_LABEL[source] ?? source}</span>
}

const SYMPTOM_LABELS = {
  bleeding: 'khoon aana',
  severe_headache: 'sir dard',
  blurred_vision: 'dhundhla dikhna',
  swelling: 'peron/chehre par soojan',
  fits: 'daura / behoshi',
  high_fever: 'tez bukhar',
  upper_abdomen_pain: 'pet ke upar tez dard',
  breathlessness: 'saans phoolna',
  pallor: 'pilapan',
  dizziness: 'chakkar aana',
  reduced_movement: 'bachche ki halchal kam',
  foul_discharge: 'badboodar paani/sraav',
  not_feeding: 'doodh nahi pi raha',
  weak_cry: 'kamzor rona / sust',
  fast_breathing: 'saans tez / pasli chalna',
  yellow_palms_soles: 'peeliya (peele talwe)',
  pus_skin: 'twacha par phunsi',
  umbilicus_discharge: 'nabhi se paani',
  eye_discharge: 'aankh se paani',
  convulsion: 'bachche ko daura',
  cold_to_touch: 'badan thanda',
  cough_2weeks: 'do hafte se khansi',
  haemoptysis: 'khoon wali khansi',
  weight_loss: 'vajan kam ho raha',
  night_sweats: 'raat ko paseena',
  chest_pain: 'seene / chati mein dard',
  persistent_vomiting: 'lagatar ulti',
  general_urgent_complaint: 'gambhir takleef (ANM review)'
}

const QUICK_MATERNAL_SYMPTOMS = [
  'high_fever', 'swelling', 'severe_headache', 'upper_abdomen_pain', 'chest_pain',
  'blurred_vision', 'bleeding', 'fits', 'persistent_vomiting', 'dizziness', 'breathlessness'
]
const QUICK_NEWBORN_SYMPTOMS = [
  'high_fever', 'not_feeding', 'fast_breathing', 'weak_cry', 'cold_to_touch', 'yellow_palms_soles', 'umbilicus_discharge'
]

export default function ConfirmCard({
  draft, beneficiaries = [], disclaimer,
  onSpeak, onRecheck, onConfirm, onCancel, onCorrect, busy, correcting
}) {
  const [d, setD] = useState(draft)
  const [dirty, setDirty] = useState(false)
  const [copiedSlip, setCopiedSlip] = useState(false)

  useEffect(() => { setD(draft); setDirty(false); setCopiedSlip(false) }, [draft])

  const set = (key, value) => {
    const nextSource = { ...(d.fieldSource ?? {}), [key]: 'manual' }
    setD({ ...d, [key]: value, fieldSource: nextSource })
    setDirty(true)
  }

  const recheck = async (overrideDraft) => {
    const updated = await onRecheck({ ...(overrideDraft || d), edited: true })
    setD(updated)
    setDirty(false)
  }

  const toggleSymptom = async (code) => {
    const current = d.symptoms ?? []
    const next = current.includes(code)
      ? current.filter((x) => x !== code)
      : [...current, code]
    const updatedDraft = {
      ...d,
      symptoms: next,
      edited: true,
      fieldSource: { ...(d.fieldSource ?? {}), symptoms: 'manual' }
    }
    setD(updatedDraft)
    setDirty(false)
    await recheck(updatedDraft)
  }

  const red = d.flags?.filter((f) => f.severity === 'RED') ?? []
  const amber = d.flags?.filter((f) => f.severity === 'AMBER') ?? []
  const blocked = !d.beneficiaryName || !d.beneficiaryName.trim()
  const isChild = d.beneficiaryType === 'NEWBORN' || d.beneficiaryType === 'CHILD' || d.intent === 'HBNC' || d.intent === 'HBYC'
  const isMaternal = d.beneficiaryType === 'PREGNANT' || d.beneficiaryType === 'POSTNATAL' || d.intent === 'ANC'
  const registeredMothers = beneficiaries.filter((b) => b.type === 'PREGNANT' || b.type === 'POSTNATAL' || b.type === 'ADULT')
  const quickChips = isChild ? QUICK_NEWBORN_SYMPTOMS : QUICK_MATERNAL_SYMPTOMS

  const copyEmergencySlip = () => {
    const vitals = [
      d.bpSys && d.bpDia ? `BP ${d.bpSys}/${d.bpDia}` : null,
      d.tempF ? `Temp ${d.tempF}°F` : null,
      d.weightKg ? `Weight ${d.weightKg} kg` : null,
      d.hb ? `Hb ${d.hb} g/dL` : null,
      d.sugar ? `Sugar ${d.sugar} mg/dL` : null
    ].filter(Boolean).join(' | ') || 'Not measured'
    const syms = (d.symptoms ?? []).map((s) => SYMPTOM_LABELS[s] ?? s).join(', ') || 'None'
    const alerts = red.map((f) => `- ${f.en} [${f.source}]`).join('\n')
    const slip = [
      '🚨 ASHA SAATHI — URGENT PHC / 108 REFERRAL SLIP',
      `Patient: ${d.beneficiaryName || 'Unknown'} (${d.beneficiaryType || d.intent})`,
      `Village: ${d.village || 'Not set'} | Visit Date: ${d.visitDate || ''}`,
      `Vitals: ${vitals}`,
      `Symptoms: ${syms}`,
      'RED Danger Flags (MoHFW Rules):',
      alerts,
      'Note: Deterministic decision-support alert (not a diagnosis). Refer immediately to ANM/PHC/FRU.'
    ].join('\n')
    navigator.clipboard?.writeText(slip).then(() => {
      setCopiedSlip(true)
      setTimeout(() => setCopiedSlip(false), 2500)
    }).catch(() => {})
  }

  return (
    <div className="card">
      <div className="row wrap" style={{ justifyContent: 'space-between', marginBottom: 8 }}>
        <h2 style={{ margin: 0 }}>Confirm Record (Worker Review)</h2>
        <div className="row" style={{ gap: 6 }}>
          <span className={`record-type-pill ${d.isNewBeneficiary ? 'new-reg' : 'existing-reg'}`}>
            {d.isNewBeneficiary ? <><UserPlus size={12} /> New Person</> : `Existing #${d.beneficiaryId}`}
          </span>
          <span className={`record-type-pill ${isChild ? 'newborn' : isMaternal ? 'maternal' : 'general'}`}>
            {isChild ? <><Baby size={13} /> {d.beneficiaryType || 'NEWBORN'}</> : isMaternal ? <><Heart size={13} /> Maternal</> : (d.beneficiaryType || 'Adult')}
          </span>
        </div>
      </div>

      {/* Prominent Top RED Emergency Referral Banner (impossible to miss!) */}
      {red.length > 0 && (
        <div className="red-alert-hero" role="alert">
          <div className="row" style={{ justifyContent: 'space-between', alignItems: 'flex-start', gap: 8 }}>
            <div>
              <div className="red-alert-title">
                <AlertTriangle size={16} style={{ verticalAlign: '-3px', marginRight: 5 }} />
                RED DANGER ALERT — TURANT PHC / 108 REFER KIJIYE ({red.length})
              </div>
              {red.map((f) => (
                <div key={f.ruleId} style={{ marginTop: 6 }}>
                  <div style={{ fontWeight: 700, fontSize: 13 }}>{f.hi}</div>
                  <div style={{ fontSize: 11.5, opacity: 0.92 }}>{f.en} · <em>{f.source}</em></div>
                </div>
              ))}
            </div>
          </div>
          <div className="row wrap" style={{ marginTop: 10, gap: 8 }}>
            <button type="button" className="chip-sm" style={{ background: '#fff', color: '#991b1b', fontWeight: 700 }} onClick={copyEmergencySlip}>
              {copiedSlip ? <><Check size={12} /> Referral Slip Copied</> : <><Copy size={12} /> Copy 108 / PHC Referral Slip</>}
            </button>
          </div>
        </div>
      )}

      {red.length === 0 && amber.length > 0 && (
        <div className="flag AMBER" role="alert" style={{ marginBottom: 10 }}>
          <strong>AMBER CAUTION ({amber.length}) — ANM / Follow-up Review Needed</strong>
          {amber.map((f) => (
            <div key={f.ruleId} style={{ marginTop: 4 }}>
              <div>{f.hi}</div>
              <small>{f.en} · {f.source}</small>
            </div>
          ))}
        </div>
      )}

      {d.sarvamUsed && (
        <div className="flag INFO">
          <strong>Sarvam-105B structured extraction applied</strong>
          <small>Danger signs come strictly from deterministic MoHFW rules, never from the LLM.</small>
        </div>
      )}

      {d.motherSeparateNote && (
        <div className="flag AMBER">
          <strong>Mother&apos;s note kept separate from baby record</strong>
          <small>{d.motherSeparateNote} (will save on mother&apos;s profile, not on the baby&apos;s visit)</small>
        </div>
      )}

      <div className="transcript-box">
        <div className="note"><strong>Heard:</strong> &ldquo;{d.rawText}&rdquo;</div>
        {d.readBackDevanagari && (
          <div className="note" style={{ marginTop: 6, color: 'var(--ink)' }}>
            <strong>Bulbul v4 Pro Hindi Read-Back:</strong> {d.readBackDevanagari}
          </div>
        )}
        <div className="note" style={{ marginTop: 4 }}>Extraction confidence: {Math.round((d.confidence || 0) * 100)}%</div>
      </div>

      {d.questions?.length > 0 && (
        <div className="ask">
          <label>Missing fields (kept unknown — never guessed)</label>
          <ul style={{ margin: '0 0 0 18px', padding: 0 }}>
            {d.questions.map((q, i) => <li key={i}>{q}</li>)}
          </ul>
        </div>
      )}

      {d.notes?.length > 0 && d.notes.map((n, i) => (
        <p key={i} className="note">• {n}</p>
      ))}

      {d.historicalNotes?.length > 0 && (
        <div className="banner">
          {d.historicalNotes.map((n, i) => <div key={i}>{n}</div>)}
        </div>
      )}

      <div className="fields">
        <div className="full">
          <label htmlFor="name">Beneficiary Name <SrcBadge source={d.fieldSource?.beneficiaryName} /></label>
          <input id="name" value={d.beneficiaryName ?? ''} onChange={(e) => set('beneficiaryName', e.target.value)} />
        </div>

        <div>
          <label htmlFor="kind">Visit Type <SrcBadge source={d.fieldSource?.intent} /></label>
          <select
            id="kind"
            value={d.intent}
            onChange={(e) => {
              const nextIntent = e.target.value
              const nextType = nextIntent === 'HBNC' ? 'NEWBORN'
                : (nextIntent === 'HBYC' || nextIntent === 'IMMUNIZATION') ? 'CHILD'
                : (nextIntent === 'TB' || nextIntent === 'FP' || nextIntent === 'NCD') ? 'ADULT'
                : 'PREGNANT'
              setD((prev) => ({
                ...prev,
                intent: nextIntent,
                beneficiaryType: nextType,
                pregnancyMonth: (nextType === 'NEWBORN' || nextType === 'CHILD') ? null : prev.pregnancyMonth,
                fieldSource: { ...(prev.fieldSource ?? {}), intent: 'manual' }
              }))
              setDirty(true)
            }}
          >
            <option value="ANC">Antenatal Checkup (ANC)</option>
            <option value="HBNC">Newborn Visit (HBNC)</option>
            <option value="HBYC">Young Child (HBYC)</option>
            <option value="REGISTER">New Registration</option>
            <option value="TB">TB Screening</option>
            <option value="FP">Family Planning</option>
            <option value="NCD">Adult Sugar / BP (NCD)</option>
            <option value="IMMUNIZATION">Immunization</option>
            <option value="OTHER">Other Visit</option>
          </select>
        </div>

        <div>
          <label htmlFor="village">Village / Mohalla <SrcBadge source={d.fieldSource?.village} /></label>
          <input id="village" value={d.village ?? ''} placeholder="Optional" onChange={(e) => set('village', e.target.value)} />
        </div>

        {isChild && (
          <div className="full mother-link-box">
            <label htmlFor="mother-select">
              <Link2 size={13} /> Linked Mother Record (separate row in DB) <SrcBadge source={d.fieldSource?.motherName} />
            </label>
            {registeredMothers.length > 0 && (
              <select
                id="mother-select"
                value={d.motherId ?? ''}
                onChange={(e) => {
                  const val = e.target.value
                  const found = registeredMothers.find((m) => String(m.id) === val)
                  setD((prev) => ({
                    ...prev,
                    motherId: found ? found.id : null,
                    motherName: found ? found.name : prev.motherName,
                    fieldSource: { ...(prev.fieldSource ?? {}), motherName: 'manual' }
                  }))
                  setDirty(true)
                }}
                style={{ marginBottom: 6 }}
              >
                <option value="">— Auto-create / link mother by name below —</option>
                {registeredMothers.map((m) => (
                  <option key={m.id} value={m.id}>{m.name} (#{m.id}{m.village ? ` · ${m.village}` : ''})</option>
                ))}
              </select>
            )}
            <input
              value={d.motherName ?? ''}
              placeholder="Mother's full name (if not registered yet, will auto-create & link)"
              onChange={(e) => {
                setD((prev) => ({
                  ...prev,
                  motherId: null,
                  motherName: e.target.value,
                  fieldSource: { ...(prev.fieldSource ?? {}), motherName: 'manual' }
                }))
                setDirty(true)
              }}
            />
          </div>
        )}

        <div>
          <label htmlFor="date">Visit Date</label>
          <input id="date" type="date" value={d.visitDate ?? ''} onChange={(e) => set('visitDate', e.target.value)} />
        </div>

        {!isChild ? (
          <div>
            <label htmlFor="month">Pregnancy Month <SrcBadge source={d.fieldSource?.pregnancyMonth} /></label>
            <input id="month" type="number" min="1" max="10" value={d.pregnancyMonth ?? ''}
                   onChange={(e) => set('pregnancyMonth', NUM(e.target.value))} />
          </div>
        ) : (
          <div>
            <label htmlFor="day">Child Age (days) <SrcBadge source={d.fieldSource?.scheduleDay} /></label>
            <input id="day" type="number" min="0" value={d.scheduleDay ?? ''}
                   onChange={(e) => set('scheduleDay', NUM(e.target.value))} />
          </div>
        )}

        <div>
          <label htmlFor="sys">BP Systolic <SrcBadge source={d.fieldSource?.bpSys} /></label>
          <input id="sys" type="number" value={d.bpSys ?? ''} onChange={(e) => set('bpSys', NUM(e.target.value))} />
        </div>
        <div>
          <label htmlFor="dia">BP Diastolic <SrcBadge source={d.fieldSource?.bpDia} /></label>
          <input id="dia" type="number" value={d.bpDia ?? ''} onChange={(e) => set('bpDia', NUM(e.target.value))} />
        </div>
        <div>
          <label htmlFor="temp">Temperature (°F) <SrcBadge source={d.fieldSource?.tempF} /></label>
          <input id="temp" type="number" step="0.1" value={d.tempF ?? ''} onChange={(e) => set('tempF', NUM(e.target.value))} />
        </div>
        <div>
          <label htmlFor="wt">Weight (kg) <SrcBadge source={d.fieldSource?.weightKg} /></label>
          <input id="wt" type="number" step="0.1" value={d.weightKg ?? ''} onChange={(e) => set('weightKg', NUM(e.target.value))} />
        </div>
        <div>
          <label htmlFor="hb">Hb (g/dL) <SrcBadge source={d.fieldSource?.hb} /></label>
          <input id="hb" type="number" step="0.1" value={d.hb ?? ''} onChange={(e) => set('hb', NUM(e.target.value))} />
        </div>
        <div>
          <label htmlFor="sugar">Blood Sugar (mg/dL) <SrcBadge source={d.fieldSource?.sugar} /></label>
          <input id="sugar" type="number" value={d.sugar ?? ''} onChange={(e) => set('sugar', NUM(e.target.value))} />
        </div>
      </div>

      <h3>Danger Signs &amp; Symptoms (Tap to add/remove — re-runs rules instantly)</h3>
      <div className="row wrap" style={{ gap: 6 }}>
        {(d.symptoms ?? []).map((s) => (
          <button key={`on-${s}`} type="button" className="chip active-symptom" aria-pressed="true"
                  onClick={() => toggleSymptom(s)}>
            {SYMPTOM_LABELS[s] ?? s} ✕
          </button>
        ))}
        {quickChips.filter((c) => !(d.symptoms ?? []).includes(c)).map((c) => (
          <button key={`add-${c}`} type="button" className="chip"
                  onClick={() => toggleSymptom(c)}>
            + {SYMPTOM_LABELS[c] ?? c}
          </button>
        ))}
      </div>

      {d.flags?.length > 0 && (
        <>
          <h3>Deterministic Rule Checks</h3>
          {d.flags.map((f) => (
            <div key={f.ruleId} className={`flag ${f.severity}`}>
              <strong>{f.hi}</strong>
              <small>{f.en} · {f.source}</small>
            </div>
          ))}
        </>
      )}

      {dirty && (
        <div className="banner">
          You edited a field. Tap <strong>Dobara jaanchiye</strong> so deterministic rules re-run on the updated numbers before saving.
        </div>
      )}

      <div className="row wrap" style={{ marginTop: 12 }}>
        {onCorrect && (
          <button type="button" className="action quiet" onClick={onCorrect} disabled={busy}>
            <MicIcon size={14} /> {correcting ? 'Listening…' : 'Bolkar thik karein'}
          </button>
        )}
        <button type="button" className="action quiet" onClick={() => onSpeak(d.readBackDevanagari || d.readBack)}>
          <Volume2 size={14} /> Bulbul Pro Read-Back
        </button>
        <button type="button" className="action quiet" onClick={() => recheck()} disabled={busy}>Dobara jaanchiye</button>
      </div>

      <div className="row wrap" style={{ marginTop: 10 }}>
        <button
          type="button"
          className={`action grow ${red.length ? 'danger' : ''}`}
          onClick={() => onConfirm({ ...d, edited: dirty || d.edited })}
          disabled={busy || dirty || blocked}
        >
          {red.length ? 'Confirm & Refer to ANM / PHC' : (d.isNewBeneficiary ? 'Register & Save Visit' : 'Haan, Sahi Hai — Save')}
        </button>
        <button type="button" className="action quiet" onClick={onCancel}>Hata dijiye</button>
      </div>

      {blocked && <p className="note">Beneficiary name is required before saving to PostgreSQL.</p>}
      <div className="ai-disclosure" style={{ marginTop: 12 }}>
        <ShieldCheck size={13} />
        <span>{disclaimer || 'Documentation & follow-up assistant only. Never diagnoses or prescribes.'}</span>
      </div>
    </div>
  )
}
