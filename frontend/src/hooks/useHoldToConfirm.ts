import { useCallback, useEffect, useRef, useState } from 'react'

/** What a hold-to-confirm button needs. */
export interface HoldToConfirm {
  /** 0 to 1: how far the hold has got; drives the progress ring. */
  progress: number
  /** Whether the button is being held now. */
  holding: boolean
  /** Spread these on the button: pointer and keyboard (Space or Enter) both work. */
  handlers: {
    onPointerDown: (e: React.PointerEvent) => void
    onBlur: () => void
    onPointerUp: () => void
    onPointerLeave: () => void
    onPointerCancel: () => void
    onKeyDown: (e: React.KeyboardEvent) => void
    onKeyUp: (e: React.KeyboardEvent) => void
    onContextMenu: (e: React.MouseEvent) => void
  }
}

/**
 * A button that fires only after being held for {@code holdMs} (ADR-0051). Letting go early
 * cancels, so a stray tap on a phone does nothing. Uses animation frames for a smooth ring and
 * stops cleanly when the component unmounts.
 *
 * @param holdMs how long to hold
 * @param onConfirm called once when the hold completes
 * @param disabled when true, holding does nothing
 */
export function useHoldToConfirm(
  holdMs: number,
  onConfirm: () => void,
  disabled = false,
): HoldToConfirm {
  const [progress, setProgress] = useState(0)
  const [holding, setHolding] = useState(false)
  const frame = useRef<number | null>(null)
  const startedAt = useRef(0)
  const confirm = useRef(onConfirm)

  useEffect(() => {
    confirm.current = onConfirm
  }, [onConfirm])

  const stopTimer = useCallback(() => {
    if (frame.current != null) cancelAnimationFrame(frame.current)
    frame.current = null
  }, [])

  useEffect(() => stopTimer, [stopTimer])

  const cancel = useCallback(() => {
    stopTimer()
    setHolding(false)
    setProgress(0)
  }, [stopTimer])

  // A key release outside the button may never reach us. Never resume a suspended hold.
  useEffect(() => {
    window.addEventListener('blur', cancel)
    document.addEventListener('visibilitychange', cancel)
    return () => {
      window.removeEventListener('blur', cancel)
      document.removeEventListener('visibilitychange', cancel)
    }
  }, [cancel])

  const start = useCallback(() => {
    if (disabled || frame.current != null) return
    startedAt.current = performance.now()
    setHolding(true)
    const tick = (now: number) => {
      const done = Math.min(1, (now - startedAt.current) / holdMs)
      setProgress(done)
      if (done >= 1) {
        frame.current = null
        setHolding(false)
        confirm.current()
        return
      }
      frame.current = requestAnimationFrame(tick)
    }
    frame.current = requestAnimationFrame(tick)
  }, [disabled, holdMs])

  const isHoldKey = (key: string) => key === ' ' || key === 'Enter'

  return {
    progress,
    holding,
    handlers: {
      onPointerDown: (e) => {
        if (e.button === 0) start()
      },
      onBlur: cancel,
      onPointerUp: cancel,
      onPointerLeave: cancel,
      onPointerCancel: cancel,
      onKeyDown: (e) => {
        if (e.key === 'Escape') cancel()
        if (isHoldKey(e.key)) {
          e.preventDefault()
          if (!e.repeat) start()
        }
      },
      onKeyUp: (e) => {
        if (isHoldKey(e.key)) cancel()
      },
      // A long press on a phone would otherwise open the copy / share menu.
      onContextMenu: (e) => e.preventDefault(),
    },
  }
}
