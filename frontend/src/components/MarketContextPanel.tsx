import type { MarketContext } from '../api/types'
import { formatCompact } from '../lib/format'

/** Props of {@link MarketContextPanel}. */
interface MarketContextPanelProps {
  context: MarketContext | undefined
}

/** Signed percentage text, for example "+0.0100%". */
function percent(value: string | null): string {
  if (value == null || Number.isNaN(Number(value))) {
    return '—'
  }
  const n = Number(value)
  return `${n > 0 ? '+' : ''}${n.toFixed(4)}%`
}

/** Signed compact USD amount, for example "+1.2M". */
function signedUsd(value: string | null): string {
  if (value == null || Number.isNaN(Number(value))) {
    return '—'
  }
  return `${Number(value) > 0 ? '+' : ''}${formatCompact(value)}`
}

/**
 * Funding rate and open interest: the same derivatives context the AI sees. Positive funding means
 * longs pay shorts (the long side is crowded); open interest rising with price means new money is
 * joining the move.
 */
export function MarketContextPanel({ context }: MarketContextPanelProps) {
  return (
    <section className="rounded-xl border border-slate-800 bg-slate-900/60 p-4">
      <h2 className="mb-3 text-sm font-medium text-slate-400">Funding and open interest</h2>
      {context && !context.available ? (
        <p className="text-sm text-slate-400">Not available from the exchange right now.</p>
      ) : (
        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
          <dt className="text-slate-400">Funding rate</dt>
          <dd className="text-right font-mono">{percent(context?.fundingRatePct ?? null)}</dd>
          <dt className="text-slate-400">Open interest</dt>
          <dd className="text-right font-mono">{formatCompact(context?.openInterestUsd)} USD</dd>
          <dt className="text-slate-400">OI change 6h</dt>
          <dd className="text-right font-mono">
            {signedUsd(context?.openInterestChangeUsd6h ?? null)} USD
          </dd>
          <dt className="text-slate-400">Contracts</dt>
          <dd className="text-right font-mono">{formatCompact(context?.openInterestContracts)}</dd>
        </dl>
      )}
    </section>
  )
}
