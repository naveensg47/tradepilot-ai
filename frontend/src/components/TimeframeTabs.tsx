import type { ChartTimeframe } from '../api/types'
import { CONTEXT_TIMEFRAMES, ENTRY_TIMEFRAMES } from '../lib/candles'

/** Props of {@link TimeframeTabs}. */
interface TimeframeTabsProps {
  value: ChartTimeframe
  onChange: (timeframe: ChartTimeframe) => void
  /**
   * Sizes this server cannot draw, each with a plain reason shown on the disabled button (U03:
   * "unavailable 3m disabled with reason").
   */
  unavailable?: Partial<Record<ChartTimeframe, string>>
}

/** Button label of a size: 1D for a day, the code otherwise. */
function label(tf: ChartTimeframe): string {
  return tf === '1d' ? '1D' : tf
}

/**
 * Two rows of buttons that switch the chart's candle size: small sizes for timing an entry (1m,
 * 3m, 5m) and bigger ones for the context (15m, 1h, 4h, 1D). A size the server cannot draw stays
 * visible but disabled, with its reason on hover and for screen readers.
 */
export function TimeframeTabs({ value, onChange, unavailable = {} }: TimeframeTabsProps) {
  /** One group of buttons with its caption. */
  const group = (caption: string, sizes: readonly ChartTimeframe[]) => (
    <div role="group" aria-label={caption} className="flex items-center gap-1">
      <span className="mr-1 text-xs text-slate-500">{caption}</span>
      {sizes.map((tf) => {
        const reason = unavailable[tf]
        return (
          <button
            key={tf}
            type="button"
            aria-pressed={tf === value}
            disabled={reason != null}
            title={reason}
            aria-label={reason ? `${label(tf)}: ${reason}` : undefined}
            onClick={() => onChange(tf)}
            className={`rounded-md px-2.5 py-1 text-sm disabled:cursor-not-allowed disabled:text-slate-600 disabled:line-through ${
              tf === value ? 'bg-sky-500/20 text-sky-200' : 'text-slate-400 hover:bg-slate-800'
            }`}
          >
            {label(tf)}
          </button>
        )
      })}
    </div>
  )
  return (
    <div
      role="group"
      aria-label="Timeframe"
      className="flex flex-wrap items-center gap-x-4 gap-y-1"
    >
      {group('Entry', ENTRY_TIMEFRAMES)}
      {group('Big picture', CONTEXT_TIMEFRAMES)}
    </div>
  )
}
