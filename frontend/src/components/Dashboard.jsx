import { useEffect, useState } from 'react'
import {
  Mic, AlertTriangle, ClipboardCheck, Syringe, Search,
  Users, Sparkles, UserPlus, Trash2, Baby, Heart, X,
  Radio, Volume2, ShieldCheck, Layers, Languages, Camera
} from 'lucide-react'
import { api } from '../api.js'
import { soundFx } from '../utils/soundFx.js'

function timeOfDayHindi() {
  const h = new Date().getHours()
  if (h < 12) return 'Suprabhat'
  if (h < 17) return 'Namaste'
  return 'Shubh sandhya'
}

export default function Dashboard({ refreshKey, config, onStartVisit, onOpenTab, onOpenHistory, onDataChanged }) {
  const [due, setDue] = useState(null)
  const [highRisk, setHighRisk] = useState(null)
  const [visits, setVisits] = useState(null)
  const [audit, setAudit] = useState([])
  const [search, setSearch] = useState('')
  const [beneficiaries, setBeneficiaries] = useState([])
  const [showAdd, setShowAdd] = useState(false)
  const [newPerson, setNewPerson] = useState({
    name: '', type: 'PREGNANT', village: '', age: '', gender: 'F', motherId: ''
  })
  const [savingPerson, setSavingPerson] = useState(false)
  const [formErr, setFormErr] = useState(null)

  const loadData = () => {
    api.due().then(setDue).catch(() => setDue([]))
    api.highRisk().then(setHighRisk).catch(() => setHighRisk([]))
    api.audit().then(setAudit).catch(() => setAudit([]))
    api.visits().then(setVisits).catch(() => setVisits([]))
    api.beneficiaries().then(setBeneficiaries).catch(() => setBeneficiaries([]))
  }

  useEffect(() => { loadData() }, [refreshKey])

  if (!due || !highRisk || !visits) return <p className="empty">Dashboard load ho raha hai...</p>

  const today = new Date().toISOString().slice(0, 10)
  const overdue = due.filter((d) => d.status === 'OVERDUE').length
  const dueToday = due.filter((d) => d.status === 'TODAY').length
  const pendingReferrals = visits.filter((v) => v.referred).length
  const completedToday = visits.filter((v) => v.visitDate === today).length

  const mothers = beneficiaries.filter((b) => b.type === 'PREGNANT' || b.type === 'POSTNATAL' || b.type === 'ADULT')
  const childrenByMother = {}
  const unlinkedChildren = []
  beneficiaries.forEach((b) => {
    if (b.motherId) {
      if (!childrenByMother[b.motherId]) childrenByMother[b.motherId] = []
      childrenByMother[b.motherId].push(b)
    } else if (b.type === 'NEWBORN' || b.type === 'CHILD') {
      unlinkedChildren.push(b)
    }
  })

  const q = search.trim().toLowerCase()
  const filteredTop = q
    ? beneficiaries.filter((b) =>
        (b.name || '').toLowerCase().includes(q) || (b.village || '').toLowerCase().includes(q))
    : [...mothers, ...unlinkedChildren]

  const createPerson = async (e) => {
    e.preventDefault()
    if (!newPerson.name.trim()) { setFormErr('Name is required.'); return }
    setSavingPerson(true)
    setFormErr(null)
    try {
      await api.addBeneficiary({
        name: newPerson.name.trim(),
        type: newPerson.type,
        village: newPerson.village.trim() || null,
        age: newPerson.age ? Number(newPerson.age) : null,
        gender: newPerson.gender || null,
        motherId: (newPerson.type === 'NEWBORN' || newPerson.type === 'CHILD') && newPerson.motherId
          ? Number(newPerson.motherId)
          : null
      })
      soundFx.confirmSuccess()
      setNewPerson({ name: '', type: 'PREGNANT', village: '', age: '', gender: 'F', motherId: '' })
      setShowAdd(false)
      loadData()
      onDataChanged?.()
    } catch (err) {
      soundFx.errorSoft()
      setFormErr(err.message)
    } finally {
      setSavingPerson(false)
    }
  }

  const removePerson = async (b) => {
    if (!window.confirm(`Delete ${b.name} and their visits from the database?`)) return
    soundFx.tap()
    await api.deleteBeneficiary(b.id)
    loadData()
    onDataChanged?.()
  }

  return (
    <>
      <p className="greeting">
        {timeOfDayHindi()}! <strong>{beneficiaries.length}</strong> registered · <strong>{due.length}</strong> due follow-ups.
      </p>

      <button type="button" className="start-visit-cta" onClick={onStartVisit}>
        <span className="icon-circle"><Mic size={24} /></span>
        <span>
          <div className="label">Visit bolkar record karein</div>
          <div className="sub">New people &amp; mother-child links auto-register via Saaras v4 + 105B</div>
        </span>
      </button>

      <button type="button" className="lab-launch-cta" onClick={() => onOpenTab('lab')}>
        <span className="icon-circle gold"><Sparkles size={22} /></span>
        <span>
          <div className="label">Bulbul v4 Pro Voice Lab <span className="pill-mini">Track 8</span></div>
          <div className="sub">12 expressive tags · A/B/C speaker battle · {config?.voiceModel || 'bulbul:v4-pro'} evaluation &amp; exports</div>
        </span>
      </button>

      <div className="card">
        <div className="row" style={{ justifyContent: 'space-between', marginBottom: 8 }}>
          <h2 style={{ margin: 0 }}>
            <Sparkles size={15} style={{ verticalAlign: '-2px', marginRight: 6 }} />
            Sarvam AI Stack (8 Live Products)
          </h2>
          <span className="pill-mini">Tap to launch</span>
        </div>
        <div className="sarvam-grid">
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('speak', { speakJump: { micMode: 'saaras' } })}>
            <div className="st-head"><Radio size={14} /> <strong>Saaras v4</strong> <span className={`st-dot ${config?.cloudSpeechEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">Code-mixed voice capture + DB keyterms</div>
          </button>
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('speak', { speakJump: { micMode: 'dictate' } })}>
            <div className="st-head"><Mic size={14} /> <strong>Dictate</strong> <span className={`st-dot ${config?.dictateEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">Clean dictation removing fillers &amp; restarts</div>
          </button>
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('speak')}>
            <div className="st-head"><Sparkles size={14} /> <strong>Sarvam-105B</strong> <span className={`st-dot ${config?.sarvamEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">JSON vitals &amp; mother-child separation</div>
          </button>
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('lab', { labSubtab: 'studio' })}>
            <div className="st-head"><Volume2 size={14} /> <strong>Bulbul v4 Pro</strong> <span className={`st-dot ${config?.voiceEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">Expressive TTS · 12 tags · Voice Lab</div>
          </button>
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('speak')}>
            <div className="st-head"><ShieldCheck size={14} /> <strong>Sarvam Prism</strong> <span className={`st-dot ${config?.prismEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">Non-clinical intake guard &amp; split alerts</div>
          </button>
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('lab', { labSubtab: 'tf' })}>
            <div className="st-head"><Layers size={14} /> <strong>Token Factory</strong> <span className={`st-dot ${config?.tokenFactoryEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">Script Coach &amp; 105B vs Flash Arena</div>
          </button>
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('speak')}>
            <div className="st-head"><Languages size={14} /> <strong>Mayura · 10 Langs</strong> <span className={`st-dot ${config?.translateEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">10 Indian languages read-back &amp; handover</div>
          </button>
          <button type="button" className="sarvam-tile" onClick={() => onOpenTab('speak', { speakJump: { scrollTo: 'docAi' } })}>
            <div className="st-head"><Camera size={14} /> <strong>Document AI</strong> <span className={`st-dot ${config?.docAiEnabled ? 'on' : ''}`} /></div>
            <div className="st-sub">Scan paper MCP card / lab slip to Confirm</div>
          </button>
        </div>
      </div>

      <div className="tile-grid">
        <button type="button" className={`tile ${overdue > 0 ? 'urgent' : ''}`} onClick={() => onOpenTab('due')}>
          <span className="tile-number">{overdue}</span>
          <span className="tile-label">Overdue visits</span>
        </button>
        <button type="button" className={`tile ${highRisk.length > 0 ? 'attention' : ''}`} onClick={() => onOpenTab('risk')}>
          <span className="tile-number">{highRisk.length}</span>
          <span className="tile-label">High-priority review</span>
        </button>
        <button type="button" className={`tile ${pendingReferrals > 0 ? 'urgent' : ''}`} onClick={() => onOpenTab('risk')}>
          <span className="tile-number">{pendingReferrals}</span>
          <span className="tile-label">Pending referrals</span>
        </button>
        <button type="button" className="tile good" onClick={() => onOpenTab('claim')}>
          <span className="tile-number">{completedToday}</span>
          <span className="tile-label">Aaj complete hui</span>
        </button>
      </div>

      {/* Real Persistent Household & Family Register */}
      <div className="card">
        <div className="row" style={{ justifyContent: 'space-between', marginBottom: 10 }}>
          <h2 style={{ margin: 0 }}>
            <Users size={16} style={{ verticalAlign: '-3px', marginRight: 6 }} />
            Registered Households ({beneficiaries.length})
          </h2>
          <button type="button" className="chip-sm primary" onClick={() => { soundFx.tap(); setShowAdd((v) => !v) }}>
            {showAdd ? <><X size={13} /> Close</> : <><UserPlus size={13} /> Add Person</>}
          </button>
        </div>

        {showAdd && (
          <form className="add-person-box" onSubmit={createPerson}>
            <div className="fields">
              <div className="full">
                <label>Full Name *</label>
                <input
                  value={newPerson.name}
                  onChange={(e) => setNewPerson({ ...newPerson, name: e.target.value })}
                  placeholder="e.g., Neha Sharma or Vivaan"
                />
              </div>
              <div>
                <label>Category</label>
                <select
                  value={newPerson.type}
                  onChange={(e) => setNewPerson({ ...newPerson, type: e.target.value })}
                >
                  <option value="PREGNANT">Pregnant Woman</option>
                  <option value="POSTNATAL">Postnatal Mother</option>
                  <option value="NEWBORN">Newborn (0–42 days)</option>
                  <option value="CHILD">Young Child</option>
                  <option value="ADULT">Adult</option>
                </select>
              </div>
              <div>
                <label>Village / Locality</label>
                <input
                  value={newPerson.village}
                  onChange={(e) => setNewPerson({ ...newPerson, village: e.target.value })}
                  placeholder="e.g., Rampur"
                />
              </div>
              <div>
                <label>Age (years)</label>
                <input
                  type="number"
                  min="0"
                  max="110"
                  value={newPerson.age}
                  onChange={(e) => setNewPerson({ ...newPerson, age: e.target.value })}
                  placeholder="Optional"
                />
              </div>
              <div>
                <label>Gender</label>
                <select value={newPerson.gender} onChange={(e) => setNewPerson({ ...newPerson, gender: e.target.value })}>
                  <option value="F">Female</option>
                  <option value="M">Male</option>
                  <option value="OTHER">Other</option>
                </select>
              </div>
              {(newPerson.type === 'NEWBORN' || newPerson.type === 'CHILD') && (
                <div className="full">
                  <label>Link to Registered Mother (separate record)</label>
                  <select
                    value={newPerson.motherId}
                    onChange={(e) => setNewPerson({ ...newPerson, motherId: e.target.value })}
                  >
                    <option value="">— Select mother (optional) —</option>
                    {mothers.map((m) => (
                      <option key={m.id} value={m.id}>{m.name} (#{m.id}{m.village ? ` · ${m.village}` : ''})</option>
                    ))}
                  </select>
                </div>
              )}
            </div>
            {formErr && <p className="note" style={{ color: 'var(--stamp)', marginTop: 6 }}>{formErr}</p>}
            <button type="submit" className="action teal" style={{ width: '100%', marginTop: 10 }} disabled={savingPerson}>
              {savingPerson ? 'Saving to database…' : 'Save Beneficiary'}
            </button>
          </form>
        )}

        {beneficiaries.length === 0 ? (
          <div className="empty-register">
            <p style={{ margin: '0 0 8px', fontWeight: 700, color: 'var(--navy)' }}>Database is clean (0 records).</p>
            <p className="note" style={{ margin: '0 0 12px' }}>
              Tap <strong>Visit bolkar record karein</strong> and speak a real visit — ASHA Saathi automatically registers new beneficiaries and links newborns/children to their mother in PostgreSQL.
            </p>
            <button type="button" className="chip-sm primary" onClick={onStartVisit}>
              <Mic size={13} /> Record First Visit by Voice
            </button>
          </div>
        ) : (
          <>
            <div className="search-wrap">
              <Search size={15} className="search-ico" />
              <input
                style={{ paddingLeft: 34 }}
                placeholder="Search registered name or village…"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
            </div>

            <ul className="listing" style={{ marginTop: 8 }}>
              {filteredTop.map((b) => {
                const kids = (!q && childrenByMother[b.id]) ? childrenByMother[b.id] : []
                return (
                  <li key={b.id} style={{ flexDirection: 'column', gap: 8 }}>
                    <div className="row" style={{ width: '100%', justifyContent: 'space-between' }}>
                      <div className="grow">
                        <div className="who">
                          {b.name}
                          <span className={`record-type-pill mini ${b.type === 'NEWBORN' || b.type === 'CHILD' ? 'newborn' : (b.type === 'PREGNANT' || b.type === 'POSTNATAL') ? 'maternal' : 'general'}`} style={{ marginLeft: 6 }}>
                            {b.type === 'NEWBORN' || b.type === 'CHILD' ? <Baby size={10} /> : <Heart size={10} />} {b.type}
                          </span>
                          {b.highRisk && <span className="tag risk" style={{ marginLeft: 6 }}>high-risk</span>}
                        </div>
                        <div className="meta">
                          #{b.id} · {b.village ?? 'village not set'}{b.age != null ? ` · ${b.age}y` : ''} · added {b.createdOn}
                        </div>
                      </div>
                      <div className="row" style={{ gap: 6, flexShrink: 0 }}>
                        <button type="button" className="chip-sm" onClick={() => onOpenHistory(b.id)}>History</button>
                        <button type="button" className="chip-sm" aria-label={`Delete ${b.name}`} onClick={() => removePerson(b)}>
                          <Trash2 size={12} />
                        </button>
                      </div>
                    </div>

                    {kids.length > 0 && (
                      <div className="linked-children-box">
                        {kids.map((c) => (
                          <div key={c.id} className="linked-child-row">
                            <div className="grow">
                              <strong style={{ fontSize: 13.5 }}><Baby size={12} style={{ verticalAlign: '-2px', marginRight: 4 }} />{c.name}</strong>
                              <span className="meta" style={{ marginLeft: 6 }}>({c.type} · #{c.id})</span>
                            </div>
                            <button type="button" className="chip-sm" onClick={() => onOpenHistory(c.id)}>History</button>
                            <button type="button" className="chip-sm" aria-label={`Delete ${c.name}`} onClick={() => removePerson(c)}>
                              <Trash2 size={12} />
                            </button>
                          </div>
                        ))}
                      </div>
                    )}
                  </li>
                )
              })}
            </ul>
          </>
        )}
      </div>

      <div className="card">
        <h2>Aaj ka kaam</h2>
        <div className="row wrap">
          <button type="button" className="chip" onClick={() => onOpenTab('due')}>
            <ClipboardCheck size={13} style={{ verticalAlign: '-2px', marginRight: 4 }} />
            {dueToday} aaj due
          </button>
          <button type="button" className="chip" onClick={() => onOpenTab('due')}>
            <Syringe size={13} style={{ verticalAlign: '-2px', marginRight: 4 }} />
            Immunization schedule
          </button>
          <button type="button" className="chip" onClick={() => onOpenTab('risk')}>
            <AlertTriangle size={13} style={{ verticalAlign: '-2px', marginRight: 4 }} />
            {highRisk.length} high-risk
          </button>
        </div>
      </div>

      <div className="card">
        <h2>Recent activity</h2>
        {audit.length === 0 ? (
          <p className="empty">No visits recorded yet. Speak your first visit to populate the audit log.</p>
        ) : (
          <ul className="listing">
            {audit.slice(0, 8).map((a) => (
              <li key={a.id}>
                <div className="grow">
                  <div className="who">{a.action.replaceAll('_', ' ').toLowerCase()}</div>
                  <div className="meta">{a.detail}</div>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>
    </>
  )
}
