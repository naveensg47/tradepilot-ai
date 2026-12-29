import { Suspense, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { AREAS, areaOf, BOTTOM_BAR_AREAS } from '../lib/areas'
import { AccountMenu } from './AccountMenu'
import { AutopilotStatusPill } from './AutopilotStatusPill'
import { FeedStatusBadge } from './FeedStatusBadge'
import { KillSwitchButton } from './KillSwitchButton'
import { MarketTicker } from './MarketTicker'
import { TradingModeBadge } from './TradingModeBadge'

/** Line icon of a menu entry, drawn from its path. */
function MenuIcon({ path, className }: { path: string; className: string }) {
  return (
    <svg
      aria-hidden
      viewBox="0 0 24 24"
      className={className}
      fill="none"
      stroke="currentColor"
      strokeWidth={1.8}
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d={path} />
    </svg>
  )
}

/**
 * Layout of every signed-in page (ADR-0011): a top bar with the product name, where trades go
 * (practice, testnet or real money, read from the backend: U01), live prices, the live feed
 * status and the account menu (ADR-0123); a left sidebar with the pages; and the page itself.
 * The top bar also shows the autopilot's state and the kill switch (Phase 2b), reachable from
 * every page. The top bar and the page list stay in place while a long page scrolls (ADR-0040).
 * On a phone the four most used areas are in a bar at the bottom, and More opens the rest
 * (ADR-0166).
 */
export function AppShell() {
  const { user, signOut } = useAuth()
  const { status, connection } = useSharedLivePrices()
  const area = areaOf(useLocation().pathname)
  // Below the lg breakpoint the rest of the menu is a sheet above the bottom bar (ADR-0166).
  const [menuOpen, setMenuOpen] = useState(false)
  return (
    <div
      className="terminal flex min-h-screen flex-col"
      onKeyDown={(e) => {
        if (e.key === 'Escape' && menuOpen) {
          setMenuOpen(false)
          document.getElementById('more-toggle')?.focus()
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
        <MarketTicker />
        <div className="ml-auto flex min-w-0 items-center gap-2 xl:gap-4">
          <span className="hidden md:inline-flex">
            <FeedStatusBadge status={status} connection={connection} />
          </span>
          <KillSwitchButton />
          <AccountMenu email={user?.email ?? ''} onSignOut={() => void signOut()} />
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
          className={`${menuOpen ? 'fixed inset-x-0 bottom-[var(--bottom-bar)] z-30 block border-t' : 'hidden'} rail shrink-0 border-slate-800 lg:static lg:block lg:border-t-0 lg:border-r`}
        >
          <ul className="nav-list">
            {AREAS.map((item, i) => (
              // On a small screen the first ones are in the bottom bar already.
              <li key={item.to} className={i < BOTTOM_BAR_AREAS ? 'hidden lg:block' : undefined}>
                <Link
                  to={item.to}
                  aria-current={item === area ? 'page' : undefined}
                  onClick={() => setMenuOpen(false)}
                  className="flex items-center text-slate-300 hover:bg-slate-800"
                >
                  <MenuIcon path={item.icon} className="size-[18px] shrink-0" />
                  {item.label}
                </Link>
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
      <nav aria-label="Quick menu" className="bottom-bar lg:hidden">
        {AREAS.slice(0, BOTTOM_BAR_AREAS).map((item) => (
          <Link
            key={item.to}
            to={item.to}
            aria-current={item === area ? 'page' : undefined}
            onClick={() => setMenuOpen(false)}
          >
            <MenuIcon path={item.icon} className="size-[21px]" />
            {item.label}
          </Link>
        ))}
        <button
          type="button"
          id="more-toggle"
          aria-expanded={menuOpen}
          aria-controls="main-nav"
          data-current={area != null && AREAS.indexOf(area) >= BOTTOM_BAR_AREAS}
          onClick={() => setMenuOpen(!menuOpen)}
        >
          <MenuIcon
            path={menuOpen ? 'M6 6l12 12M18 6L6 18' : 'M4 7h16M4 12h16M4 17h16'}
            className="size-[21px]"
          />
          More
        </button>
      </nav>
    </div>
  )
}
