import { useEffect, useState } from 'react'
import { api } from '../api.js'

export default function ClaimScreen({ refreshKey }) {
  const [sheet, setSheet] = useState(null)
  const [loadErr, setLoadErr] = useState(null)

  useEffect(() => {
    setLoadErr(null)
    api.claims().then(setSheet).catch(() => setLoadErr('Claim sheet load nahi ho payi. Backend chalu hai?'))
  }, [refreshKey])

  if (loadErr) return <div className="card"><p className="empty" style={{ color: 'var(--stamp)' }}>{loadErr}</p></div>
  if (!sheet) return <p className="empty">Hisaab ban raha hai…</p>

  const estimatedTotal = sheet.estimatedTotalInr ?? sheet.verifiedTotalInr ?? 0

  return (
    <div className="card">
      <h2>Mahine ka hisaab · {sheet.month}</h2>
      <p className="note">{sheet.visitsRecorded} visit(s) saved in PostgreSQL this month.</p>

      {sheet.lines.length === 0 ? (
        <p className="empty">Is mahine abhi koi claim-yogya visit darj nahi hui.</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th>Activity</th>
              <th className="num">Count</th>
              <th className="num">Rate</th>
              <th className="num">Amount</th>
            </tr>
          </thead>
          <tbody>
            {sheet.lines.map((l) => (
              <tr key={l.code}>
                <td>
                  {l.label}
                  {!l.rateVerified && (
                    <div className="note">{l.note || 'Indicative NHM reference — confirm with state NHM order'}</div>
                  )}
                </td>
                <td className="num">{l.count}</td>
                <td className="num">
                  {l.rateInr != null ? (
                    <>
                      ₹{l.rateInr}
                      {!l.rateVerified && <span className="est-pill">est.</span>}
                    </>
                  ) : '—'}
                </td>
                <td className="num">
                  {l.amountInr != null ? `₹${l.amountInr}` : '—'}
                </td>
              </tr>
            ))}
            <tr>
              <td><strong>Verified NHM total</strong></td>
              <td className="num"></td>
              <td className="num"></td>
              <td className="num"><strong style={{ color: 'var(--teal)' }}>₹{sheet.verifiedTotalInr}</strong></td>
            </tr>
            {sheet.linesNeedingRateCheck > 0 && (
              <tr>
                <td><strong>Estimated total (incl. state-NHM reference rates)</strong></td>
                <td className="num"></td>
                <td className="num"></td>
                <td className="num"><strong style={{ color: 'var(--indigo)' }}>₹{estimatedTotal}</strong></td>
              </tr>
            )}
          </tbody>
        </table>
      )}

      {sheet.linesNeedingRateCheck > 0 && (
        <div className="banner">
          {sheet.linesNeedingRateCheck} activity line(s) use indicative NHM reference rupee rates (marked <strong>est.</strong>) because exact payouts vary by state NHM order — confirm final rates with your ANM / state NHM schedule.
        </div>
      )}

      <div className="row" style={{ marginTop: 12 }}>
        <a className="action grow" href={`/api/claims/export.csv?month=${encodeURIComponent(sheet.month)}`} style={{ textAlign: 'center', textDecoration: 'none' }}>
          Download ANM Claim Sheet (CSV)
        </a>
      </div>
      <p className="note" style={{ marginTop: 10 }}>{sheet.note}</p>
    </div>
  )
}
