import { DELTA_AREAS, ZERODHA_AREAS, type Area } from './areas'

/**
 * The broker accounts of the app (ADR-0196). Each one is a workspace of its own, like a client
 * account: its own address, menu, top bar and currency. The address alone says which account a page
 * belongs to, so a bookmark, a reload and two open tabs can never show the wrong one.
 */
export interface Broker {
  id: 'delta' | 'zerodha'
  /** Name on the account choice. */
  name: string
  /** One word for the top bar, also on a phone. */
  shortName: string
  /** What is traded there. */
  trades: string
  currency: string
  /** First page of the workspace. */
  home: string
  /** Where its settings start; the security page is `settings + '/security'`. */
  settings: string
  /** Its menu, home first. */
  areas: readonly Area[]
}

/** Bitcoin and gold. Kept at the addresses it always had, so bookmarks and links still work. */
export const DELTA: Broker = {
  id: 'delta',
  name: 'Delta Exchange',
  shortName: 'Delta',
  trades: 'Bitcoin and gold',
  currency: 'US dollars',
  home: '/',
  settings: '/settings',
  areas: DELTA_AREAS,
}

/** Nifty 50 and Sensex. */
export const ZERODHA: Broker = {
  id: 'zerodha',
  name: 'Zerodha',
  shortName: 'Zerodha',
  trades: 'Nifty 50 and Sensex',
  currency: 'Rupees',
  home: '/zerodha',
  settings: '/zerodha/settings',
  areas: ZERODHA_AREAS,
}

/** Every account, in the order they are offered. */
export const BROKERS: readonly Broker[] = [DELTA, ZERODHA]

/** The account an address belongs to. */
export function brokerOf(pathname: string): Broker {
  return pathname === ZERODHA.home || pathname.startsWith(ZERODHA.home + '/') ? ZERODHA : DELTA
}

/** Keys of the phone alerts that are about the Zerodha account. */
const ZERODHA_ALERTS: readonly string[] = ['indexSuggestion']

/** Whether a phone alert is about this account, so each one lists only its own. */
export function isAlertOf(broker: Broker, key: string): boolean {
  return ZERODHA_ALERTS.includes(key) === (broker.id === 'zerodha')
}
