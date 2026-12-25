import { Wifi, WifiOff, Sparkles, Mic, Volume2, Database } from 'lucide-react'

export default function StatusStrip({ status, apiError, onRetry }) {
  const dbLabel = status?.database || 'Persistent DB'
  return (
    <div className="status-strip">
      <span className="status-chip" data-ok={apiError ? 'false' : 'true'}>
        <span className="dot" />
        {apiError ? <WifiOff size={12} /> : <Wifi size={12} />}
        {apiError ? 'Backend offline' : 'Backend up'}
      </span>
      <span className="status-chip" data-ok={apiError ? 'false' : 'true'}>
        <span className="dot" />
        <Database size={12} />
        {dbLabel}
      </span>
      <span className="status-chip" data-ok={status?.cloudSpeechEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <Mic size={12} />
        {status?.cloudSpeechEnabled ? 'Saaras v4 STT' : 'Browser Mic'}
      </span>
      <span className="status-chip" data-ok={status?.sarvamEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <Sparkles size={12} />
        {status?.sarvamEnabled ? 'Sarvam-105B' : 'Rules-only'}
      </span>
      <span className="status-chip" data-ok={status?.voiceEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <Volume2 size={12} />
        {status?.voiceEnabled ? (status?.voiceModel || 'bulbul:v4-pro') : 'Browser TTS'}
      </span>
      {apiError && (
        <button type="button" className="chip-sm" onClick={onRetry}>Retry</button>
      )}
    </div>
  )
}
