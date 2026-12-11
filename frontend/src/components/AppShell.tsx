import { Suspense } from 'react'
import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { AutopilotStatusPill } from './AutopilotStatusPill'
import { FeedStatusBadge } from './FeedStatusBadge'
import { KillSwitchButton } from './KillSwitchButton'

/**
 * Pages in the sidebar, most used first (ADR-0042): Home answers "how am I doing", Trades shows
 * what is running, Markets has the charts. Per ADR-0011 an entry appears only once its page is
 * built. Each has a small line icon (24×24 SVG path) so the list is quick to scan.
 */
const NAV_ITEMS = [
  { to: '/', label: 'Home', icon: 'M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z' },
  { to: '/positions', label: 'Trades', icon: 'M4 7h13l-3-3M20 17H7l3 3' },
  { to: '/markets', label: 'Markets & charts', icon: 'M4 19V5M4 19h16M8 15l3-4 3 2 5-6' },
  {
    to: '/autopilot',
    label: 'Autopilot',
    icon: 'M12 3v3M12 18v3M3 12h3M18 12h3M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z',
  },
  {
    to: '/insights',
    label: 'AI Insights',
    icon: 'M9 18h6M10 21h4M12 3a6 6 0 0 0-4 10.5c.6.6 1 1.5 1 2.5h6c0-1 .4-1.9 1-2.5A6 6 0 0 0 12 3z',
  },
  { to: '/strategies', label: 'Strategies', icon: 'M4 20h16M7 16V9M12 16V5M17 16v-4' },
  {
    to: '/settings',
    label: 'Settings',
    icon: 'M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0M14 4v4M8 10v4M16 16v4',
  },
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
        <nav aria-label="Main" className="w-52 shrink-0 border-r border-slate-800 p-3">
          <ul className="sticky top-20 space-y-1">
            {NAV_ITEMS.map((item) => (
              <li key={item.to}>
                <NavLink
                  to={item.to}
                  end={item.to === '/'}
                  className={({ isActive }) =>
                    `flex items-center gap-2.5 rounded-md px-3 py-2 text-sm ${
                      isActive
                        ? 'bg-sky-500/15 font-medium text-sky-200'
                        : 'text-slate-300 hover:bg-slate-800'
                    }`
                  }
                >
                  <svg
                    aria-hidden
                    viewBox="0 0 24 24"
                    className="h-4 w-4 shrink-0"
                    fill="none"
                    stroke="currentColor"
                    strokeWidth={1.8}
                    strokeLinecap="round"
                    strokeLinejoin="round"
                  >
                    <path d={item.icon} />
                  </svg>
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
