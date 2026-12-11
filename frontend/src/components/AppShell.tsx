import { Suspense } from 'react'
import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { AutopilotStatusPill } from './AutopilotStatusPill'
import { FeedStatusBadge } from './FeedStatusBadge'
import { KillSwitchButton } from './KillSwitchButton'

/**
 * Pages in the sidebar, in sitemap order. Per ADR-0011 an entry appears only once its page is
 * built (Positions & Orders since Phase 2c, Strategies & Backtest since Phase 3a).
 */
const NAV_ITEMS = [
  { to: '/autopilot', label: 'Autopilot' },
  { to: '/positions', label: 'Positions & Orders' },
  { to: '/markets', label: 'Markets' },
  { to: '/insights', label: 'AI Insights' },
  { to: '/strategies', label: 'Strategies & Backtest' },
  { to: '/settings', label: 'Settings' },
] as const

/**
 * Layout of every signed-in page (ADR-0011): a top bar with the product name, the TESTNET badge,
 * the live feed status and the user menu; a left sidebar with the pages; and the page itself.
 * The top bar also shows the autopilot's state and the kill switch (Phase 2b), reachable from
 * every page. The top bar and the page list stay in place while a long page scrolls (ADR-0040).
 */
export function AppShell() {
  const { user, signOut } = useAuth()
  const { status, connection } = useSharedLivePrices()
  return (
    <div className="flex min-h-screen flex-col">
      <header className="sticky top-0 z-30 flex items-center gap-4 border-b border-slate-800 bg-slate-900/95 px-4 py-3 backdrop-blur">
        <NavLink to="/" className="text-lg font-bold tracking-wide">
          TradePilot AI
        </NavLink>
        <span
          className="rounded-full bg-sky-500/15 px-3 py-0.5 text-xs font-semibold tracking-wider text-sky-300"
          title="Orders go to Delta's testnet (demo) exchange, never real money"
        >
          TESTNET
        </span>
        <AutopilotStatusPill />
        <div className="ml-auto flex items-center gap-4">
          <FeedStatusBadge status={status} connection={connection} />
          <KillSwitchButton />
          <span className="hidden text-sm text-slate-400 sm:inline">{user?.email}</span>
          <button
            type="button"
            onClick={() => void signOut()}
            className="rounded-md border border-slate-700 px-3 py-1 text-sm hover:border-slate-500"
          >
            Sign out
          </button>
        </div>
      </header>
      <div className="flex flex-1">
        <nav aria-label="Main" className="w-48 shrink-0 border-r border-slate-800 p-3">
          <ul className="sticky top-20 space-y-1">
            {NAV_ITEMS.map((item) => (
              <li key={item.to}>
                <NavLink
                  to={item.to}
                  className={({ isActive }) =>
                    `block rounded-md px-3 py-2 text-sm ${
                      isActive
                        ? 'bg-sky-500/15 font-medium text-sky-200'
                        : 'text-slate-300 hover:bg-slate-800'
                    }`
                  }
                >
                  {item.label}
                </NavLink>
              </li>
            ))}
          </ul>
        </nav>
        <main className="min-w-0 flex-1 p-6">
          <Suspense fallback={<p className="text-slate-400">Loading…</p>}>
            <Outlet />
          </Suspense>
        </main>
      </div>
    </div>
  )
}
