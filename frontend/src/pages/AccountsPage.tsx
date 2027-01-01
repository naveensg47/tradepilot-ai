import { useQuery } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { Link, useLocation, type Location } from 'react-router'
import { fetchTradingMode } from '../api/autopilotApi'
import { fetchIndexes, INDEXES_KEY } from '../api/indexesApi'
import { useAuth } from '../auth/useAuth'
import { BrokerMark } from '../components/BrokerMark'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { BROKERS, type Broker } from '../lib/brokers'
import { describeMode } from '../lib/tradingMode'

/** "No open trades", "1 open trade" or "3 open trades"; a dash while unknown. */
function openTrades(count: number | undefined): string {
  if (count == null) return '–'
  return count === 0 ? 'No open trades' : `${count} open trade${count === 1 ? '' : 's'}`
}

/**
 * The account choice after sign-in (/accounts, ADR-0196): one card per broker account, each opening
 * its own workspace. Someone who was sent to sign in from a page also gets a link back to it.
 */
export function AccountsPage() {
  const { user, signOut } = useAuth()
  const from = (useLocation().state as { from?: Location } | null)?.from
  return (
    <div className="login-screen flex min-h-screen flex-col items-center justify-center px-4 py-10">
      <main className="w-full max-w-3xl space-y-6">
        <header>
          <img className="mb-5" alt="" src="/favicon.svg" width="44" height="44" />
          <h1 className="text-2xl font-bold">Which account?</h1>
          <p className="mt-1 text-sm text-slate-400">
            Each broker has its own pages. You can switch at the top of any page.
          </p>
        </header>
        <ul className="grid gap-4 sm:grid-cols-2">
          {BROKERS.map((broker) => (
            <li key={broker.id}>
              <AccountCard broker={broker}>
                {broker.id === 'delta' ? <DeltaState /> : <ZerodhaState />}
              </AccountCard>
            </li>
          ))}
        </ul>
        {from && from.pathname !== '/' && from.pathname !== '/accounts' && (
          <p className="text-sm">
            <Link
              to={`${from.pathname}${from.search}`}
              className="text-sky-300 underline hover:text-sky-200"
            >
              Go back to the page you were on
            </Link>
          </p>
        )}
        <p className="text-xs text-slate-400">
          Signed in as {user?.email} ·{' '}
          <button
            type="button"
            onClick={() => void signOut()}
            className="underline hover:text-slate-200"
          >
            Sign out
          </button>
        </p>
      </main>
    </div>
  )
}

/** One account: what is traded there, its currency and its state now. The whole card opens it. */
function AccountCard({ broker, children }: { broker: Broker; children: ReactNode }) {
  return (
    <Link to={broker.home} className="surface account-card block h-full space-y-4 p-5">
      <span className="flex items-center gap-3">
        <BrokerMark broker={broker} />
        <span className="text-lg font-semibold">{broker.name}</span>
      </span>
      <span className="block text-sm text-slate-300">
        {broker.trades}
        <span className="block text-slate-400">{broker.currency}</span>
      </span>
      <span className="flex flex-wrap items-center gap-2 border-t border-slate-800 pt-4 text-sm">
        {children}
      </span>
    </Link>
  )
}

/** Where Delta's orders go (practice, testnet or real money) and how many trades are open. */
function DeltaState() {
  const mode = useQuery({ queryKey: ['autopilot', 'mode'], queryFn: fetchTradingMode })
  const status = useAutopilotStatus()
  const look = describeMode(mode.data, mode.isError)
  return (
    <>
      <span
        className={`rounded-full border px-3 py-0.5 text-xs font-semibold whitespace-nowrap ${look.tone}`}
      >
        {look.label}
      </span>
      {openTrades(status.data?.meters.openPositions)}
    </>
  )
}

/** That Zerodha is paper only, and how many suggestions are running. */
function ZerodhaState() {
  const indexes = useQuery({ queryKey: INDEXES_KEY, queryFn: fetchIndexes })
  return (
    <>
      <span className="rounded-full border border-slate-500/50 bg-slate-500/15 px-3 py-0.5 text-xs font-semibold whitespace-nowrap text-slate-200">
        Paper only
      </span>
      {openTrades(indexes.data?.suggestions.filter((s) => s.state === 'RUNNING').length)}
    </>
  )
}
