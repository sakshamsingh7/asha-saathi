const json = async (res) => {
  const text = await res.text()
  if (!res.ok) throw new Error(`${res.status} ${res.statusText}${text ? `: ${text.slice(0, 140)}` : ''}`)
  return text ? JSON.parse(text) : {}
}

const post = (url, body) =>
  fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  }).then(json)

const put = (url, body) =>
  fetch(url, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body)
  }).then(json)

export const api = {
  health: () => fetch('/api/health').then(json),
  config: () => fetch('/api/config').then(json),
  status: () => fetch('/api/status').then(json),

  parse: (text, language, useSarvam = true) => post('/api/parse', { text, language, useSarvam }),
  correct: (draft, correctionText) => post('/api/parse/correct', { draft, correctionText }),
  preview: (draft) => post('/api/preview', draft),
  save: (draft) => post('/api/visits', draft),

  transcribeAudio: (blob, filename = 'recording.webm', language = 'hi-IN') => {
    const fd = new FormData()
    fd.append('audio', blob, filename)
    if (language) fd.append('language', language)
    return fetch('/api/transcribe', { method: 'POST', body: fd }).then(json)
  },

  speak: (payload) => {
    const body = typeof payload === 'string' ? { text: payload } : payload
    return post('/api/speak', body)
  },

  beneficiaries: () => fetch('/api/beneficiaries').then(json),
  addBeneficiary: (payload) => post('/api/beneficiaries', payload),
  updateBeneficiary: (id, payload) => put(`/api/beneficiaries/${id}`, payload),
  deleteBeneficiary: (id) => fetch(`/api/beneficiaries/${id}`, { method: 'DELETE' }).then(json),

  visits: () => fetch('/api/visits').then(json),
  deleteVisit: (id) => fetch(`/api/visits/${id}`, { method: 'DELETE' }).then(json),

  due: () => fetch('/api/due').then(json),
  completeFollowUp: (beneficiaryId, kind, note) => post('/api/due/complete', { beneficiaryId, kind, note }),
  highRisk: () => fetch('/api/high-risk').then(json),
  claims: () => fetch('/api/claims').then(json),
  ask: (question) => post('/api/ask', { question }),
  audit: () => fetch('/api/audit').then(json),
  history: (id) => fetch(`/api/beneficiaries/${id}/history`).then(json),
  handover: (visitId) => fetch(`/api/handover/${visitId}`).then(json)
}
