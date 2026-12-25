import { useEffect, useState } from 'react'
import { CheckCircle2 } from 'lucide-react'
import { api } from '../api.js'
import { soundFx } from '../utils/soundFx.js'

const SAMPLE_QUESTIONS = [
  'Kiske ghar jaana hai?',
  'Kitne log register hain?',
  'Kitni high risk hain?',
  'Kaunse referrals pending hain?',
  'Is hafte kitni newborn visits hui?'
]

export default function DueScreen({ refreshKey, onOpenHistory, onDataChanged }) {
  const [items, setItems] = useState(null)
  const [question, setQuestion] = useState('')
  const [answer, setAnswer] = useState(null)
  const [busy, setBusy] = useState(false)
  const [completingKey, setCompletingKey] = useState(null)
  const [hint, setHint] = useState(null)

  const loadDue = () => {
    api.due().then(setItems).catch(() => setItems([]))
  }

  useEffect(() => { loadDue() }, [refreshKey])

  const markDone = async (it) => {
    const key = `${it.beneficiaryId}-${it.task}`
    setCompletingKey(key)
    try {
      await api.completeFollowUp(it.beneficiaryId, it.kind || 'OTHER', it.task)
      soundFx.confirmSuccess()
      loadDue()
      onDataChanged?.()
    } catch {
      soundFx.errorSoft()
    } finally {
      setCompletingKey(null)
    }
  }

  const ask = async (value) => {
    const q = (value ?? question).trim()
    if (!q) {
      setHint('Pehle koi sawaal likhiye ya neeche se chuniye.')
      return
    }
    setHint(null)
    setBusy(true)
    try {
      setAnswer(await api.ask(q))
    } catch {
      setHint('Server se jawab nahi mila. Dobara koshish kijiye.')
    } finally {
      setBusy(false)
    }
  }

  if (!items) return <p className="empty">Suchi aa rahi hai…</p>

  return (
    <>
      <div className="card">
        <h2>Aaj kiske ghar jaana hai</h2>
        <p className="note">
          Calculated live from saved PostgreSQL records &amp; NHM schedules (high-risk &amp; overdue first).
        </p>
        {items.length === 0 ? (
          <p className="empty">Abhi koi follow-up due nahi hai. Nayi visit bolkar darj kijiye.</p>
        ) : (
          <ul className="listing">
            {items.map((it) => {
              const key = `${it.beneficiaryId}-${it.task}`
              return (
                <li key={key}>
                  <div className="grow">
                    <div className="who">
                      <button
                        type="button"
                        className="link-name"
                        onClick={() => onOpenHistory?.(it.beneficiaryId)}
                      >
                        {it.name}
                      </button>
                      {' '}
                      {it.highRisk && <span className="tag risk">high risk</span>}
                    </div>
                    <div className="meta">{it.task} · {it.village ?? 'village not set'}</div>
                    <div className="meta">
                      {it.status === 'OVERDUE' ? `${it.daysLate} din late` : `Due ${it.dueDate}`}
                    </div>
                  </div>
                  <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'flex-end', gap: 6 }}>
                    <span className={`tag ${it.status}`}>
                      {it.status === 'OVERDUE' ? 'late' : it.status === 'TODAY' ? 'aaj' : 'aage'}
                    </span>
                    <button
                      type="button"
                      className="chip-sm"
                      disabled={completingKey === key}
                      onClick={() => markDone(it)}
                    >
                      <CheckCircle2 size={12} /> {completingKey === key ? 'Saving…' : 'Mark done'}
                    </button>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </div>

      <div className="card">
        <h2>Ask Your Register (Hindi / Hinglish / English)</h2>
        <div className="row">
          <input
            className="grow"
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            onKeyDown={(e) => { if (e.key === 'Enter') ask() }}
            placeholder="e.g. Neha ke bachche kaun hain? ya किसके घर जाना है?"
          />
          <button type="button" className="action" onClick={() => ask()} disabled={busy}>
            {busy ? '...' : 'Poochhiye'}
          </button>
        </div>
        <div className="row wrap" style={{ marginTop: 8 }}>
          {SAMPLE_QUESTIONS.map((q) => (
            <button key={q} type="button" className="chip" onClick={() => { soundFx.tap(); setQuestion(q); ask(q) }}>{q}</button>
          ))}
        </div>
        {hint && <p className="note" style={{ color: 'var(--stamp)' }}>{hint}</p>}
        {answer && (
          <div className="banner teal" style={{ marginTop: 10 }}>
            <div>{answer.answer}</div>
            {Array.isArray(answer.records) && (
              <div className="note" style={{ marginTop: 4 }}>
                {answer.records.length} supporting record(s) from PostgreSQL.
              </div>
            )}
          </div>
        )}
        <p className="note">Answers are computed strictly from real saved rows — zero guesses.</p>
      </div>
    </>
  )
}
