import { Link } from 'react-router'
import type { IndexTrade } from '../../api/indexesTypes'
import { formatWhen } from '../../lib/format'
import {
  INDEX_EXIT_LABELS,
  indexName,
  indexPrice,
  legName,
  premium,
  rupees,
  signedRupees,
  tradingDay,
} from '../../lib/indexes'
import { moneyTone } from '../../lib/money'
import { TradeTypeBadge } from '../TradeTypeBadge'

/**
 * One paper trade: what was traded, its result in rupees after charges, and on opening it the plan,
 * the reason and every option or future in it.
 *
 * @param onSelect when given, the row draws the trade on the chart instead of opening
 */
export function TradeRow({
  trade: t,
  selected = false,
  onSelect,
}: {
  trade: IndexTrade
  selected?: boolean
  onSelect?: () => void
}) {
  const when = t.state === 'CLOSED' ? t.closedAt : t.openedAt
  const head = (
    <span className="flex w-full flex-wrap items-center gap-x-3 gap-y-1 text-left text-sm">
      <DirectionBadge up={t.side === 'BUY'} />
      <span className="font-medium">{indexName(t.market)}</span>
      <TradeTypeBadge type={t.type} />
      <span className="text-slate-400">{t.legs.map(legName).join(' + ')}</span>
      <span className="ml-auto flex items-baseline gap-3">
        <span className="text-xs text-slate-400">
          {t.state === 'WAITING'
            ? 'Waiting to start'
            : t.state === 'OPEN'
              ? 'Running'
              : t.exitReason && INDEX_EXIT_LABELS[t.exitReason]}
          {when && ` · ${formatWhen(when)}`}
        </span>
        <span className={`font-semibold tabular-nums ${moneyTone(t.netRupees)}`}>
          {t.state === 'WAITING' ? '' : signedRupees(t.netRupees)}
        </span>
      </span>
    </span>
  )
  if (onSelect) {
    return (
      <li>
        <button
          type="button"
          aria-pressed={selected}
          onClick={onSelect}
          className={`w-full rounded px-2 py-2.5 hover:bg-slate-800/60 ${selected ? 'bg-slate-800' : ''}`}
        >
          {head}
        </button>
      </li>
    )
  }
  return (
    <li>
      <details>
        <summary className="cursor-pointer list-none rounded px-2 py-2.5 hover:bg-slate-800/60">
          {head}
        </summary>
        <Plan trade={t} />
        {t.state === 'CLOSED' && (
          <Link
            to={`/zerodha/trades/${t.id}`}
            className="mb-4 ml-2 inline-block text-sm text-sky-300 hover:underline"
          >
            Play it back
          </Link>
        )}
      </details>
    </li>
  )
}

/**
 * Whether the trade earns when the index goes up or down. Not "Buy" or "Sell": a trade on a fall can
 * be a bought put, and both words in one row would contradict each other.
 */
function DirectionBadge({ up }: { up: boolean }) {
  return (
    <span
      title={up ? 'Earns when the index rises' : 'Earns when the index falls'}
      className={`inline-block w-14 shrink-0 rounded-md py-0.5 text-center text-xs font-semibold ${
        up ? 'bg-emerald-500/15 text-emerald-300' : 'bg-rose-500/15 text-rose-300'
      }`}
    >
      {up ? 'Up' : 'Down'}
    </span>
  )
}

/** The plan, the reason and the money of one trade. */
export function Plan({ trade: t }: { trade: IndexTrade }) {
  const futures = t.legs.every((leg) => leg.kind === 'FUT')
  return (
    <div className="space-y-3 px-2 pt-1 pb-4 text-sm">
      <p className="text-slate-300">
        <span className="font-medium">{t.strategy}.</span> {t.reason}
      </p>
      <dl className="grid grid-cols-2 gap-3 tabular-nums sm:grid-cols-4">
        <Fact label="Index at entry" value={indexPrice(t.entryIndex)} />
        {t.state === 'CLOSED' && <Fact label="Index at exit" value={indexPrice(t.exitIndex)} />}
        <Fact label="Stop-loss" value={indexPrice(t.stopIndex)} />
        <Fact label="Target" value={indexPrice(t.targetIndex)} />
        <Fact
          label={futures ? 'Loss at the stop' : 'Most it can lose'}
          value={t.maxLossRupees == null ? 'No fixed limit' : rupees(t.maxLossRupees)}
        />
        <Fact label="Before charges" value={signedRupees(t.grossRupees)} />
        <Fact label="Charges" value={t.chargesRupees == null ? '–' : rupees(t.chargesRupees)} />
      </dl>
      <ul className="space-y-1 text-slate-300 tabular-nums">
        {t.legs.map((leg, i) => (
          <li key={i}>
            {legName(leg)}, {leg.units} units
            {leg.expiry && `, ends ${tradingDay(leg.expiry)}`}: {price(leg, leg.entry)} →{' '}
            {price(leg, leg.exit ?? leg.last)}
          </li>
        ))}
      </ul>
      {t.estimated && (
        <p className="text-xs text-amber-200">
          {futures
            ? 'Prices are those of the index, and charges are estimated, until Kite is connected.'
            : 'Option prices are worked out, not real quotes, until Kite is connected.'}
        </p>
      )}
    </div>
  )
}

/** A leg's price: an index level for a future, rupees for an option. */
function price(leg: IndexTrade['legs'][number], value: number | null): string {
  return leg.kind === 'FUT' ? indexPrice(value) : premium(value)
}

/** One number with its name. */
function Fact({ label, value }: { label: string; value: string }) {
  return (
    <div>
      <dt className="text-xs text-slate-400">{label}</dt>
      <dd className="font-semibold text-slate-100">{value}</dd>
    </div>
  )
}
