import { useEffect, useRef, useState } from 'react'
import { CheckCircle2, Mic, Square, Volume2, ShieldCheck } from 'lucide-react'
import { api } from '../api.js'
import { soundFx } from '../utils/soundFx.js'
import AudioPlayerPro from './AudioPlayerPro.jsx'

const QUICK_STARTERS = [
  'Kiske ghar jaana hai?',
  'Is mahine kitna hisaab bana?',
  'Kitni high risk hain?'
]

const ASK_LANGS = [
  { id: 'hi-IN', label: 'हिन्दी', speaker: 'roopa_hi_companion' },
  { id: 'mr-IN', label: 'मराठी', speaker: 'mrunal_mr_narration' },
  { id: 'bn-IN', label: 'বাংলা', speaker: 'roopa_hi_companion' },
  { id: 'ta-IN', label: 'தமிழ்', speaker: 'gokul_ta_narration' },
  { id: 'te-IN', label: 'తెలుగు', speaker: 'kavitha_te_narration' },
  { id: 'gu-IN', label: 'ગુજરાતી', speaker: 'roopa_hi_companion' },
  { id: 'kn-IN', label: 'ಕನ್ನಡ', speaker: 'suchitra_kn_narration' },
  { id: 'ml-IN', label: 'മലയാളം', speaker: 'roopa_hi_companion' },
  { id: 'pa-IN', label: 'ਪੰਜਾਬੀ', speaker: 'harpreet_pa_narration' },
  { id: 'od-IN', label: 'ଓଡ଼ିଆ', speaker: 'roopa_hi_companion' },
  { id: 'en-IN', label: 'English', speaker: 'aparna_en_companion' }
]

