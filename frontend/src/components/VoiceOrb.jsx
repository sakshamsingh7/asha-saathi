import { useEffect, useRef } from 'react'
import { Mic, Square, Volume2, Sparkles } from 'lucide-react'

/**
 * Premium reactive Voice Orb with real-time Web Audio AnalyserNode bars.
 * States: 'idle' | 'listening' | 'processing' | 'speaking'
 */
export default function VoiceOrb({
  state = 'idle',
  analyser = null,
  timerText = '',
  label = 'Bolne ke liye dabaiye',
  sublabel = '',
  onClick,
  disabled = false
}) {
  const canvasRef = useRef(null)
  const rafRef = useRef(null)

  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    const width = 260
    const height = 52
    canvas.width = width * dpr
    canvas.height = height * dpr
    ctx.scale(dpr, dpr)

    const bars = 28
    const freqData = analyser ? new Uint8Array(analyser.frequencyBinCount) : null
    let phase = 0

    const draw = () => {
      ctx.clearRect(0, 0, width, height)
      phase += state === 'listening' ? 0.12 : state === 'speaking' ? 0.10 : state === 'processing' ? 0.09 : 0.03

      if (analyser && freqData && (state === 'listening' || state === 'speaking')) {
        analyser.getByteFrequencyData(freqData)
      }

      const barW = 4
      const gap = (width - bars * barW) / (bars - 1)

      for (let i = 0; i < bars; i++) {
        const normPos = Math.sin((i / (bars - 1)) * Math.PI)
        let energy = 0.12

        if (analyser && freqData && (state === 'listening' || state === 'speaking')) {
          const bin = Math.min(freqData.length - 1, Math.floor((i / bars) * (freqData.length * 0.55)))
          const raw = freqData[bin] / 255
          energy = Math.max(0.14, raw * 0.92 + Math.abs(Math.sin(phase + i * 0.35)) * 0.16)
        } else if (state === 'listening') {
          energy = 0.25 + Math.abs(Math.sin(phase * 1.4 + i * 0.45)) * 0.65
        } else if (state === 'speaking') {
          energy = 0.22 + Math.abs(Math.sin(phase * 1.2 + i * 0.38) * Math.cos(phase * 0.7 - i * 0.2)) * 0.72
        } else if (state === 'processing') {
          const wave = Math.sin(phase * 2 - i * 0.35)
          energy = 0.2 + ((wave + 1) / 2) * 0.55
        } else {
          energy = 0.10 + ((Math.sin(phase + i * 0.25) + 1) / 2) * 0.12
        }

        const h = Math.max(5, energy * normPos * (height - 8) + 4)
        const x = i * (barW + gap)
        const y = (height - h) / 2

        const grad = ctx.createLinearGradient(0, y, 0, y + h)
        if (state === 'listening') {
          grad.addColorStop(0, '#ff6b57')
          grad.addColorStop(1, '#c81e1e')
        } else if (state === 'speaking') {
          grad.addColorStop(0, '#14b8a6')
          grad.addColorStop(1, '#2563eb')
        } else if (state === 'processing') {
          grad.addColorStop(0, '#a78bfa')
          grad.addColorStop(1, '#4f46e5')
        } else {
          grad.addColorStop(0, 'rgba(79,70,229,0.45)')
          grad.addColorStop(1, 'rgba(15,122,107,0.35)')
        }

        ctx.fillStyle = grad
        ctx.beginPath()
        if (ctx.roundRect) {
          ctx.roundRect(x, y, barW, h, 3)
        } else {
          ctx.rect(x, y, barW, h)
        }
        ctx.fill()
      }

      rafRef.current = requestAnimationFrame(draw)
    }

    rafRef.current = requestAnimationFrame(draw)
    return () => {
      if (rafRef.current) cancelAnimationFrame(rafRef.current)
    }
  }, [state, analyser])

  const Icon = state === 'listening'
    ? Square
    : state === 'speaking'
      ? Volume2
      : state === 'processing'
        ? Sparkles
        : Mic

  return (
    <div className="orb-stage" data-state={state}>
      <div className="orb-container">
        <div className="orb-aurora orb-aurora-1" />
        <div className="orb-aurora orb-aurora-2" />
        <div className="orb-ring-outer" />
        <button
          type="button"
          className="orb-btn"
          data-state={state}
          onClick={onClick}
          disabled={disabled}
          aria-label={label}
        >
          <span className="orb-icon">
            <Icon size={state === 'listening' ? 24 : 30} />
          </span>
          <span className="orb-btn-label">{label}</span>
          {timerText && <span className="orb-timer">{timerText}</span>}
        </button>
      </div>

      <canvas
        ref={canvasRef}
        className="orb-visualizer"
        style={{ width: 260, height: 52 }}
        aria-hidden="true"
      />

      {sublabel && <p className="orb-sublabel">{sublabel}</p>}
    </div>
  )
}
