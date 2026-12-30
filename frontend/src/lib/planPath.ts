import type { ReadyTrade } from '../api/insightsTypes'
import type { Bar } from './candles'

// Only full closed candles after arming. An OHLC touch cannot establish watcher status.
export function planPath(t: ReadyTrade, bars: readonly Bar[], now: number) {
  const first = Math.ceil(Date.parse(t.createdAt) / 300000) * 300
  const end = Math.floor(now / 300000) * 300
  const expires = Date.parse(t.expiresAt)
  const trigger = Number(t.triggerPrice),
    stop = Number(t.stopPrice),
    target = Number(t.target1)
  const sense = t.context?.triggerSense
  if (
    !Number.isFinite(first) ||
    !Number.isFinite(expires) ||
    !sense ||
    ![trigger, stop, target].every((x) => Number.isFinite(x) && x > 0)
  )
    return 'Path unavailable'
  if (now >= expires) return 'Expired · verify status'
  if (first >= end) return 'Awaiting first complete 5m bar'
  const path = bars.filter((b) => b.time >= first && b.time < end)
  if (
    path.length !== (end - first) / 300 ||
    path.some(
      (b, i) => b.time !== first + i * 300 || !(b.high >= b.close && b.close >= b.low && b.low > 0),
    )
  )
    return 'Incomplete 5m history'
  const long = t.direction === 'LONG'
  const above = sense === 'AT_OR_ABOVE'
  // A sell above the market (or a buy below it) can start with price already past target 1. Prices
  // there say nothing until the trigger was hit, so they are no warning before that.
  const start = Number(t.context?.priceAtArming)
  const startsPastTarget = start > 0 && (long ? start >= target : start <= target)
  let touched = false
  for (const b of path) {
    const invalid = long ? b.low <= stop : b.high >= stop
    const spent = (touched || !startsPastTarget) && (long ? b.high >= target : b.low <= target)
    const hit = above ? b.high >= trigger : b.low <= trigger
    if (invalid || spent) {
      if ((invalid && spent) || (!touched && hit))
        return 'Multiple levels in one bar · sequence unknown'
      return (
        (invalid ? 'Stop' : 'Target 1') +
        ' touched ' +
        (touched ? 'after trigger bar' : 'before trigger') +
        ' · verify status'
      )
    }
    touched ||= hit
  }
  if (touched)
    return (above ? path.at(-1)!.close >= trigger : path.at(-1)!.close <= trigger)
      ? 'Last close on trigger side · verify status'
      : 'Trigger touched then faded · reassess'
  const distance = Math.abs(path.at(-1)!.close - trigger)
  if (path.length < 2) return 'Watching · one completed bar'
  const previous = Math.abs(path.at(-2)!.close - trigger)
  return distance < previous
    ? 'Approaching trigger'
    : distance > previous
      ? 'Moving away from trigger'
      : 'Distance unchanged'
}
