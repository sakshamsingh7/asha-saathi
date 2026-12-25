import { useEffect, useState } from 'react'
import { X, Heart, Baby, Edit3, Trash2, CheckCircle2, Link2 } from 'lucide-react'
import { api } from '../api.js'
import { soundFx } from '../utils/soundFx.js'

const VITAL_LABELS = { bp: 'BP', weightKg: 'Weight (kg)', tempF: 'Temperature (°F)', hb: 'Hb (g/dL)', sugar: 'Sugar (mg/dL)' }

export default function HistoryScreen({ beneficiaryId, onClose, onOpenHistory, onOpenHandover, onDataChanged }) {
  const [data, setData] = useState(null)
  const [allPeople, setAllPeople] = useState([])
  const [error, setError] = useState(null)
  const [editing, setEditing] = useState(false)
  const [form, setForm] = useState({})
  const [saving, setSaving] = useState(false)

  const load = () => {
    setError(null)
    api.history(beneficiaryId)
      .then((res) => {
        setData(res)
        const b = res.beneficiary
        setForm({
          name: b.name ?? '',
          type: b.type ?? 'ADULT',
          village: b.village ?? '',
          age: b.age ?? '',
          gender: b.gender ?? '',
          motherId: b.motherId ?? '',
          householdNotes: b.householdNotes ?? ''
        })
      })
      .catch(() => setError(true))
    api.beneficiaries().then(setAllPeople).catch(() => {})
  }

  useEffect(() => {
    setData(null)
    setEditing(false)
    load()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [beneficiaryId])

  if (error) return <div className="card"><p className="empty">History load nahi ho payi.</p></div>
  if (!data) return <p className="empty">Load ho raha hai...</p>

  const { beneficiary: b, linkedRecords = [], timeline, lastKnown } = data
  const eligibleMothers = allPeople.filter(
    (p) => p.id !== b.id && (p.type === 'PREGNANT' || p.type === 'POSTNATAL' || p.type === 'ADULT')
  )
  const isChild = form.type === 'NEWBORN' || form.type === 'CHILD'

  const saveProfile = async (e) => {
    e.preventDefault()
    setSaving(true)
    try {
      await api.updateBeneficiary(b.id, {
        name: form.name.trim(),
        type: form.type,
        village: form.village.trim() || null,
        age: form.age === '' ? null : Number(form.age),
        gender: form.gender || null,
        motherId: isChild && form.motherId !== '' ? Number(form.motherId) : null,
        householdNotes: form.householdNotes.trim() || null
      })
      soundFx.confirmSuccess()
      setEditing(false)
      load()
      onDataChanged?.()
    } catch {
      soundFx.errorSoft()
    } finally {
      setSaving(false)
    }
  }

  const clearHighRisk = async () => {
    await api.updateBeneficiary(b.id, { highRisk: false })
    soundFx.confirmSuccess()
    load()
    onDataChanged?.()
  }

  const removeVisit = async (visitId) => {
    if (!window.confirm('Delete this visit from PostgreSQL?')) return
    soundFx.tap()
    await api.deleteVisit(visitId)
    load()
    onDataChanged?.()
  }

  return (
    <>
      <div className="card">
        <div className="row" style={{ justifyContent: 'space-between' }}>
          <h2 style={{ margin: 0 }}>{b.name}</h2>
          <div className="row" style={{ gap: 6 }}>
            <button type="button" className="chip-sm" onClick={() => { soundFx.tap(); setEditing((v) => !v) }}>
              <Edit3 size={13} /> {editing ? 'Cancel' : 'Edit'}
            </button>
            <button type="button" className="chip-sm" onClick={onClose}><X size={14} /></button>
          </div>
        </div>

        <p className="note" style={{ marginTop: 6 }}>
          <span className={`record-type-pill mini ${(b.type === 'NEWBORN' || b.type === 'CHILD') ? 'newborn' : (b.type === 'PREGNANT' || b.type === 'POSTNATAL') ? 'maternal' : 'general'}`}>
            {(b.type === 'NEWBORN' || b.type === 'CHILD') ? <Baby size={11} /> : <Heart size={11} />} {b.type}
          </span>
          {' '}· #{b.id} · {b.village ?? 'village not set'}
          {b.age != null ? ` · ${b.age}y` : ''}
          {b.edd && b.type === 'PREGNANT' ? ` · EDD ${b.edd}` : ''}
          {b.birthDate ? ` · DOB ${b.birthDate}` : ''}
          {b.deliveryPlace ? ` · ${b.deliveryPlace}` : ''}
        </p>

        {editing && (
          <form className="add-person-box" style={{ marginTop: 10 }} onSubmit={saveProfile}>
            <div className="fields">
              <div className="full">
                <label>Name</label>
                <input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} required />
              </div>
              <div>
                <label>Category</label>
                <select value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>
                  <option value="PREGNANT">PREGNANT</option>
                  <option value="POSTNATAL">POSTNATAL</option>
                  <option value="NEWBORN">NEWBORN</option>
                  <option value="CHILD">CHILD</option>
                  <option value="ADULT">ADULT</option>
                </select>
              </div>
              <div>
                <label>Village</label>
                <input value={form.village} onChange={(e) => setForm({ ...form, village: e.target.value })} />
              </div>
              <div>
                <label>Age (years)</label>
                <input type="number" min="0" max="110" value={form.age} onChange={(e) => setForm({ ...form, age: e.target.value })} />
              </div>
              <div>
                <label>Gender</label>
                <select value={form.gender} onChange={(e) => setForm({ ...form, gender: e.target.value })}>
                  <option value="">—</option>
                  <option value="F">Female</option>
                  <option value="M">Male</option>
                  <option value="OTHER">Other</option>
                </select>
              </div>
              {isChild && (
                <div className="full">
                  <label><Link2 size={12} /> Linked Mother (separate record)</label>
                  <select value={form.motherId} onChange={(e) => setForm({ ...form, motherId: e.target.value })}>
                    <option value="">— None —</option>
                    {eligibleMothers.map((m) => (
                      <option key={m.id} value={m.id}>{m.name} (#{m.id} · {m.type})</option>
                    ))}
                  </select>
                </div>
              )}
              <div className="full">
                <label>Household / Mother Notes</label>
                <input value={form.householdNotes} onChange={(e) => setForm({ ...form, householdNotes: e.target.value })} />
              </div>
            </div>
            <button type="submit" className="action teal" style={{ width: '100%', marginTop: 10 }} disabled={saving}>
              <CheckCircle2 size={14} /> {saving ? 'Updating…' : 'Save Changes'}
            </button>
          </form>
        )}

        {b.householdNotes && !editing && (
          <div className="banner" style={{ marginTop: 8 }}>
            <strong>Household / Separate Mother Notes:</strong> {b.householdNotes}
          </div>
        )}

        {linkedRecords.length > 0 && (
          <div className="ask" style={{ marginTop: 10 }}>
            <label>Linked separate family records (Mother ↔ Child)</label>
            <div className="row wrap">
              {linkedRecords.map((lr) => (
                <button key={lr.id} type="button" className="chip" onClick={() => onOpenHistory?.(lr.id)}>
                  {lr.name} · {lr.relation}
                </button>
              ))}
            </div>
          </div>
        )}

        {b.highRisk && (
          <div className="flag RED">
            <div className="row" style={{ justifyContent: 'space-between' }}>
              <div>
                <strong>High-risk</strong>
                <small>{b.highRiskReason || 'Danger sign recorded'}</small>
              </div>
              <button type="button" className="chip-sm" onClick={clearHighRisk}>Clear flag</button>
            </div>
          </div>
        )}

        <h3>Last Known Vitals</h3>
        {Object.keys(lastKnown).length === 0 ? (
          <p className="note">No vitals recorded yet.</p>
        ) : (
          <div className="fields">
            {Object.entries(lastKnown).map(([key, v]) => (
              <div key={key}>
                <label>{VITAL_LABELS[key] ?? key}</label>
                <div><strong>{v.value}</strong> <span className="note">({v.date})</span></div>
              </div>
            ))}
          </div>
        )}
      </div>

      <div className="card">
        <h2>Visit Timeline ({timeline.length})</h2>
        {timeline.length === 0 ? (
          <p className="empty">No visits recorded yet.</p>
        ) : (
          timeline.map((v) => (
            <div key={v.id} className="timeline-item" data-severity={v.severity}>
              <div className="row" style={{ justifyContent: 'space-between' }}>
                <div className="who">{v.kind} · {v.visitDate}</div>
                <button type="button" className="chip-sm" aria-label="Delete visit" onClick={() => removeVisit(v.id)}>
                  <Trash2 size={12} />
                </button>
              </div>
              <div className="meta">
                {v.bpSys && `BP ${v.bpSys}/${v.bpDia} `}
                {v.weightKg && `Wt ${v.weightKg}kg `}
                {v.tempF && `Temp ${v.tempF}°F `}
                {v.hb && `Hb ${v.hb} `}
                {v.sugar && `Sugar ${v.sugar} `}
              </div>
              {v.symptoms && <div className="meta">Symptoms: {v.symptoms}</div>}
              {v.rawText && <div className="meta" style={{ fontStyle: 'italic' }}>&ldquo;{v.rawText}&rdquo;</div>}
              {v.referred && (
                <button type="button" className="chip-sm" style={{ marginTop: 6 }} onClick={() => onOpenHandover(v.id)}>
                  Open ANM Handover
                </button>
              )}
            </div>
          ))
        )}
      </div>
    </>
  )
}
