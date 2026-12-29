import { useEffect, useRef } from 'react'
import { NavLink, useLocation } from 'react-router'

/** One part of an area: its address and its name. */
export interface PageTab {
  to: string
  label: string
}

/**
 * The parts of one area, for example Now, Ideas and Setup of the Autopilot (ADR-0165). Each part has
 * its own address, so a reload, a bookmark and the back button all open the right one. On a phone
 * the row scrolls sideways when it is wider than the screen, and the open part is moved into sight.
 */
export function PageTabs({ label, tabs }: { label: string; tabs: readonly PageTab[] }) {
  const { pathname } = useLocation()
  const row = useRef<HTMLElement>(null)
  useEffect(() => {
    // Optional call: the test browser has no scrolling.
    row.current
      ?.querySelector('[aria-current="page"]')
      ?.scrollIntoView?.({ block: 'nearest', inline: 'nearest' })
  }, [pathname])
  return (
    <nav ref={row} aria-label={label} className="page-tabs">
      {tabs.map((tab, i) => (
        // The first part has the area's own address, which the others start with.
        <NavLink key={tab.to} to={tab.to} end={i === 0}>
          {tab.label}
        </NavLink>
      ))}
    </nav>
  )
}
