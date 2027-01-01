import type { PageTab } from '../components/PageTabs'

/**
 * The areas of the app and the pages inside each one (ADR-0166). The menu lists the areas; a page
 * that belongs to an area is a tab on it. Both read this file, so they cannot disagree.
 */

/** The trades placed, and each closed one in full. */
export const TRADES_TABS: readonly PageTab[] = [
  { to: '/positions', label: 'Trades' },
  { to: '/review/journal', label: 'Journal' },
]

/** Prices now, and a past day played again. */
export const CHARTS_TABS: readonly PageTab[] = [
  { to: '/markets', label: 'Markets' },
  { to: '/markets/side-by-side', label: 'Side by side' },
  { to: '/replay', label: 'Replay a day' },
]

/** Everything the autopilot does, thought and is set to. */
export const AUTOPILOT_TABS: readonly PageTab[] = [
  { to: '/autopilot', label: 'Now' },
  { to: '/autopilot/ideas', label: 'Ideas' },
  { to: '/autopilot/news', label: 'News' },
  { to: '/insights', label: 'AI Insights' },
  { to: '/review/missed', label: 'Missed' },
  { to: '/autopilot/setup', label: 'Setup' },
]

/** Strategies in use, and the evidence for and against them. */
export const STRATEGIES_TABS: readonly PageTab[] = [
  { to: '/strategies', label: 'Strategies' },
  { to: '/review/decisions', label: 'Practice record' },
  { to: '/review/lab', label: 'Strategy lab' },
]

/** What came of it: the autopilot's trades and the trader's own. */
export const RESULTS_TABS: readonly PageTab[] = [
  { to: '/reports', label: 'Reports' },
  { to: '/my-trades', label: 'My own trades' },
]

/** One menu entry: its first page, its line icon (24×24 SVG path) and the pages inside it. */
export interface Area {
  to: string
  label: string
  icon: string
  tabs?: readonly PageTab[]
}

/** The menu, most used first. The first four are also the phone's bottom bar. */
export const AREAS: readonly Area[] = [
  { to: '/', label: 'Home', icon: 'M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z' },
  { to: '/positions', label: 'Trades', icon: 'M4 7h13l-3-3M20 17H7l3 3', tabs: TRADES_TABS },
  {
    to: '/markets',
    label: 'Charts',
    icon: 'M4 19V5M4 19h16M8 15l3-4 3 2 5-6',
    tabs: CHARTS_TABS,
  },
  {
    to: '/autopilot',
    label: 'Autopilot',
    icon: 'M12 3v3M12 18v3M3 12h3M18 12h3M12 8a4 4 0 1 0 0 8 4 4 0 0 0 0-8z',
    tabs: AUTOPILOT_TABS,
  },
  {
    to: '/strategies',
    label: 'Strategies',
    icon: 'M4 20h16M7 16V9M12 16V5M17 16v-4',
    tabs: STRATEGIES_TABS,
  },
  {
    to: '/indexes',
    label: 'Nifty & Sensex',
    icon: 'M7 5h10M7 9h10M7 5h3a4 4 0 0 1 0 8H7l7 7',
  },
  {
    to: '/reports',
    label: 'Results',
    icon: 'M6 3h9l4 4v14H6zM14 3v5h5M9 17v-3M12 17v-6M15 17v-4',
    tabs: RESULTS_TABS,
  },
  {
    to: '/settings',
    label: 'Settings',
    icon: 'M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0M14 4v4M8 10v4M16 16v4',
  },
]

/** How many areas the phone's bottom bar shows before "More". */
export const BOTTOM_BAR_AREAS = 4

/** True when the address is this page or one below it, for example /markets/BTCUSD. */
function isUnder(pathname: string, to: string): boolean {
  return pathname === to || (to !== '/' && pathname.startsWith(to + '/'))
}

/** The area an address belongs to, so its menu entry stays lit on every page inside it. */
export function areaOf(pathname: string): Area | undefined {
  return AREAS.find((area) =>
    [area, ...(area.tabs ?? [])].some((page) => isUnder(pathname, page.to)),
  )
}
