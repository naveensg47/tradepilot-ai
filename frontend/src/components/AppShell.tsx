import { Suspense, useState } from 'react'
import { NavLink, Outlet } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { AutopilotStatusPill } from './AutopilotStatusPill'
import { FeedStatusBadge } from './FeedStatusBadge'
import { KillSwitchButton } from './KillSwitchButton'
import { TradingModeBadge } from './TradingModeBadge'

/**
 * Pages in the sidebar, most used first (ADR-0042): Home answers "how am I doing", Trades shows
 * what is running, Markets has the charts. Per ADR-0011 an entry appears only once its page is
 * built. Each has a small line icon (24×24 SVG path) so the list is quick to scan.
 */
const NAV_ITEMS = [
  { to: '/', label: 'Home', icon: 'M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z' },
  { to: '/review', label: 'Review desk', icon: 'M3 4h18v16H3zM8 4v16M11 9h7M11 14h5' },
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
  { to: '/reports', label: 'Reports', icon: 'M6 3h9l4 4v14H6zM14 3v5h5M9 17v-3M12 17v-6M15 17v-4' },
  // Replay a past day on the chart (ADR-0066).
  { to: '/replay', label: 'Replay a day', icon: 'M4 12a8 8 0 1 0 2.3-5.7M4 4v4h4M10 9l5 3-5 3z' },
  {
    to: '/settings',
    label: 'Settings',
    icon: 'M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0M14 4v4M8 10v4M16 16v4',
  },
  // Phone-first full-screen page (ADR-0051); last, so it is never tapped by accident.
  {
    to: '/panic',
    label: 'Panic button',
    icon: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM12 8v5M12 16h0',
  },
] as const

/**
 * Layout of every signed-in page (ADR-0011): a top bar with the product name, where trades go
 * (practice, testnet or real money, read from the backend: U01), the signed-in account,
 * the live feed status and the user menu; a left sidebar with the pages; and the page itself.
 * The top bar also shows the autopilot's state and the kill switch (Phase 2b), reachable from
 * every page. The top bar and the page list stay in place while a long page scrolls (ADR-0040).
 */
export function AppShell() {
  const { user, signOut } = useAuth()
  const { status, connection } = useSharedLivePrices()
  // Below the lg breakpoint the page list is a drawer opened from the menu button (ADR-0042).
  const [menuOpen, setMenuOpen] = useState(false)
  return (
    <div
      className="terminal flex min-h-screen flex-col"
      onKeyDown={(e) => {
        if (e.key === 'Escape' && menuOpen) {
          setMenuOpen(false)
          document.getElementById('drawer-toggle')?.focus()
        }
      }}
    >
      <a
        href="#workspace"
        className="sr-only focus:not-sr-only focus:fixed focus:z-50 focus:bg-slate-950 focus:p-3"
      >
        Skip to workspace
      </a>
      <header className="terminal-bar sticky top-0 z-30 flex items-center gap-2 border-b border-slate-800 sm:gap-3">
        <button
          type="button"
          id="drawer-toggle"
          aria-label="Menu"
          aria-expanded={menuOpen}
          aria-controls="main-nav"
          onClick={() => setMenuOpen(!menuOpen)}
          className="rounded-md border border-slate-700 p-1.5 text-slate-300 hover:border-slate-500 lg:hidden"
        >
          <svg
            aria-hidden
            viewBox="0 0 24 24"
            className="h-5 w-5"
            fill="none"
            stroke="currentColor"
            strokeWidth={2}
            strokeLinecap="round"
          >
            <path d={menuOpen ? 'M6 6l12 12M18 6L6 18' : 'M4 7h16M4 12h16M4 17h16'} />
          </svg>
        </button>
        <NavLink to="/" aria-label="TradePilot AI" className="brand">
          <img src="/favicon.svg" alt="" width="32" height="32" />
          <span>
            TradePilot <b>AI</b>
          </span>
        </NavLink>
        <TradingModeBadge />
        <span className="pilot-state hidden sm:inline-flex">
          <AutopilotStatusPill />
        </span>
        <div className="ml-auto flex min-w-0 items-center gap-2 xl:gap-4">
          <span className="hidden md:inline-flex">
            <FeedStatusBadge status={status} connection={connection} />
          </span>
          <KillSwitchButton />
          <span
            className="hidden max-w-40 truncate border-l border-slate-700 pl-4 text-xs text-slate-300 xl:inline"
            title={`Signed in as ${user?.email ?? ''}`}
          >
            {user?.email}
          </span>
          <button
            type="button"
            onClick={() => void signOut()}
            className="hidden rounded-md border border-slate-700 px-3 py-1 text-sm whitespace-nowrap hover:border-slate-500 sm:inline-block"
          >
            Sign out
          </button>
        </div>
      </header>
      <div className="flex flex-1">
        {menuOpen && (
          <div
            aria-hidden
            className="fixed inset-x-0 top-[var(--bar)] bottom-0 z-20 bg-black/50 lg:hidden"
            onClick={() => setMenuOpen(false)}
          />
        )}
        <nav
          id="main-nav"
          aria-label="Main"
          className={`${menuOpen ? 'fixed top-[var(--bar)] bottom-0 left-0 z-30 block overflow-y-auto bg-slate-950 shadow-xl' : 'hidden'} rail shrink-0 border-r border-slate-800 lg:static lg:block lg:shadow-none`}
        >
          <ul className="nav-list">
            {NAV_ITEMS.map((item) => (
              <li key={item.to}>
                {item.to === '/' && <p className="nav-group">Workspace</p>}
                {item.to === '/insights' && <p className="nav-group">Research</p>}
                {item.to === '/settings' && <p className="nav-group">Controls</p>}
                <NavLink
                  to={item.to}
                  end={item.to === '/'}
                  onClick={() => setMenuOpen(false)}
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
                    className="size-[18px] shrink-0"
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
            <li className="mt-4 space-y-2 border-t border-slate-800 pt-3 xl:hidden">
              <p className="break-all px-3 text-xs text-slate-400">Signed in as {user?.email}</p>
              <FeedStatusBadge status={status} connection={connection} />
            </li>
            <li className="pt-2 sm:hidden">
              <button
                type="button"
                onClick={() => void signOut()}
                className="w-full rounded-md px-3 py-2 text-left text-sm text-slate-300 hover:bg-slate-800"
              >
                Sign out
              </button>
            </li>
          </ul>
        </nav>
        <main id="workspace" tabIndex={-1} className="min-w-0 flex-1">
          <Suspense fallback={<p className="text-slate-400">Loading…</p>}>
            <Outlet />
          </Suspense>
        </main>
      </div>
    </div>
  )
}
