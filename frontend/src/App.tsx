import { useEffect, useState } from 'react'
import { FeedStatusBadge } from './components/FeedStatusBadge'
import { PriceCard } from './components/PriceCard'
import { PriceChart } from './components/PriceChart'
import { useLivePrices } from './hooks/useLivePrices'

/**
 * Returns the current time and refreshes it every second, so "updated 3 s ago" labels move even
 * when no price arrives.
 */
function useNow(): number {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(id)
  }, [])
  return now
}

/** Phase 1 screen: live price cards for every followed instrument and a chart for the selected one. */
export default function App() {
  const { book, status, connection, loadError } = useLivePrices()
  const now = useNow()
  const symbols = status?.symbols.filter((symbol) => book[symbol]) ?? Object.keys(book)
  const [chosen, setChosen] = useState<string>()
  const selected = chosen && book[chosen] ? chosen : symbols[0]

  return (
    <div className="mx-auto max-w-6xl px-4 py-8">
      <header className="mb-8 flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold">TradePilot AI</h1>
          <p className="text-sm text-slate-400">Live prices from Delta Exchange India (testnet)</p>
        </div>
        <FeedStatusBadge status={status} connection={connection} />
      </header>

      {loadError && symbols.length === 0 && (
        <p className="rounded-lg border border-rose-800 bg-rose-950/40 p-4 text-rose-200">
          Cannot reach the backend. Is it running on port 8080? ({loadError.message})
        </p>
      )}

      {!loadError && symbols.length === 0 && (
        <p className="text-slate-400">Waiting for the first prices…</p>
      )}

      <main className="space-y-6">
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {symbols.map((symbol) => (
            <PriceCard
              key={symbol}
              state={book[symbol]}
              selected={symbol === selected}
              onSelect={setChosen}
              nowMillis={now}
            />
          ))}
        </div>
        {selected && book[selected] && (
          <PriceChart symbol={selected} points={book[selected].history} />
        )}
      </main>
    </div>
  )
}
