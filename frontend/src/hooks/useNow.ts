import { useEffect, useState } from 'react'

/**
 * Returns the current time and refreshes it on an interval, so "updated 3 s ago" labels move even
 * when no data arrives.
 *
 * @param intervalMs refresh period, one second by default
 */
export function useNow(intervalMs = 1000): number {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), intervalMs)
    return () => window.clearInterval(id)
  }, [intervalMs])
  return now
}
