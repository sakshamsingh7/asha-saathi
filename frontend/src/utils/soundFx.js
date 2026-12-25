let sharedCtx = null
let enabled = true

function ctx() {
  if (!enabled || typeof window === 'undefined') return null
  const AC = window.AudioContext || window.webkitAudioContext
  if (!AC) return null
  if (!sharedCtx) sharedCtx = new AC()
  if (sharedCtx.state === 'suspended') {
    sharedCtx.resume().catch(() => {})
  }
  return sharedCtx
}

function tone(freq, startOffset, duration, type = 'sine', gainPeak = 0.06) {
  const c = ctx()
  if (!c) return
  try {
    const now = c.currentTime + startOffset
    const osc = c.createOscillator()
    const g = c.createGain()
    osc.type = type
    osc.frequency.setValueAtTime(freq, now)
    g.gain.setValueAtTime(0.0001, now)
    g.gain.exponentialRampToValueAtTime(gainPeak, now + 0.015)
    g.gain.exponentialRampToValueAtTime(0.0001, now + duration)
    osc.connect(g)
    g.connect(c.destination)
    osc.start(now)
    osc.stop(now + duration + 0.02)
  } catch { /* audio autoplay blocked before gesture */ }
}

export const soundFx = {
  setEnabled(val) { enabled = !!val },
  isEnabled() { return enabled },
  tap() {
    tone(540, 0, 0.055, 'sine', 0.035)
  },
  recordStart() {
    tone(440, 0, 0.09, 'sine', 0.055)
    tone(660, 0.08, 0.14, 'triangle', 0.06)
  },
  recordStop() {
    tone(587, 0, 0.08, 'sine', 0.05)
    tone(440, 0.07, 0.12, 'sine', 0.045)
  },
  aiReady() {
    tone(523.25, 0, 0.10, 'sine', 0.045)
    tone(659.25, 0.08, 0.12, 'sine', 0.045)
    tone(783.99, 0.16, 0.18, 'triangle', 0.05)
  },
  confirmSuccess() {
    tone(587.33, 0, 0.10, 'sine', 0.05)
    tone(880, 0.09, 0.22, 'triangle', 0.055)
  },
  errorSoft() {
    tone(310, 0, 0.11, 'sine', 0.05)
    tone(250, 0.10, 0.16, 'sine', 0.05)
  }
}
