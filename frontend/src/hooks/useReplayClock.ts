import { useCallback, useEffect, useRef, useState } from 'react'
import type { Speed } from '../lib/dayReplay'

/** How often the clock moves while playing, in milliseconds (4 times a second). */
const TICK_MS = 250

/** The day replay's playback clock (ADR-0066). Times are seconds since 1970. */
export interface ReplayClock {
  clock: number
  playing: boolean
  speed: Speed
  play: () => void
  pause: () => void
  seek: (at: number) => void
  setSpeed: (speed: Speed) => void
}

/**
 * A clock that runs from {@code start} to {@code end} at {@code speed} market seconds per real
 * second while playing, and stops at the end. Give the player a new React key for a new day, so the
 * clock starts again.
 *
 * @param start where playback begins
 * @param end where it stops
 * @param firstSpeed the speed it starts with
 */
export function useReplayClock(start: number, end: number, firstSpeed: Speed = 10): ReplayClock {
  const [clock, setClock] = useState(start)
  const [playing, setPlaying] = useState(false)
  const [speed, setSpeed] = useState<Speed>(firstSpeed)
  const last = useRef<number>(0)

  useEffect(() => {
    if (!playing) {
      return
    }
    last.current = performance.now()
    const id = window.setInterval(() => {
      const now = performance.now()
      const elapsed = (now - last.current) / 1000
      last.current = now
      setClock((c) => {
        const next = c + elapsed * speed
        if (next >= end) {
          setPlaying(false)
          return end
        }
        return next
      })
    }, TICK_MS)
    return () => window.clearInterval(id)
  }, [playing, speed, end])

  const play = useCallback(() => {
    setClock((c) => (c >= end ? start : c))
    setPlaying(true)
  }, [start, end])
  const pause = useCallback(() => setPlaying(false), [])
  const seek = useCallback(
    (at: number) => setClock(Math.min(end, Math.max(start, at))),
    [start, end],
  )
  return { clock, playing, speed, play, pause, seek, setSpeed }
}
