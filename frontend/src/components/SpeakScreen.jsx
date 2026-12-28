import { useEffect, useRef, useState } from 'react'
import { Radio, Sparkles, ShieldCheck, Camera, Upload, Languages, RefreshCw, X } from 'lucide-react'
import { api } from '../api.js'
import { soundFx } from '../utils/soundFx.js'
import VoiceOrb from './VoiceOrb.jsx'
import AudioPlayerPro from './AudioPlayerPro.jsx'
import ConfirmCard from './ConfirmCard.jsx'

const LANGS = [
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

function formatTimer(sec) {
  const m = String(Math.floor(sec / 60)).padStart(2, '0')
  const s = String(sec % 60).padStart(2, '0')
  return `${m}:${s}`
}

export default function SpeakScreen({ config, prefillSample, onClearPrefillSample, onSaved, onReportAudioIssue }) {
  const [lang, setLang] = useState('hi-IN')
  const [text, setText] = useState('')
  const [micMode, setMicMode] = useState('saaras')
  const [listening, setListening] = useState(false)
  const [speakingNow, setSpeakingNow] = useState(false)
  const [correctionMode, setCorrectionMode] = useState(false)
  const [draft, setDraft] = useState(null)
  const [busy, setBusy] = useState(false)
  const [saved, setSaved] = useState(null)
  const [message, setMessage] = useState(null)
  const [sttTelemetry, setSttTelemetry] = useState(null)
  const [prismInfo, setPrismInfo] = useState(null)
  const [docAiBusy, setDocAiBusy] = useState(false)
  const [docAiInfo, setDocAiInfo] = useState(null)
  const [docPreviewUrl, setDocPreviewUrl] = useState(null)
  const [docFileName, setDocFileName] = useState(null)
  const [cameraOpen, setCameraOpen] = useState(false)
  const [cameraFacing, setCameraFacing] = useState('environment')
  const [cameraError, setCameraError] = useState(null)
  const [translatedReadBack, setTranslatedReadBack] = useState(null)
  const [ttsResult, setTtsResult] = useState(null)
  const [ttsBusy, setTtsBusy] = useState(false)
  const [seconds, setSeconds] = useState(0)
  const [aiMode, setAiMode] = useState(true)
  const [analyserNode, setAnalyserNode] = useState(null)
  const [beneficiaries, setBeneficiaries] = useState([])

  const recognition = useRef(null)
  const mediaRecorderRef = useRef(null)
  const mediaStreamRef = useRef(null)
  const audioCtxRef = useRef(null)
  const chunksRef = useRef([])
  const pending = useRef(null)
  const timerRef = useRef(null)
  const accumulated = useRef('')
  const silenceTimer = useRef(null)
  const finalized = useRef(false)
  const fileInputRef = useRef(null)
  const nativeCameraInputRef = useRef(null)
  const cameraVideoRef = useRef(null)
  const cameraStreamRef = useRef(null)
  const previewUrlRef = useRef(null)
  const lastPrefillIdRef = useRef(null)

  const refreshRoster = () => {
    api.beneficiaries().then(setBeneficiaries).catch(() => {})
  }

  useEffect(() => { refreshRoster() }, [])

  useEffect(() => {
    const canRecord = typeof navigator !== 'undefined' && !!navigator.mediaDevices?.getUserMedia && typeof MediaRecorder !== 'undefined'
    if (config?.cloudSpeechEnabled && canRecord) setMicMode('saaras')
    else setMicMode('browser')
  }, [config?.cloudSpeechEnabled])

  // Pure recording timer (React.StrictMode safe)
  useEffect(() => {
    if (listening) {
      setSeconds(0)
      timerRef.current = setInterval(() => setSeconds((s) => s + 1), 1000)
    } else {
      clearInterval(timerRef.current)
    }
    return () => clearInterval(timerRef.current)
  }, [listening])

  // Auto-stop Saaras v4 recording at 28s to stay inside REST 30s limit
  useEffect(() => {
    if (listening && (micMode === 'saaras' || micMode === 'dictate') && seconds >= 28) {
      stopListening()
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [seconds, listening, micMode])

  useEffect(() => {
    return () => {
      cleanupAudioCapture()
      stopCameraStream()
      if (previewUrlRef.current) {
        try { URL.revokeObjectURL(previewUrlRef.current) } catch { /* ignore */ }
      }
      clearInterval(timerRef.current)
      if (silenceTimer.current) clearTimeout(silenceTimer.current)
      if (typeof window !== 'undefined' && window.speechSynthesis) window.speechSynthesis.cancel()
    }
  }, [])

  const cleanupAudioCapture = () => {
    try { mediaStreamRef.current?.getTracks().forEach((t) => t.stop()) } catch { /* ignore */ }
    mediaStreamRef.current = null
    try { audioCtxRef.current?.close() } catch { /* ignore */ }
    audioCtxRef.current = null
    setAnalyserNode(null)
  }

  const startSaarasRecording = async (forCorrection = false) => {
    if (!navigator.mediaDevices?.getUserMedia || typeof MediaRecorder === 'undefined') {
      setMessage('MediaRecorder is browser mein available nahi hai. Browser mic ya typing use kijiye.')
      setMicMode('browser')
      return
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true })
      mediaStreamRef.current = stream

      const AC = window.AudioContext || window.webkitAudioContext
      if (AC) {
        const ac = new AC()
        audioCtxRef.current = ac
        const src = ac.createMediaStreamSource(stream)
        const analyser = ac.createAnalyser()
        analyser.fftSize = 128
        analyser.smoothingTimeConstant = 0.78
        src.connect(analyser)
        setAnalyserNode(analyser)
      }

      const preferredMime = MediaRecorder.isTypeSupported('audio/webm;codecs=opus')
        ? 'audio/webm;codecs=opus'
        : MediaRecorder.isTypeSupported('audio/webm')
          ? 'audio/webm'
          : MediaRecorder.isTypeSupported('audio/mp4')
            ? 'audio/mp4'
            : ''

      const recorder = preferredMime ? new MediaRecorder(stream, { mimeType: preferredMime }) : new MediaRecorder(stream)
      chunksRef.current = []
      recorder.ondataavailable = (e) => { if (e.data && e.data.size > 0) chunksRef.current.push(e.data) }
      recorder.onstop = async () => {
        cleanupAudioCapture()
        setListening(false)
        soundFx.recordStop()
        const blob = new Blob(chunksRef.current, { type: recorder.mimeType || 'audio/webm' })
        if (blob.size < 250) {
          setMessage('Awaaz bahut chhoti thi. Dobara clear boliye.')
          return
        }
        setBusy(true)
        setMessage(null)
        try {
          const ext = (recorder.mimeType || '').includes('mp4') ? 'm4a' : 'webm'
          const res = await api.transcribeAudio(blob, `asha-visit.${ext}`, lang)
          setSttTelemetry(res)
          if (res?.ok && res.transcript) {
            soundFx.aiReady()
            if (forCorrection) {
              await submitCorrection(res.transcript)
            } else {
              setText(res.transcript)
              await submit(res.transcript)
            }
          } else {
            soundFx.errorSoft()
            setMessage(res?.message || 'Saaras v4 transcription fail hua. Browser mic ya text try kijiye.')
          }
        } catch (e) {
          soundFx.errorSoft()
          setMessage('Saaras v4 se sampark nahi ho paya: ' + e.message)
        } finally {
          setBusy(false)
        }
      }

      mediaRecorderRef.current = recorder
      setMessage(null)
      setListening(true)
      soundFx.recordStart()
      recorder.start(250)
    } catch {
      cleanupAudioCapture()
      soundFx.errorSoft()
      setMessage('Mic ki anumati nahi mili. Browser settings mein microphone allow kijiye.')
    }
  }

  const startBrowserListening = (forCorrection = false) => {
    const Recog = window.SpeechRecognition || window.webkitSpeechRecognition
    if (!Recog) {
      setMessage('Is browser mein browser-mic nahi chalta. Saaras v4 mic ya neeche likh kar bhejiye.')
      return
    }
    const r = new Recog()
    r.lang = lang
    r.continuous = true
    r.interimResults = true
    r.maxAlternatives = 1
    accumulated.current = ''
    finalized.current = false

    const finish = () => {
      if (finalized.current) return
      finalized.current = true
      if (silenceTimer.current) clearTimeout(silenceTimer.current)
      const heard = accumulated.current.trim()
      try { r.stop() } catch { /* ignore */ }
      setListening(false)
      soundFx.recordStop()
      if (!heard) {
        setMessage('Kuch sunai nahi diya. Dobara boliye ya likh dijiye.')
        return
      }
      if (forCorrection) submitCorrection(heard)
      else { setText(heard); submit(heard) }
    }

    r.onresult = (e) => {
      let chunk = ''
      for (let i = e.resultIndex; i < e.results.length; i++) {
        if (e.results[i].isFinal) chunk += e.results[i][0].transcript
      }
      if (chunk) accumulated.current = (accumulated.current + ' ' + chunk).trim()
      if (silenceTimer.current) clearTimeout(silenceTimer.current)
      silenceTimer.current = setTimeout(finish, 2200)
    }
    r.onerror = (e) => {
      if (e.error === 'no-speech') return
      finalized.current = true
      setListening(false)
      setCorrectionMode(false)
      soundFx.errorSoft()
      setMessage(e.error === 'not-allowed'
        ? 'Mic ki anumati nahi mili. Browser mein mic allow kijiye.'
        : 'Mic se awaaz nahi aayi. Dobara dabaiye ya likh dijiye.')
    }
    r.onend = () => {
      setListening(false)
      if (!finalized.current) finish()
    }

    recognition.current = r
    setMessage(null)
    setListening(true)
    soundFx.recordStart()
    r.start()
  }

  const startListening = (forCorrection = false) => {
    if ((micMode === 'saaras' || micMode === 'dictate') && config?.cloudSpeechEnabled) startSaarasRecording(forCorrection)
    else startBrowserListening(forCorrection)
  }

  const stopListening = () => {
    if (mediaRecorderRef.current && mediaRecorderRef.current.state !== 'inactive') {
      mediaRecorderRef.current.stop()
      mediaRecorderRef.current = null
      return
    }
    if (silenceTimer.current) clearTimeout(silenceTimer.current)
    finalized.current = true
    const heard = accumulated.current.trim()
    try { recognition.current?.stop() } catch { /* ignore */ }
    setListening(false)
    soundFx.recordStop()
    if (heard) {
      if (correctionMode) submitCorrection(heard)
      else { setText(heard); submit(heard) }
    }
  }

  const generateReadBack = async (sentence) => {
    if (!sentence) return
    let speakText = sentence
    const langMeta = LANGS.find((l) => l.id === lang)
    const chosenSpeaker = langMeta?.speaker || config?.voiceSpeaker || 'roopa_hi_companion'

    if (lang !== 'hi-IN' && config?.translateEnabled) {
      try {
        const tr = await api.translate(sentence, lang, 'auto', 'formal')
        if (tr?.ok && tr.translatedText) {
          speakText = tr.translatedText
          setTranslatedReadBack({ lang, text: tr.translatedText, model: tr.model, latencyMs: tr.latencyMs })
        }
      } catch { /* fallback to original text */ }
    } else {
      setTranslatedReadBack(null)
    }

    if (config?.voiceEnabled) {
      setTtsBusy(true)
      setSpeakingNow(true)
      try {
        const res = await api.speak({
          text: speakText,
          languageCode: lang,
          speaker: chosenSpeaker
        })
        setTtsResult(res)
        if (res?.ok) { soundFx.aiReady(); return }
        soundFx.errorSoft()
      } catch (e) {
        setTtsResult({ ok: false, errorCode: 'NETWORK_ERROR', error: e.message })
      } finally {
        setTtsBusy(false)
        setSpeakingNow(false)
      }
      return
    }

    if (typeof window !== 'undefined' && window.speechSynthesis) {
      setSpeakingNow(true)
      const u = new SpeechSynthesisUtterance(sentence)
      u.lang = lang
      u.rate = 0.95
      u.onend = () => setSpeakingNow(false)
      u.onerror = () => setSpeakingNow(false)
      window.speechSynthesis.cancel()
      window.speechSynthesis.speak(u)
    }
  }

  const submit = async (value, useSarvam = false) => {
    const sentence = (value ?? text).trim()
    if (!sentence) return
    setBusy(true)
    setSaved(null)
    setTtsResult(null)
    try {
      const wantSarvam = useSarvam || (aiMode && config?.sarvamEnabled)
      setPrismInfo(null)
      if (config?.prismEnabled) {
        api.prismRoute(sentence).then((pr) => { if (pr?.ok) setPrismInfo(pr) }).catch(() => {})
      }
      const d = await api.parse(sentence, lang, wantSarvam)

      if (d.intent === 'CONFIRM_YES' && pending.current) {
        await save(pending.current)
        return
      }
      if (d.intent === 'CONFIRM_NO' && pending.current) {
        pending.current = null
        setDraft(null)
        setText('')
        setMessage('Draft cancelled. Speak or enter the next visit.')
        return
      }
      if (d.intent?.startsWith('CONFIRM')) {
        setMessage('Please speak the visit details first, then confirm.')
        return
      }

      setDraft(d)
      pending.current = d
      const spokenLine = d.readBackDevanagari || d.readBack
      await generateReadBack(spokenLine)
    } catch {
      soundFx.errorSoft()
      setMessage('Server ne jawab nahi diya. Backend chalu hai? Dobara koshish kijiye.')
    } finally {
      setBusy(false)
    }
  }

  useEffect(() => {
    if (!cameraOpen || !cameraVideoRef.current || !cameraStreamRef.current) return
    cameraVideoRef.current.srcObject = cameraStreamRef.current
    cameraVideoRef.current.play().catch(() => {})
  }, [cameraOpen])

  useEffect(() => {
    if (!prefillSample?.text || !prefillSample?.id) return
    if (lastPrefillIdRef.current === prefillSample.id) return
    lastPrefillIdRef.current = prefillSample.id
    setText(prefillSample.text)
    setMessage(null)
    onClearPrefillSample?.()
    submit(prefillSample.text, false)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [prefillSample?.id])

  const submitCorrection = async (correctionText) => {
    setCorrectionMode(false)
    if (!pending.current) return
    setBusy(true)
    try {
      const updated = await api.correct(pending.current, correctionText)
      setDraft(updated)
      pending.current = updated
      const spokenLine = updated.readBackDevanagari || updated.readBack
      await generateReadBack(spokenLine)
    } catch {
      soundFx.errorSoft()
      setMessage('Correction apply nahi hui. Dobara boliye.')
    } finally {
      setBusy(false)
    }
  }

  const startCorrection = () => {
    setCorrectionMode(true)
    startListening(true)
  }

  const save = async (toSave) => {
    setBusy(true)
    try {
      const visit = await api.save(toSave)
      soundFx.confirmSuccess()
      setSaved(visit)
      setDraft(null)
      setPrismInfo(null)
      pending.current = null
      setText('')
      setMessage(null)
      refreshRoster()
      onSaved?.()
      await generateReadBack('आपका रिकॉर्ड डेटाबेस में सुरक्षित हो गया है। धन्यवाद।')
    } catch {
      soundFx.errorSoft()
      setMessage('Record save nahi hua. Dobara koshish kijiye.')
    } finally {
      setBusy(false)
    }
  }

  const stopCameraStream = () => {
    try { cameraStreamRef.current?.getTracks().forEach((t) => t.stop()) } catch { /* ignore */ }
    cameraStreamRef.current = null
    if (cameraVideoRef.current) cameraVideoRef.current.srcObject = null
  }

  const clearDocPreview = () => {
    if (previewUrlRef.current) {
      try { URL.revokeObjectURL(previewUrlRef.current) } catch { /* ignore */ }
      previewUrlRef.current = null
    }
    setDocPreviewUrl(null)
    setDocFileName(null)
    setDocAiInfo(null)
  }

  const processDocFile = async (file) => {
    if (!file) return
    if (previewUrlRef.current) {
      try { URL.revokeObjectURL(previewUrlRef.current) } catch { /* ignore */ }
      previewUrlRef.current = null
    }
    if (file.type && file.type.startsWith('image/')) {
      const url = URL.createObjectURL(file)
      previewUrlRef.current = url
      setDocPreviewUrl(url)
    } else {
      setDocPreviewUrl(null)
    }
    setDocFileName(file.name || 'mcp-card.jpg')
    setDocAiBusy(true)
    setDocAiInfo(null)
    setMessage('Sarvam Document AI (sarvam-vision-v1) MCP card / slip scan kar raha hai…')
    try {
      const res = await api.extractDocument(file, lang === 'en-IN' ? 'en-IN' : lang)
      setDocAiInfo(res)
      if (res?.ok && res.draft) {
        soundFx.aiReady()
        setDraft(res.draft)
        pending.current = res.draft
        setMessage(null)
        await generateReadBack(res.draft.readBackDevanagari || res.draft.readBack)
      } else {
        soundFx.errorSoft()
        setMessage(res?.error || 'Document AI could not read this file.')
      }
    } catch (err) {
      soundFx.errorSoft()
      setMessage('Document AI scan error: ' + err.message)
    } finally {
      setDocAiBusy(false)
    }
  }

  const handleDocScan = async (e) => {
    const file = e.target.files?.[0]
    e.target.value = ''
    await processDocFile(file)
  }

  const startCameraStream = async (facing = cameraFacing) => {
    setCameraError(null)
    stopCameraStream()
    if (typeof navigator === 'undefined' || !navigator.mediaDevices?.getUserMedia) {
      setCameraOpen(false)
      nativeCameraInputRef.current?.click()
      return
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: { ideal: facing },
          width: { ideal: 1280 },
          height: { ideal: 720 }
        },
        audio: false
      })
      cameraStreamRef.current = stream
      setCameraOpen(true)
      if (cameraVideoRef.current) {
        cameraVideoRef.current.srcObject = stream
        cameraVideoRef.current.play().catch(() => {})
      }
    } catch {
      // Graceful fallback to native camera picker if webcam permission denied or unavailable
      setCameraOpen(false)
      setCameraError('Live camera access denied — opening device camera/file picker instead.')
      nativeCameraInputRef.current?.click()
    }
  }

  const closeCameraModal = () => {
    stopCameraStream()
    setCameraOpen(false)
    setCameraError(null)
  }

  const flipCamera = () => {
    const next = cameraFacing === 'environment' ? 'user' : 'environment'
    setCameraFacing(next)
    startCameraStream(next)
  }

  const captureCameraPhoto = () => {
    const video = cameraVideoRef.current
    if (!video || !video.videoWidth || !video.videoHeight) {
      setCameraError('Camera is still warming up — wait 1 second and tap Capture again.')
      return
    }
    const canvas = document.createElement('canvas')
    canvas.width = video.videoWidth
    canvas.height = video.videoHeight
    const ctx = canvas.getContext('2d')
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height)
    soundFx.tap()
    canvas.toBlob(async (blob) => {
      closeCameraModal()
      if (!blob) {
        setMessage('Photo capture failed. Please retry or use Upload Photo / PDF.')
        return
      }
      const capturedFile = new File([blob], `mcp-card-${Date.now()}.jpg`, { type: 'image/jpeg' })
      await processDocFile(capturedFile)
    }, 'image/jpeg', 0.92)
  }

  const orbState = listening
    ? 'listening'
    : (busy || ttsBusy)
      ? 'processing'
      : speakingNow
        ? 'speaking'
        : 'idle'

  const orbLabel = listening
    ? (correctionMode ? 'Correction rokne ke liye dabaiye' : 'Rokne ke liye dabaiye')
    : busy
      ? 'Saaras & 105B processing…'
      : ttsBusy
        ? 'Bulbul v4 Pro taiyar…'
        : 'Bolkar record karein'

  const orbSub = listening
    ? ((micMode === 'saaras' || micMode === 'dictate')
      ? (micMode === 'dictate' ? 'Sarvam Dictate clean capture (max 30s) — tap again when finished.' : 'Sarvam Saaras v4 recording (max 30s) — tap again when finished speaking.')
      : 'Browser mic listening — pause 2s or tap to finish.')
    : 'Speak in any of 10 Indian languages or Hinglish, or scan a paper MCP card below. New families and mother-child links register automatically.'

  return (
    <>
      <VoiceOrb
        state={orbState}
        analyser={analyserNode}
        timerText={listening ? `${formatTimer(seconds)}${(micMode === 'saaras' || micMode === 'dictate') ? ' / 00:30' : ''}` : ''}
        label={orbLabel}
        sublabel={orbSub}
        onClick={listening ? stopListening : () => startListening(false)}
        disabled={busy && !listening}
      />

      <div className="pill-controls">
        <div className="row wrap" style={{ justifyContent: 'center' }}>
          <button
            type="button"
            className="chip"
            aria-pressed={micMode === 'saaras'}
            disabled={!config?.cloudSpeechEnabled}
            onClick={() => { soundFx.tap(); setMicMode('saaras') }}
          >
            <Radio size={12} style={{ marginRight: 4 }} />Saaras v4 Mic
          </button>
          <button
            type="button"
            className="chip"
            aria-pressed={micMode === 'dictate'}
            disabled={!config?.dictateEnabled}
            onClick={() => { soundFx.tap(); setMicMode('dictate') }}
          >
            <Sparkles size={12} style={{ marginRight: 4 }} />Dictate (Clean)
          </button>
          <button
            type="button"
            className="chip"
            aria-pressed={micMode === 'browser'}
            onClick={() => { soundFx.tap(); setMicMode('browser') }}
          >
            Browser Mic
          </button>
        </div>

        <div className="row wrap" style={{ justifyContent: 'center', marginTop: 8 }}>
          {LANGS.map((l) => (
            <button key={l.id} type="button" className="chip" aria-pressed={lang === l.id} onClick={() => { soundFx.tap(); setLang(l.id) }}>
              {l.label}
            </button>
          ))}
          <button
            type="button"
            className="chip"
            aria-pressed={aiMode && !!config?.sarvamEnabled}
            disabled={!config?.sarvamEnabled}
            onClick={() => { soundFx.tap(); setAiMode((v) => !v) }}
          >
            <Sparkles size={12} style={{ marginRight: 4 }} />
            {config?.sarvamEnabled ? (aiMode ? '105B ON' : '105B OFF') : '105B (no key)'}
          </button>
        </div>
      </div>

      {sttTelemetry?.ok && (
        <div className="banner teal" style={{ fontSize: 12.5 }}>
          <strong>{sttTelemetry.provider || 'Saaras v4 Transcript'}</strong> · {sttTelemetry.latencyMs}ms
          {sttTelemetry.detectedLanguage ? ` · ${sttTelemetry.detectedLanguage}` : ''}
          {sttTelemetry.requestId ? ` · req ${sttTelemetry.requestId}` : ''}
        </div>
      )}

      {message && <div className="banner">{message}</div>}

      {ttsResult && (
        <div className="card">
          <AudioPlayerPro
            result={ttsResult}
            title="ASHA Visit Read-Back (Bulbul v4 Pro)"
            autoPlay={!!ttsResult.ok}
            onRegenerate={() => {
              const line = draft ? ((lang === 'hi-IN' && draft.readBackDevanagari) ? draft.readBackDevanagari : draft.readBack) : 'आपका रिकॉर्ड डेटाबेस में सुरक्षित हो गया है। धन्यवाद।'
              generateReadBack(line)
            }}
            regenerating={ttsBusy}
            onReportIssue={(res) => {
              const line = draft ? (draft.readBackDevanagari || draft.readBack) : text
              onReportAudioIssue?.({ text: line, speaker: res.speaker, languageCode: res.languageCode, result: res })
            }}
          />
        </div>
      )}

      <div className="card">
        <h2>Ya likh kar bhejiye</h2>
        <textarea
          value={text}
          onChange={(e) => setText(e.target.value)}
          placeholder="Speak above or type a real visit statement here (Hindi, Marathi, or Hinglish)…"
        />
        <div className="row" style={{ marginTop: 10 }}>
          <button type="button" className="action grow" onClick={() => submit()} disabled={busy || !text.trim()}>
            {busy ? 'Extracting with Sarvam-105B…' : 'Record banayiye'}
          </button>
        </div>
      </div>

      {saved && (
        <div className="card card-teal-outline">
          <h2>Saved to Persistent Database</h2>
          <p className="note">
            <strong>{saved.beneficiaryName}</strong> (#{saved.beneficiaryId}) · {saved.kind} · {saved.visitDate}
            {saved.referred ? ' · ANM referral flagged' : ''}
          </p>
          <p className="note">
            Claim codes: {saved.incentiveCodes || 'none'}. View family links on Ghar tab or claims on Hisaab tab.
          </p>
          <div className="ai-disclosure" style={{ marginTop: 8 }}>
            <ShieldCheck size={13} />
            <span>Worker confirmed record · Persisted in database.</span>
          </div>
        </div>
      )}

      <div className="card" style={{ marginTop: 10 }}>
        <div className="row wrap" style={{ justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
          <div className="grow">
            <strong style={{ fontSize: 13 }}><Camera size={14} style={{ verticalAlign: '-2px', marginRight: 5 }} />Scan Paper MCP Card / Lab Slip (Document AI)</strong>
            <div className="note">Snap live with your camera or upload a photo/PDF — <code>sarvam-vision-v1</code> extracts vitals straight into the Confirm Card.</div>
          </div>
          <div className="doc-ai-actions">
            <button
              type="button"
              className="chip-sm primary"
              disabled={docAiBusy || !config?.docAiEnabled}
              onClick={() => { soundFx.tap(); startCameraStream(cameraFacing) }}
            >
              <Camera size={13} /> {docAiBusy ? 'Scanning…' : 'Take Photo'}
            </button>
            <button
              type="button"
              className="chip-sm"
              disabled={docAiBusy || !config?.docAiEnabled}
              onClick={() => { soundFx.tap(); fileInputRef.current?.click() }}
            >
              <Upload size={13} /> Upload Photo / PDF
            </button>
            <input
              ref={fileInputRef}
              type="file"
              accept="image/*,application/pdf"
              style={{ display: 'none' }}
              disabled={docAiBusy || !config?.docAiEnabled}
              onChange={handleDocScan}
            />
            <input
              ref={nativeCameraInputRef}
              type="file"
              accept="image/*"
              capture="environment"
              style={{ display: 'none' }}
              disabled={docAiBusy || !config?.docAiEnabled}
              onChange={handleDocScan}
            />
          </div>
        </div>

        {(docPreviewUrl || docFileName) && (
          <div className="doc-preview-bar">
            {docPreviewUrl && (
              <img src={docPreviewUrl} alt="Captured MCP card preview" className="camera-preview-thumb" />
            )}
            <div className="grow">
              <div style={{ fontSize: 12.5, fontWeight: 700 }}>{docFileName}</div>
              <div className="note" style={{ margin: 0 }}>
                {docAiBusy
                  ? 'Running Sarvam Document AI (sarvam-vision-v1) OCR & structured extraction…'
                  : docAiInfo?.ok
                    ? `Extracted via ${docAiInfo.model} (job ${docAiInfo.jobId}, ${docAiInfo.latencyMs}ms). Review & confirm below.`
                    : 'Ready for extraction.'}
              </div>
            </div>
            {!docAiBusy && (
              <button type="button" className="chip-sm" onClick={clearDocPreview} aria-label="Clear preview">
                <X size={12} />
              </button>
            )}
          </div>
        )}

        {cameraError && !cameraOpen && (
          <div className="note" style={{ marginTop: 6, color: 'var(--amber)' }}>{cameraError}</div>
        )}

        {docAiInfo?.ok && !docPreviewUrl && !docFileName && (
          <div className="note" style={{ marginTop: 6, color: 'var(--teal)' }}>
            Document AI extracted via <code>{docAiInfo.model}</code> (job {docAiInfo.jobId}, {docAiInfo.latencyMs}ms). Review &amp; confirm below.
          </div>
        )}
      </div>

      {cameraOpen && (
        <div className="camera-modal-backdrop" role="dialog" aria-modal="true" aria-label="MCP Card Camera Capture">
          <div className="camera-modal">
            <div className="row" style={{ justifyContent: 'space-between', alignItems: 'center', marginBottom: 8 }}>
              <strong style={{ fontSize: 14 }}><Camera size={15} style={{ verticalAlign: '-2px', marginRight: 6 }} />Capture Paper MCP Card / Lab Slip</strong>
              <button type="button" className="chip-sm" onClick={closeCameraModal} aria-label="Close camera">
                <X size={13} /> Close
              </button>
            </div>
            <div className="camera-stage">
              <video ref={cameraVideoRef} autoPlay playsInline muted className="camera-video" />
              <div className="camera-guide" aria-hidden="true">
                <span>Align MCP Card / Lab Slip inside frame</span>
              </div>
            </div>
            {cameraError && <p className="note" style={{ color: 'var(--stamp)', marginTop: 6 }}>{cameraError}</p>}
            <div className="row wrap" style={{ marginTop: 10, gap: 8 }}>
              <button type="button" className="action teal grow" onClick={captureCameraPhoto}>
                <Camera size={15} /> Capture &amp; Scan with Sarvam Vision
              </button>
              <button type="button" className="action quiet" onClick={flipCamera}>
                <RefreshCw size={14} /> Flip
              </button>
            </div>
          </div>
        </div>
      )}

      {translatedReadBack && (
        <div className="banner teal" style={{ marginTop: 8 }}>
          <strong><Languages size={13} style={{ verticalAlign: '-2px' }} /> Mayura Translated Read-Back ({translatedReadBack.lang} · {translatedReadBack.latencyMs}ms):</strong>
          <div style={{ marginTop: 4 }}>{translatedReadBack.text}</div>
        </div>
      )}

      {prismInfo?.ok && (
        <div className="banner teal" style={{ marginTop: 8 }}>
          <strong>Sarvam Prism Intake Guard</strong> ({prismInfo.latencyMs}ms · {prismInfo.inputTokens} in / 0 out tokens):
          {' '}Intent <code>{prismInfo.utteranceKind}</code> ({Math.round((prismInfo.utteranceConfidence || 0) * 100)}%)
          {' '}· Completeness <code>{prismInfo.completenessScore}/3</code>
          {prismInfo.separationReviewFlag && (
            <div style={{ marginTop: 4, fontWeight: 700, color: 'var(--stamp)' }}>
              Mother + Baby both detected ({Math.round((prismInfo.mentionsBothMotherAndBabyProb || 0) * 100)}%) — verify separate Mother/Child records below.
            </div>
          )}
        </div>
      )}

      {draft && (
        <ConfirmCard
          draft={draft}
          beneficiaries={beneficiaries}
          disclaimer={config?.disclaimer}
          onSpeak={(s) => generateReadBack(s)}
          onRecheck={(d) => api.preview(d).then((r) => { setDraft(r); pending.current = r; return r })}
          onConfirm={save}
          onCorrect={startCorrection}
          correcting={correctionMode && listening}
          onCancel={() => { window.speechSynthesis?.cancel(); setSpeakingNow(false); setDraft(null); setPrismInfo(null); pending.current = null; setTtsResult(null) }}
          busy={busy}
        />
      )}
    </>
  )
}
