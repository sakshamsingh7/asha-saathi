import { useEffect, useState } from 'react'
import { api } from '../api.js'
import { soundFx } from '../utils/soundFx.js'

export default function RiskScreen({ refreshKey, onOpenHistory, onDataChanged }) {
  const [women, setWomen] = useState(null)
  const [trail, setTrail] = useState([])

  const load = () => {
    api.highRisk().then(setWomen).catch(() => setWomen([]))
    api.audit().then(setTrail).catch(() => setTrail([]))
  }

  useEffect(() => { load() }, [refreshKey])

  const clearFlag = async (w) => {
    await api.updateBeneficiary(w.id, { highRisk: false })
    soundFx.confirmSuccess()
    load()
    onDataChanged?.()
  }

  if (!women) return <p className="empty">Suchi aa rahi hai…</p>

  return (
    <>
      <div className="card">
        <h2>High-risk cases ({women.length})</h2>
        <p className="note">
          Auto-populated whenever deterministic clinical rules fire a RED danger sign. Tap a name to open their full history or handover.
        </p>
        {women.length === 0 ? (
          <p className="empty">No active high-risk cases recorded.</p>
        ) : (
          <ul className="listing">
            {women.map((w) => (
              <li key={w.id}>
                <div className="grow">
                  <div className="who">
                    <button type="button" className="link-name" onClick={() => onOpenHistory?.(w.id)}>
                      {w.name}
                    </button>
                    {' '}<span className="tag risk">refer</span>
                  </div>
                  <div className="meta">{w.type} · {w.village ?? 'village not set'}</div>
                  <div className="meta">{w.highRiskReason ?? 'Danger sign recorded'}</div>
                  {w.edd && w.type === 'PREGNANT' && <div className="meta">EDD: {w.edd}</div>}
                </div>
                <div style={{ display: 'flex', flexDirection: 'column', gap: 5, alignItems: 'flex-end' }}>
                  <button type="button" className="chip-sm" onClick={() => onOpenHistory?.(w.id)}>History</button>
                  <button type="button" className="chip-sm" onClick={() => clearFlag(w)}>Resolved</button>
                </div>
              </li>
            ))}
          </ul>
        )}
      </div>

      <div className="card">
        <h2>Audit Trail ({trail.length})</h2>
        <p className="note">Append-only database log of every registration, link, edit, visit, and deletion.</p>
        <ul className="listing">
          {trail.slice(0, 15).map((a) => (
            <li key={a.id}>
              <div className="grow">
                <div className="who">{a.action.replaceAll('_', ' ').toLowerCase()}</div>
                <div className="meta">{a.detail}</div>
                <div className="meta">{String(a.at).replace('T', ' ').slice(0, 16)}</div>
              </div>
            </li>
          ))}
          {trail.length === 0 && <p className="empty">No database events recorded yet.</p>}
        </ul>
      </div>
    </>
  )
}
