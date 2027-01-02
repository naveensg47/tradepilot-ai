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
  { to: '/past-day', label: 'Trade a past day' },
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

/** Nifty and Sensex prices now, and a past day traded again (ADR-0200). */
export const ZERODHA_CHARTS_TABS: readonly PageTab[] = [
  { to: '/zerodha/charts', label: 'Charts' },
  { to: '/zerodha/past-day', label: 'Trade a past day' },
]

/** Strategies in use, and the evidence for and against them. */
export const STRATEGIES_TABS: readonly PageTab[] = [
  { to: '/strategies', label: 'Strategies' },
  { to: '/review/decisions', label: 'Practice record' },
  { to: '/review/lab', label: 'Strategy lab' },
  { to: '/strategies/league', label: 'League' },
]

/** What came of it: the autopilot's trades and the trader's own. */
export const RESULTS_TABS: readonly PageTab[] = [
  { to: '/reports', label: 'Reports' },
  { to: '/my-trades', label: 'My own trades' },
]

/** Nifty and Sensex paper trades by how long they are held (ADR-0197). */
export const ZERODHA_TRADE_TABS: readonly PageTab[] = [
  { to: '/zerodha/trades', label: 'All' },
  { to: '/zerodha/trades/scalp', label: 'Scalp' },
  { to: '/zerodha/trades/intraday', label: 'Intraday' },
  { to: '/zerodha/trades/swing', label: 'Swing' },
]

/** Strategies of the Zerodha account: in use and found, and the league (ADR-0201). */
export const ZERODHA_STRATEGY_TABS: readonly PageTab[] = [
  { to: '/zerodha/strategies', label: 'Strategies' },
  { to: '/zerodha/strategies/league', label: 'League' },
]

/** One menu entry: its first page, its line icon (24×24 SVG path) and the pages inside it. */
export interface Area {
  to: string
  label: string
  icon: string
  tabs?: readonly PageTab[]
}

const HOME_ICON = 'M3 11l9-7 9 7v9a1 1 0 0 1-1 1h-5v-6H9v6H4a1 1 0 0 1-1-1z'
const TRADES_ICON = 'M4 7h13l-3-3M20 17H7l3 3'
const CHARTS_ICON = 'M4 19V5M4 19h16M8 15l3-4 3 2 5-6'
const RESULTS_ICON = 'M6 3h9l4 4v14H6zM14 3v5h5M9 17v-3M12 17v-6M15 17v-4'
const STRATEGIES_ICON = 'M4 20h16M7 16V9M12 16V5M17 16v-4'
const SETTINGS_ICON = 'M4 6h10M18 6h2M4 12h4M12 12h8M4 18h12M20 18h0M14 4v4M8 10v4M16 16v4'

/** The Delta account's menu, most used first. The first four are also the phone's bottom bar. */
export const DELTA_AREAS: readonly Area[] = [
  { to: '/', label: 'Home', icon: HOME_ICON },
  { to: '/positions', label: 'Trades', icon: TRADES_ICON, tabs: TRADES_TABS },
  {
    to: '/markets',
    label: 'Charts',
    icon: CHARTS_ICON,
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
    icon: STRATEGIES_ICON,
    tabs: STRATEGIES_TABS,
  },
  {
    to: '/reports',
    label: 'Results',
    icon: RESULTS_ICON,
    tabs: RESULTS_TABS,
  },
  {
    to: '/settings',
    label: 'Settings',
    icon: SETTINGS_ICON,
  },
]

/** The Zerodha account's menu (ADR-0196, ADR-0199). The first four are the phone's bottom bar. */
export const ZERODHA_AREAS: readonly Area[] = [
  { to: '/zerodha', label: 'Home', icon: HOME_ICON },
  { to: '/zerodha/charts', label: 'Charts', icon: CHARTS_ICON, tabs: ZERODHA_CHARTS_TABS },
  { to: '/zerodha/options', label: 'Options', icon: 'M4 5h16M4 12h16M4 19h16M12 5v14' },
  { to: '/zerodha/trades', label: 'Trades', icon: TRADES_ICON, tabs: ZERODHA_TRADE_TABS },
  {
    to: '/zerodha/strategies',
    label: 'Strategies',
    icon: STRATEGIES_ICON,
    tabs: ZERODHA_STRATEGY_TABS,
  },
  { to: '/zerodha/results', label: 'Results', icon: RESULTS_ICON },
  { to: '/zerodha/settings', label: 'Settings', icon: SETTINGS_ICON },
]

/** How many areas the phone's bottom bar shows before "More". */
export const BOTTOM_BAR_AREAS = 4

/** True when the address is this page or one below it, for example /markets/BTCUSD. */
function isUnder(pathname: string, to: string): boolean {
  return pathname === to || pathname.startsWith(to + '/')
}

/**
 * The area of a menu that an address belongs to, so its entry stays lit on every page inside it.
 * The first entry is the account's home, which every other address starts with, so its own address
 * must match exactly. Its other tabs match like those of any entry.
 *
 * @param areas one broker account's menu, its home first
 */
export function areaOf(pathname: string, areas: readonly Area[]): Area | undefined {
  const home = areas[0].to
  return areas.find((area) =>
    [area, ...(area.tabs ?? [])].some((page) =>
      page.to === home ? pathname === home : isUnder(pathname, page.to),
    ),
  )
}
