import { Suspense, useEffect, useRef, useState, type ReactNode } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router'
import { useAuth } from '../auth/useAuth'
import { areaOf, BOTTOM_BAR_AREAS } from '../lib/areas'
import type { Broker } from '../lib/brokers'
import { AccountMenu } from './AccountMenu'
import { BrokerSwitcher } from './BrokerSwitcher'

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
 * Layout of every signed-in page (ADR-0011): a top bar with the product name, the broker account
 * (ADR-0196) and the account menu (ADR-0123); a left sidebar with the account's pages; and the page
 * itself. What else the top bar shows belongs to the broker and is passed in, so this layout knows
 * no broker. The top bar and the page list stay in place while a long page scrolls (ADR-0040).
 * On a phone the most used areas are in a bar at the bottom, and More opens the rest (ADR-0166).
 *
 * @param bar the broker's own part of the top bar
 * @param actions shown before the account menu, for example the kill switch
 * @param feed the live price feed's state; left out for an account without one
 */
export function AppShell({
  broker,
  bar,
  actions,
  feed,
}: {
  broker: Broker
  bar: ReactNode
  actions?: ReactNode
  feed?: ReactNode
}) {
  const { user, signOut } = useAuth()
  const { areas } = broker
  const area = areaOf(useLocation().pathname, areas)
  // Below the lg breakpoint the rest of the menu is a sheet above the bottom bar (ADR-0166).
  const [menuOpen, setMenuOpen] = useState(false)
  const firstExtra = useRef<HTMLAnchorElement>(null)
  useEffect(() => {
    if (menuOpen) firstExtra.current?.focus()
  }, [menuOpen])
  return (
    <div
      data-broker={broker.id}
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
        <NavLink to={broker.home} aria-label="TradePilot AI" className="brand">
          <img src="/favicon.svg" alt="" width="32" height="32" />
          <span>
            TradePilot <b>AI</b>
          </span>
        </NavLink>
        <BrokerSwitcher current={broker} />
        {bar}
        <div className="ml-auto flex min-w-0 items-center gap-2 xl:gap-4">
          {feed && <span className="hidden lg:inline-flex">{feed}</span>}
          {actions}
          <AccountMenu
            email={user?.email ?? ''}
            securityPage={`${broker.settings}/security`}
            onSignOut={() => void signOut()}
          />
        </div>
      </header>
      {feed && (
        <div className="flex justify-center border-b border-slate-800 py-1 lg:hidden">{feed}</div>
      )}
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
            {areas.map((item, i) => (
              // On a small screen the first ones are in the bottom bar already.
              <li key={item.to} className={i < BOTTOM_BAR_AREAS ? 'hidden lg:block' : undefined}>
                <Link
                  ref={i === BOTTOM_BAR_AREAS ? firstExtra : undefined}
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
        {areas.slice(0, BOTTOM_BAR_AREAS).map((item) => (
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
          data-current={area != null && areas.indexOf(area) >= BOTTOM_BAR_AREAS}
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
