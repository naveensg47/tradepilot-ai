import { Link } from 'react-router'
import { assetName } from '../lib/decisions'
import { formatPriceToTick } from '../lib/format'
import {
  liveResultText,
  liveResultTone,
  liveTradeLevels,
  type LiveTradeResult,
} from '../lib/liveTrade'
import { useOpenOnClick } from '../hooks/useOpenOnClick'
import { contractsLine, planLine, tradePath } from '../lib/trades'
import { RealMoneyBadge } from './RealMoneyBadge'
import { SideBadge } from './SideBadge'
import { TradeTypeBadge } from './TradeTypeBadge'

/**
 * The live trades beside a chart (ADR-0033, ADR-0114, ADR-0159): one block per waiting or open trade
 * with its side, size and profit or loss now, then entry, SL and TP1-TP3 as drawn on the chart, and
 * what the trade manager does next.
 */
export function LiveTradesStrip({
  results,
  tickSize,
  now,
}: {
  results: readonly LiveTradeResult[]
  tickSize?: string
  now: number
}) {
  const openOnClick = useOpenOnClick()
  if (results.length === 0) {
    return null
  }
  return (
    <ul
      className="divide-y divide-sky-500/20 rounded-lg border border-sky-500/40 bg-sky-500/10 px-3 text-sm text-sky-100"
      data-testid="live-trade"
      aria-label={results.length === 1 ? 'Live trade' : `${results.length} live trades`}
    >
      {results.map(({ trade: t, pnl }) => {
        const plan = planLine(t, now)
        return (
          <li
            key={t.id}
            className="-mx-3 cursor-pointer space-y-1 rounded px-3 py-2 hover:bg-sky-500/10"
            {...openOnClick(tradePath(t.id))}
          >
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <SideBadge sell={t.direction === 'SHORT'} />
              <Link to={tradePath(t.id)} className="font-semibold hover:underline">
                {results.length > 1 && `#${t.id} `}
                {assetName(t.symbol)} · {contractsLine(t)}
              </Link>
              <TradeTypeBadge type={t.tradeType} inferred={t.tradeTypeInferred} />
              <RealMoneyBadge venue={t.venue} />
              <span
                className={`ml-auto font-semibold tabular-nums ${liveResultTone(pnl)}`}
                title={pnl ? 'Profit or loss now, before fees' : undefined}
              >
                {liveResultText(t, pnl)}
              </span>
            </div>
            <ul className="flex flex-wrap gap-x-4 gap-y-1 tabular-nums">
              {liveTradeLevels(t).map((l) => (
                <li key={l.title} className={LEVEL_TONE[l.kind]}>
                  {shortTitle(l.title)} {formatPriceToTick(String(l.price), tickSize)}
                </li>
              ))}
            </ul>
            <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-sky-100/80">
              {t.strategy && <span title={t.strategy.meaning}>Strategy: {t.strategy.name}</span>}
              {plan && <span>{plan}</span>}
              <Link to={tradePath(t.id)} className="underline">
                Manage
              </Link>
              <Link to={`/insights/${t.decisionId}`} className="underline">
                Why
              </Link>
            </p>
          </li>
        )
      })}
    </ul>
  )
}

/** The colours of the lines on the chart, lightened for text. */
const LEVEL_TONE: Partial<Record<ReturnType<typeof liveTradeLevels>[number]['kind'], string>> = {
  entry: 'text-sky-200',
  stop: 'text-rose-300',
  target: 'text-emerald-300',
}

/** The line title without the type in front ("Swing TP1" to "TP1"); the badge shows the type. */
function shortTitle(title: string): string {
  return title.replace(/^(Scalp|Intraday|Swing) /, '')
}
