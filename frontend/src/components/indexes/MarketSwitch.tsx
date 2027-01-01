import { INDEX_MARKETS } from '../../lib/indexes'

/** Buttons that choose between Nifty 50 and Sensex. */
export function MarketSwitch({
  value,
  onChange,
}: {
  value: string
  onChange: (market: string) => void
}) {
  return (
    <div role="group" aria-label="Index" className="segments">
      {INDEX_MARKETS.map((m) => (
        <button
          key={m.key}
          type="button"
          aria-pressed={m.key === value}
          onClick={() => onChange(m.key)}
        >
          {m.name}
        </button>
      ))}
    </div>
  )
}
