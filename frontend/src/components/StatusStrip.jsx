import {
  Wifi, WifiOff, Sparkles, Mic, Volume2, Database,
  ShieldCheck, Layers, Languages, Camera, Radio
} from 'lucide-react'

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
        <Radio size={12} />
        {status?.cloudSpeechEnabled ? 'Saaras v4' : 'Browser Mic'}
      </span>
      <span className="status-chip" data-ok={status?.dictateEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <Mic size={12} />
        {status?.dictateEnabled ? 'Dictate' : 'Dictate off'}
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
      <span className="status-chip" data-ok={status?.prismEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <ShieldCheck size={12} />
        {status?.prismEnabled ? 'Sarvam Prism' : 'Prism off'}
      </span>
      <span className="status-chip" data-ok={status?.tokenFactoryEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <Layers size={12} />
        {status?.tokenFactoryEnabled ? 'Token Factory' : 'TF off'}
      </span>
      <span className="status-chip" data-ok={status?.translateEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <Languages size={12} />
        {status?.translateEnabled ? 'Mayura (10 langs)' : 'Translate off'}
      </span>
      <span className="status-chip" data-ok={status?.docAiEnabled ? 'true' : 'partial'}>
        <span className="dot" />
        <Camera size={12} />
        {status?.docAiEnabled ? 'Document AI' : 'Doc AI off'}
      </span>
      {apiError && (
        <button type="button" className="chip-sm" onClick={onRetry}>Retry</button>
      )}
    </div>
  )
}
