import { useEffect, useState } from 'react'
import { Download, CheckCircle2, AlertCircle, FileText } from 'lucide-react'
import { api } from '../api.js'
import { soundFx } from '../utils/soundFx.js'

function formatExportTime(iso) {
  if (!iso) return ''
  try {
    const dt = new Date(iso)
    if (Number.isNaN(dt.getTime())) return iso.replace('T', ' ').slice(0, 16)
    return dt.toLocaleString('en-IN', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' })
  } catch {
    return String(iso).replace('T', ' ').slice(0, 16)
  }
}

function triggerCsvDownload(csvText, filename) {
  const blob = new Blob([csvText || ''], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename || 'asha-claim-sheet.csv'
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

export default function ClaimScreen({ refreshKey }) {
  const [sheet, setSheet] = useState(null)
  const [loadErr, setLoadErr] = useState(null)
  const [exporting, setExporting] = useState(false)
  const [exportBanner, setExportBanner] = useState(null) // { type: 'ok' | 'err', text: string }

  const loadClaims = () => {
    setLoadErr(null)
    api.claims()
      .then(setSheet)
      .catch(() => setLoadErr('Claim sheet load nahi ho payi. Backend chalu hai?'))
  }

  useEffect(() => { loadClaims() }, [refreshKey])

  const handleExportAndReset = async () => {
    if (!sheet || exporting) return
    setExporting(true)
    setExportBanner(null)
    try {
      const res = await api.exportClaims(sheet.month)
      if (res?.ok && res.export) {
        if (res.sheet) setSheet(res.sheet)
        else loadClaims()
        triggerCsvDownload(res.export.csv, res.export.filename)
        try { soundFx.confirmSuccess?.() } catch { /* ignore audio error */ }
        setExportBanner({
          type: 'ok',
          text: `Saved & shared batch ${res.export.batchCode} (${res.export.visitCount} visit(s), est. ₹${res.export.estimatedTotalInr}). Active claim sheet reset to ₹0 pending.`
        })
      } else {
        setExportBanner({
          type: 'err',
          text: res?.message || 'Koi naya pending claim record export ke liye nahi mila.'
        })
        if (res?.sheet) setSheet(res.sheet)
      }
    } catch (err) {
      try { soundFx.errorSoft?.() } catch { /* ignore audio error */ }
      setExportBanner({
        type: 'err',
        text: `CSV export nahi ho paya (${err?.message || 'Backend connection check kijiye'}).`
      })
    } finally {
      setExporting(false)
    }
  }

  if (loadErr) return <div className="card"><p className="empty" style={{ color: 'var(--stamp)' }}>{loadErr}</p></div>
  if (!sheet) return <p className="empty">Hisaab ban raha hai…</p>

  const estimatedTotal = sheet.estimatedTotalInr ?? sheet.verifiedTotalInr ?? 0
  const exportsList = sheet.exports ?? []
  const pendingCount = sheet.visitsRecorded ?? 0
  const exportedCount = sheet.exportedVisitsCount ?? 0

  return (
    <>
      <div className="card">
        <h2>Mahine ka hisaab · {sheet.month}</h2>
        <p className="note">
          {pendingCount} pending visit(s) ready to claim
          {exportedCount > 0 ? ` · ${exportedCount} already exported & shared (₹${sheet.exportedEstimatedTotalInr ?? 0})` : ''}
        </p>

        {exportBanner && (
          <div className={`banner ${exportBanner.type === 'ok' ? 'teal' : ''}`} style={{ marginTop: 8 }}>
            {exportBanner.type === 'ok'
              ? <CheckCircle2 size={14} style={{ verticalAlign: '-2px', marginRight: 6 }} />
              : <AlertCircle size={14} style={{ verticalAlign: '-2px', marginRight: 6 }} />}
            {exportBanner.text}
          </div>
        )}

        {sheet.lines.length === 0 ? (
          <p className="empty">
            {exportedCount > 0
              ? 'Is mahine ke sabhi darj records export aur share ho chuke hain (₹0 pending). Nayi visit darj hone par yahan dikhegi.'
              : 'Is mahine abhi koi claim-yogya visit darj nahi hui.'}
          </p>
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
          <button
            type="button"
            className="action grow"
            onClick={handleExportAndReset}
            disabled={exporting || pendingCount === 0}
          >
            <Download size={15} style={{ verticalAlign: '-2px', marginRight: 6 }} />
            {exporting
              ? 'Exporting & resetting pending sheet…'
              : pendingCount === 0
                ? 'All visits exported (₹0 pending)'
                : 'Download ANM Claim Sheet (CSV) & Reset'}
          </button>
        </div>
        <p className="note" style={{ marginTop: 10 }}>{sheet.note}</p>
      </div>

      <div className="card" style={{ marginTop: 12 }}>
        <div className="row" style={{ justifyContent: 'space-between', alignItems: 'center' }}>
          <h2 style={{ marginBottom: 0 }}>
            <FileText size={16} style={{ verticalAlign: '-2px', marginRight: 6 }} />
            Exported &amp; Shared Records ({exportsList.length})
          </h2>
          {exportsList.length > 0 && (
            <span className="pill">Total shared: ₹{sheet.exportedEstimatedTotalInr ?? 0}</span>
          )}
        </div>

        {exportsList.length === 0 ? (
          <p className="note" style={{ marginTop: 8 }}>
            Abhi koi ANM claim sheet export nahi hui. Upar Download button dabane par exported batch yahan save ho jayega aur pending sheet reset ho jayegi.
          </p>
        ) : (
          <div className="export-history">
            {exportsList.map((exp) => (
              <div key={exp.id} className="export-card">
                <div className="export-card-head">
                  <div>
                    <strong>{exp.batchCode}</strong>
                    <span className="export-meta"> · {formatExportTime(exp.exportedAt)} · {exp.visitCount} visit(s)</span>
                  </div>
                  <div className="export-totals">
                    <span className="export-amt">₹{exp.estimatedTotalInr}</span>
                    {exp.verifiedTotalInr > 0 && (
                      <span className="export-verified">Verified ₹{exp.verifiedTotalInr}</span>
                    )}
                  </div>
                </div>
                {exp.summary && <p className="note" style={{ margin: '4px 0 8px' }}>{exp.summary}</p>}
                <div className="row">
                  <a
                    className="chip-sm"
                    href={`/api/claims/exports/${exp.id}.csv`}
                    style={{ textDecoration: 'none' }}
                  >
                    <Download size={12} /> Re-download CSV
                  </a>
                </div>
              </div>
            ))}
          </div>
        )}
      </div>
    </>
  )
}
