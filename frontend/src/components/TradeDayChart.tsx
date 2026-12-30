import { useQuery } from '@tanstack/react-query'
import { useState } from 'react'
import type { Trade } from '../api/autopilotTypes'
import { fetchDayReplay } from '../api/reportsApi'
import { useInstruments } from '../hooks/useInstruments'
import { yesterday } from '../lib/dayReplay'
import { formatPriceToTick } from '../lib/format'
import { CandleChart } from './CandleChart'

/**
 * The chart of the day a finished trade was opened or closed, with its entry and exit marked. Used by
 * the trade's own page (ADR-0171) and the journal. A trade over two days gets a choice of day.
 */
export function TradeDayChart({ trade: t }: { trade: Trade }) {
  const tick = useInstruments()[t.symbol]?.tickSize
  const dates = [
    ...new Set(
      [t.openedAt, t.closedAt].flatMap((x) =>
        x && Number.isFinite(Date.parse(x)) ? [yesterday(Date.parse(x) + 86400000)] : [],
      ),
    ),
  ]
  const [date, setDate] = useState(dates[0])
  const replay = useQuery({
    queryKey: ['reports', 'day-replay', t.symbol, date],
    queryFn: () => fetchDayReplay(t.symbol, date),
    enabled: !!date,
  })
  const day = replay.data
  const bars =
    day?.symbol === t.symbol && day.date === date && !replay.error
      ? day.candles.map((c) => ({ ...c, volume: 0 }))
      : []
  const markers = (
    [
      ['Entry', t.openedAt, t.entryPrice],
      ['Exit', t.closedAt, t.exitPrice],
    ] as const
  ).flatMap(([label, at, price]) => {
    const size = day?.candleSize === '1m' ? 60 : 300
    const time = at ? Math.floor(Date.parse(at) / 1000 / size) * size : NaN
    return bars.some((b) => b.time === time)
      ? [{ time, kind: 'step' as const, text: label + ' ' + formatPriceToTick(price, tick) }]
      : []
  })
  return (
    <div className="space-y-3">
      {dates.length > 1 && (
        <select
          aria-label="Trade chart date"
          value={date}
          onChange={(e) => setDate(e.target.value)}
        >
          {dates.map((x) => (
            <option key={x}>{x}</option>
          ))}
        </select>
      )}
      {bars.length ? (
        <>
          <CandleChart
            bars={bars}
            markers={markers}
            tickSize={tick}
            title={t.symbol + ' · ' + date + ' · ' + day?.candleSize}
            resetKey={t.id + '-' + date}
            visibleBars={bars.length}
            showVolume={false}
            heightClass="h-72"
          />
          <p className="text-xs">
            {markers.map((m) => m.text).join(' · ') || 'No matching fill candles on this date'} ·
            India time
          </p>
        </>
      ) : (
        <p>{replay.isFetching ? 'Loading replay…' : 'No matching chart history'}</p>
      )}
    </div>
  )
}