export default function DueScreen({ config, refreshKey, onOpenHistory, onDataChanged }) {
  const [items, setItems] = useState(null)
  const [question, setQuestion] = useState('')
  const [askLang, setAskLang] = useState('hi-IN')
  const [answer, setAnswer] = useState(null)
  const [busy, setBusy] = useState(false)
  const [listening, setListening] = useState(false)
  const [seconds, setSeconds] = useState(0)
  const [voiceStatus, setVoiceStatus] = useState(null)
  const [ttsBusy, setTtsBusy] = useState(false)
  const [ttsResult, setTtsResult] = useState(null)
  const [completingKey, setCompletingKey] = useState(null)
  const [hint, setHint] = useState(null)

  const mediaRecorderRef = useRef(null)
  const mediaStreamRef = useRef(null)
  const chunksRef = useRef([])
  const recognitionRef = useRef(null)
  const timerRef = useRef(null)

  const loadDue = () => {
    api.due().then(setItems).catch(() => setItems([]))
  }

  useEffect(() => { loadDue() }, [refreshKey])

  useEffect(() => {
    if (listening) {
      setSeconds(0)
      timerRef.current = setInterval(() => setSeconds((s) => s + 1), 1000)
    } else {
      clearInterval(timerRef.current)
    }
    return () => clearInterval(timerRef.current)
  }, [listening])

  useEffect(() => {
    if (listening && seconds >= 20) stopVoiceAsk()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [seconds, listening])

  useEffect(() => {
    return () => {
      cleanupStream()
      clearInterval(timerRef.current)
      try { recognitionRef.current?.stop() } catch { /* ignore */ }
    }
  }, [])

  const cleanupStream = () => {
    try { mediaStreamRef.current?.getTracks().forEach((t) => t.stop()) } catch { /* ignore */ }
    mediaStreamRef.current = null
  }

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

  const speakAnswer = async (ansObj) => {
    if (!ansObj) return
    const baseText = askLang === 'hi-IN'
      ? (ansObj.answerDevanagari || ansObj.answer)
      : ansObj.answer
    if (!baseText) return

    setTtsBusy(true)
    setTtsResult(null)
    try {
      let textToSpeak = baseText
      if (askLang !== 'hi-IN' && askLang !== 'en-IN' && config?.translateEnabled) {
        try {
          const tr = await api.translate(ansObj.answerDevanagari || ansObj.answer, askLang, 'auto', 'formal')
          if (tr?.ok && tr.translatedText) textToSpeak = tr.translatedText
        } catch { /* fallback to baseText */ }
      }
      const langObj = ASK_LANGS.find((l) => l.id === askLang) || ASK_LANGS[0]
      if (config?.voiceEnabled) {
        const res = await api.speak({
          text: textToSpeak,
          languageCode: askLang,
          speaker: langObj.speaker
        })
        if (res?.ok && res.audioBase64) {
          setTtsResult(res)
          return
        }
      }
      if (typeof window !== 'undefined' && window.speechSynthesis) {
        window.speechSynthesis.cancel()
        const u = new SpeechSynthesisUtterance(textToSpeak)
        u.lang = askLang
        window.speechSynthesis.speak(u)
      }
    } catch {
      /* ignore TTS failure gracefully */
    } finally {
      setTtsBusy(false)
    }
  }

  const ask = async (value, autoSpeak = false) => {
    const q = (value ?? question).trim()
    if (!q) {
      setHint('Pehle bolkar ya likhkar koi sawaal poochhiye.')
      return
    }
    setHint(null)
    setBusy(true)
    setTtsResult(null)
    try {
      const res = await api.ask(q)
      setAnswer(res)
      if (autoSpeak) speakAnswer(res)
    } catch {
      setHint('Server se jawab nahi mila. Dobara koshish kijiye.')
    } finally {
      setBusy(false)
    }
  }

  const startVoiceAsk = async () => {
    setHint(null)
    setVoiceStatus(null)
    soundFx.tap()

    const canRecord = typeof navigator !== 'undefined'
      && !!navigator.mediaDevices?.getUserMedia
      && typeof MediaRecorder !== 'undefined'

    if (config?.cloudSpeechEnabled && canRecord) {
      try {
        const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
        mediaStreamRef.current = stream
        chunksRef.current = []
        const mime = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
          ? 'audio/webm;codecs=opus'
          : (MediaRecorder.isTypeSupported('audio/webm') ? 'audio/webm' : '')
        const mr = mime ? new MediaRecorder(stream, { mimeType: mime }) : new MediaRecorder(stream)
        mediaRecorderRef.current = mr
        mr.ondataavailable = (e) => { if (e.data && e.data.size > 0) chunksRef.current.push(e.data) }
        mr.onstop = async () => {
          cleanupStream()
          setListening(false)
          const blob = new Blob(chunksRef.current, { type: mr.mimeType || 'audio/webm' })
          if (blob.size < 400) {
            setHint('Awaaz bahut chhoti thi. Dobara saaf bolkar poochhiye.')
            return
          }
          setBusy(true)
          setVoiceStatus('Saaras v4 transcribing…')
          try {
            const res = await api.transcribeAudio(blob, 'ask-register.webm', askLang)
            const transcript = (res?.transcript || '').trim()
            if (res?.ok && transcript) {
              setQuestion(transcript)
              setVoiceStatus(`Heard via Saaras v4 (${res.latencyMs || 0}ms)`)
              await ask(transcript, true)
            } else {
              setVoiceStatus(null)
              setHint(res?.message || 'Saaras v4 samajh nahi paaya. Dobara boliye ya type kijiye.')
            }
          } catch {
            setVoiceStatus(null)
            setHint('Voice transcription fail hua. Dobara koshish kijiye.')
          } finally {
            setBusy(false)
          }
        }
        mr.start()
        setListening(true)
        return
      } catch {
        setHint('Mic permission nahi mili — browser speech ya text try kijiye.')
        return
      }
    }

    // Fallback: Browser Web Speech API
    const SR = typeof window !== 'undefined' && (window.SpeechRecognition || window.webkitSpeechRecognition)
    if (!SR) {
      setHint('Is browser mein live mic nahi chala. Sawaal type karke Poochhiye dabaiye.')
      return
    }
    const r = new SR()
    r.lang = askLang
    r.interimResults = false
    r.maxAlternatives = 1
    recognitionRef.current = r
    r.onresult = (e) => {
      const spoken = e.results?.[0]?.[0]?.transcript?.trim() || ''
      setListening(false)
      if (spoken) {
        setQuestion(spoken)
        setVoiceStatus('Heard via Browser Mic')
        ask(spoken, true)
      }
    }
    r.onerror = () => {
      setListening(false)
      setHint('Mic sun nahi paaya. Dobara koshish kijiye.')
    }
    r.onend = () => setListening(false)
    setListening(true)
    r.start()
  }

  const stopVoiceAsk = () => {
    try {
      if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
        mediaRecorderRef.current.stop()
      }
    } catch { /* ignore */ }
    try { recognitionRef.current?.stop() } catch { /* ignore */ }
    setListening(false)
  }

  if (!items) return <p className="empty">Suchi aa rahi hai…</p>

  return (
    <>
      <div className="card">
        <h2>Aaj kiske ghar jaana hai</h2>
        <p className="note">
          Calculated live from saved PostgreSQL records using official MoHFW / NHM (4-ANC, HBNC, HBYC) &amp; UIP Teeka norms.
          Completed visits automatically advance to the next milestone.
        </p>
        {items.length === 0 ? (
          <p className="empty">Abhi koi follow-up due nahi hai. Sab darj visits up-to-date hain!</p>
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
                    <div className="meta"><strong>{it.task}</strong> · {it.village ?? 'village not set'}</div>
                    {it.normNote && (
                      <div className="meta" style={{ color: 'var(--teal)', fontSize: 11.5 }}>
                        <ShieldCheck size={11} style={{ verticalAlign: '-2px', marginRight: 3 }} />
                        {it.normNote}
                      </div>
                    )}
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
        <div className="row wrap" style={{ justifyContent: 'space-between', marginBottom: 6 }}>
          <h2 style={{ margin: 0 }}>Bolkar Register Se Poochhiye (Voice Q&amp;A)</h2>
          <select
            aria-label="Voice Ask Language"
            value={askLang}
            onChange={(e) => setAskLang(e.target.value)}
            style={{ width: 'auto', padding: '5px 8px', fontSize: 12 }}
          >
            {ASK_LANGS.map((l) => (
              <option key={l.id} value={l.id}>{l.label}</option>
            ))}
          </select>
        </div>
        <p className="note" style={{ marginTop: 0 }}>
          Apna koi bhi sawaal bolkar poochhiye (Saaras v4 → PostgreSQL → Bulbul v4 Pro awaaz mein jawab).
        </p>

        <div className="row" style={{ gap: 8, marginBottom: 8 }}>
          <button
            type="button"
            className={`action ${listening ? 'danger' : 'teal'}`}
            onClick={listening ? stopVoiceAsk : startVoiceAsk}
            disabled={busy}
            style={{ flexShrink: 0 }}
          >
            {listening ? <><Square size={14} /> Stop ({seconds}s)</> : <><Mic size={14} /> Bolkar Poochhiye</>}
          </button>
          <input
            className="grow"
            value={question}
            onChange={(e) => setQuestion(e.target.value)}
            onKeyDown={(e) => { if (e.key === 'Enter') ask(question, true) }}
            placeholder="e.g. Riya ke baby ka agla teeka kab hai? ya mera hisaab kitna bana?"
          />
          <button type="button" className="action" onClick={() => ask(question, true)} disabled={busy || listening}>
            {busy ? '...' : 'Ask'}
          </button>
        </div>

        <div className="row wrap" style={{ gap: 6 }}>
          {QUICK_STARTERS.map((q) => (
            <button
              key={q}
              type="button"
              className="chip"
              onClick={() => { soundFx.tap(); setQuestion(q); ask(q, true) }}
            >
              {q}
            </button>
          ))}
        </div>

        {voiceStatus && <p className="note" style={{ color: 'var(--teal)', marginTop: 6 }}>{voiceStatus}</p>}
        {hint && <p className="note" style={{ color: 'var(--stamp)', marginTop: 6 }}>{hint}</p>}

        {answer && (
          <div className="banner teal" style={{ marginTop: 10 }}>
            <div style={{ fontWeight: 600 }}>{answer.answer}</div>
            <div className="row wrap" style={{ justifyContent: 'space-between', marginTop: 6 }}>
              <span className="note" style={{ margin: 0 }}>
                {Array.isArray(answer.records) ? `${answer.records.length} supporting record(s) from PostgreSQL.` : ''}
              </span>
              <button
                type="button"
                className="chip-sm"
                disabled={ttsBusy}
                onClick={() => speakAnswer(answer)}
              >
                <Volume2 size={12} /> {ttsBusy ? 'Bol raha hai…' : 'Suniye (Bulbul Pro)'}
              </button>
            </div>
          </div>
        )}

        {ttsResult?.ok && ttsResult.audioBase64 && (
          <div style={{ marginTop: 8 }}>
            <AudioPlayerPro
              result={ttsResult}
              autoPlay
              compact
            />
          </div>
        )}

        <p className="note" style={{ marginTop: 8 }}>
          Answers are computed strictly from real saved PostgreSQL rows — zero guesses.
        </p>
      </div>
    </>
  )
}
