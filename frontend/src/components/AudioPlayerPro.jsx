import { useEffect, useRef, useState } from 'react'
import { Play, Pause, RotateCcw, Download, Flag, RefreshCw, ShieldCheck, AlertTriangle, Copy, Check } from 'lucide-react'
import { soundFx } from '../utils/soundFx.js'

/**
 * Premium Bulbul v4 Pro audio player.
 * Supports single WAV/MP3 base64 or ordered multi-chunk playback (for non-WAV >500-char outputs),
 * real-time audio progress bar, animated sound bars, AI-voice disclosure, request_id & warnings.
 */
export default function AudioPlayerPro({
  result,
  title = 'Bulbul v4 Pro Audio',
  autoPlay = false,
  onEnded,
  onRegenerate,
  onReportIssue,
  regenerating = false,
  compact = false
}) {
  const [playing, setPlaying] = useState(false)
  const [progress, setProgress] = useState(0)
  const [duration, setDuration] = useState(0)
  const [currentTime, setCurrentTime] = useState(0)
  const [chunkIdx, setChunkIdx] = useState(0)
  const [copiedId, setCopiedId] = useState(false)

  const audioRef = useRef(null)
  const queueRef = useRef([])

  const mime = result?.audioMimeType || 'audio/wav'
  const codec = result?.codec || 'wav'
  const hasStitchedWav = codec === 'wav' && !!result?.audioBase64
  const chunks = hasStitchedWav
    ? [result.audioBase64]
    : (result?.audioChunksBase64?.length ? result.audioChunksBase64 : (result?.audioBase64 ? [result.audioBase64] : []))

  useEffect(() => {
    stopAudio()
    queueRef.current = chunks
    setChunkIdx(0)
    setProgress(0)
    setCurrentTime(0)
    setDuration(0)
    if (autoPlay && chunks.length > 0) {
      playChunk(0)
    }
    return () => stopAudio()
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [result?.audioBase64, result?.requestId])

  const stopAudio = () => {
    if (audioRef.current) {
      audioRef.current.pause()
      audioRef.current.onended = null
      audioRef.current.ontimeupdate = null
      audioRef.current = null
    }
    setPlaying(false)
  }

  const playChunk = (index) => {
    const list = queueRef.current
    if (!list || index >= list.length) {
      setPlaying(false)
      setProgress(100)
      onEnded?.()
      return
    }
    stopAudio()
    const audio = new Audio(`data:${mime};base64,${list[index]}`)
    audioRef.current = audio
    setChunkIdx(index)

    audio.onloadedmetadata = () => {
      if (Number.isFinite(audio.duration)) setDuration(audio.duration)
    }
    audio.ontimeupdate = () => {
      setCurrentTime(audio.currentTime || 0)
      if (audio.duration && Number.isFinite(audio.duration)) {
        setProgress(Math.min(100, (audio.currentTime / audio.duration) * 100))
      }
    }
    audio.onended = () => {
      if (index + 1 < list.length) {
        playChunk(index + 1)
      } else {
        setPlaying(false)
        setProgress(100)
        onEnded?.()
      }
    }
    audio.onerror = () => {
      setPlaying(false)
    }
    audio.play()
      .then(() => setPlaying(true))
      .catch(() => setPlaying(false))
  }

  const togglePlay = () => {
    soundFx.tap()
    if (playing && audioRef.current) {
      audioRef.current.pause()
      setPlaying(false)
      return
    }
    if (audioRef.current && audioRef.current.paused && audioRef.current.currentTime > 0 && audioRef.current.currentTime < (audioRef.current.duration || 999)) {
      audioRef.current.play().then(() => setPlaying(true)).catch(() => {})
      return
    }
    playChunk(0)
  }

  const replay = () => {
    soundFx.tap()
    playChunk(0)
  }

  const seek = (e) => {
    const audio = audioRef.current
    if (!audio || !audio.duration || !Number.isFinite(audio.duration)) return
    const rect = e.currentTarget.getBoundingClientRect()
    const pct = Math.max(0, Math.min(1, (e.clientX - rect.left) / rect.width))
    audio.currentTime = pct * audio.duration
    setCurrentTime(audio.currentTime)
    setProgress(pct * 100)
  }

  const downloadClip = () => {
    if (!result?.audioBase64) return
    soundFx.tap()
    const a = document.createElement('a')
    a.href = `data:${mime};base64,${result.audioBase64}`
    a.download = `bulbul-v4-pro-${result.speaker || 'voice'}.${codec}`
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
  }

  const copyReqId = () => {
    if (!result?.requestId) return
    navigator.clipboard?.writeText(result.requestId).catch(() => {})
    setCopiedId(true)
    setTimeout(() => setCopiedId(false), 1600)
  }

  const fmt = (sec) => {
    if (!sec || !Number.isFinite(sec)) return '0:00'
    const m = Math.floor(sec / 60)
    const s = Math.floor(sec % 60)
    return `${m}:${String(s).padStart(2, '0')}`
  }

  if (!result) return null

  return (
    <div className={`player-pro ${compact ? 'compact' : ''}`} data-playing={playing}>
      <div className="player-pro-head">
        <div className="player-pro-title">
          <strong>{title}</strong>
          <span className="player-pro-meta">
            {result.speaker} · {result.languageCode} · {result.deliveryMode?.toUpperCase() || 'REST'} · {codec.toUpperCase()} {result.sampleRate ? `${Math.round(result.sampleRate / 100) / 10}kHz` : ''}
          </span>
        </div>
        <div className="player-pro-badges">
          {result.latencyMs > 0 && <span className="pill-metric">{result.latencyMs} ms</span>}
          {result.chunkCount > 1 && <span className="pill-metric accent">{result.chunkCount} chunks</span>}
        </div>
      </div>

      {result.ok && chunks.length > 0 ? (
        <>
          <div className="player-controls-row">
            <button type="button" className="play-circle" onClick={togglePlay} aria-label={playing ? 'Pause' : 'Play'}>
              {playing ? <Pause size={18} /> : <Play size={18} style={{ marginLeft: 2 }} />}
            </button>

            <div className="player-track-wrap">
              <div className="player-eq" data-active={playing}>
                {Array.from({ length: 18 }).map((_, i) => (
                  <span key={i} style={{ animationDelay: `${(i % 7) * 0.11}s` }} />
                ))}
              </div>
              <div
                className="player-bar-bg seekable"
                role="slider"
                aria-label="Audio playback position"
                aria-valuemin={0}
                aria-valuemax={100}
                aria-valuenow={Math.round(progress)}
                onClick={seek}
              >
                <div className="player-bar-fill" style={{ width: `${progress}%` }} />
              </div>
              <div className="player-time-row">
                <span>{fmt(currentTime)}{chunks.length > 1 ? ` · Part ${chunkIdx + 1}/${chunks.length}` : ''}</span>
                <span>{fmt(duration)}</span>
              </div>
            </div>
          </div>

          <div className="player-actions-row">
            <button type="button" className="chip-sm" onClick={replay}>
              <RotateCcw size={13} /> Replay
            </button>
            {onRegenerate && (
              <button type="button" className="chip-sm" onClick={onRegenerate} disabled={regenerating}>
                <RefreshCw size={13} className={regenerating ? 'spin' : ''} /> {regenerating ? 'Generating…' : 'New take'}
              </button>
            )}
            <button type="button" className="chip-sm" onClick={downloadClip}>
              <Download size={13} /> Save .{codec}
            </button>
            {onReportIssue && (
              <button type="button" className="chip-sm warn" onClick={() => onReportIssue(result)}>
                <Flag size={13} /> Report issue
              </button>
            )}
          </div>
        </>
      ) : (
        <div className="flag RED" style={{ marginTop: 8 }}>
          <strong>{result.errorCode || 'TTS_FAILED'} {result.httpStatus ? `(HTTP ${result.httpStatus})` : ''}</strong>
          <small>{result.error || 'Audio generation failed.'}</small>
        </div>
      )}

      {result.requestId && (
        <div className="telemetry-line">
          <span>request_id: <code>{result.requestId}</code></span>
          <button type="button" className="icon-copy" onClick={copyReqId} title="Copy request_id">
            {copiedId ? <Check size={12} /> : <Copy size={12} />}
          </button>
        </div>
      )}

      {(result.warnings?.length > 0 || result.localValidationWarnings?.length > 0) && (
        <div className="warning-box">
          <AlertTriangle size={14} style={{ flexShrink: 0, marginTop: 2 }} />
          <div>
            {result.warnings?.map((w, i) => <div key={`api-${i}`}><strong>API warning:</strong> {w}</div>)}
            {result.localValidationWarnings?.map((w, i) => <div key={`loc-${i}`}>{w}</div>)}
          </div>
        </div>
      )}

      <div className="ai-disclosure">
        <ShieldCheck size={13} style={{ flexShrink: 0 }} />
        <span>{result.aiVoiceDisclosure || 'AI-generated voice via Sarvam Bulbul v4 Pro (not a human recording).'}</span>
      </div>
    </div>
  )
}
