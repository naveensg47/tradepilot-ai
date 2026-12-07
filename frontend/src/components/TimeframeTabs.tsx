import type { ChartTimeframe } from '../api/types'
import { CHART_TIMEFRAMES } from '../lib/candles'

/** Props of {@link TimeframeTabs}. */
interface TimeframeTabsProps {
  value: ChartTimeframe
  onChange: (timeframe: ChartTimeframe) => void
}

/** Row of buttons that switches the chart's candle size. */
export function TimeframeTabs({ value, onChange }: TimeframeTabsProps) {
  return (
    <div role="group" aria-label="Timeframe" className="flex gap-1">
      {CHART_TIMEFRAMES.map((tf) => (
        <button
          key={tf}
          type="button"
          aria-pressed={tf === value}
          onClick={() => onChange(tf)}
          className={`rounded-md px-2.5 py-1 text-sm ${
            tf === value ? 'bg-sky-500/20 text-sky-200' : 'text-slate-400 hover:bg-slate-800'
          }`}
        >
          {tf === '1d' ? '1D' : tf}
        </button>
      ))}
    </div>
  )
}
