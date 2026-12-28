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

  // Track 8: Bulbul v4 Pro Beta Lab
  bulbulCatalog: () => fetch('/api/bulbul/catalog').then(json),
  bulbulSynthesize: (req) => post('/api/bulbul/synthesize', req),
  bulbulValidateTags: (text) => post('/api/bulbul/validate-tags', { text }),
  bulbulCompare: (req) => post('/api/bulbul/compare', req),
  bulbulSmokeTest: (req = {}) => post('/api/bulbul/smoke-test', req),
  bulbulRuns: () => fetch('/api/bulbul/runs').then(json),
  bulbulSaveRun: (run) => post('/api/bulbul/runs', run),
  bulbulRateRun: (id, rating) => put(`/api/bulbul/runs/${id}/rating`, rating),
  bulbulDeleteRun: (id) => fetch(`/api/bulbul/runs/${id}`, { method: 'DELETE' }).then(json),

  // Day 2: Sarvam Prism & Token Factory
  prismRoute: (text) => post('/api/prism/route', { text }),
  tokenFactoryCoach: (text, toneGoal, model) => post('/api/token-factory/coach', { text, toneGoal, model }),
  tokenFactoryArena: (text, language = 'hi-IN', model) => post('/api/token-factory/arena', { text, language, model }),

  // Days 3-4: Mayura Translate, Dictate & Document AI
  translate: (text, targetLanguageCode, sourceLanguageCode = 'auto', mode = 'formal') =>
    post('/api/translate', { text, sourceLanguageCode, targetLanguageCode, mode }),
  transliterate: (text, sourceLanguageCode = 'hi-IN', targetLanguageCode = 'hi-IN', spokenForm = true) =>
    post('/api/transliterate', { text, sourceLanguageCode, targetLanguageCode, spokenForm }),
  dictateAudio: (blob, filename = 'recording.webm', language = 'hi-IN') => {
    const fd = new FormData()
    fd.append('audio', blob, filename)
    if (language) fd.append('language', language)
    return fetch('/api/dictate', { method: 'POST', body: fd }).then(json)
  },
  extractDocument: (file, language = 'indic') => {
    const fd = new FormData()
    fd.append('file', file, file.name || 'mcp-card.jpg')
    if (language) fd.append('language', language)
    return fetch('/api/doc-ai/extract', { method: 'POST', body: fd }).then(json)
  },

  // Real Beneficiary & Visit CRUD
  beneficiaries: () => fetch('/api/beneficiaries').then(json),
  addBeneficiary: (payload) => post('/api/beneficiaries', payload),
  updateBeneficiary: (id, payload) => put(`/api/beneficiaries/${id}`, payload),
  deleteBeneficiary: (id) => fetch(`/api/beneficiaries/${id}`, { method: 'DELETE' }).then(json),

  visits: () => fetch('/api/visits').then(json),
  deleteVisit: (id) => fetch(`/api/visits/${id}`, { method: 'DELETE' }).then(json),

  due: () => fetch('/api/due').then(json),
  completeFollowUp: (beneficiaryId, kind, note) => post('/api/due/complete', { beneficiaryId, kind, note }),
  highRisk: () => fetch('/api/high-risk').then(json),
  claims: (month) => fetch(month ? `/api/claims?month=${encodeURIComponent(month)}` : '/api/claims').then(json),
  exportClaims: (month) => post(month ? `/api/claims/export?month=${encodeURIComponent(month)}` : '/api/claims/export', {}),
  ask: (question) => post('/api/ask', { question }),
  audit: () => fetch('/api/audit').then(json),
  history: (id) => fetch(`/api/beneficiaries/${id}/history`).then(json),
  handover: (visitId) => fetch(`/api/handover/${visitId}`).then(json)
}
