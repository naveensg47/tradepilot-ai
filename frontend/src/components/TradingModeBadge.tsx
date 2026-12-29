import { useQuery } from '@tanstack/react-query'
import { NavLink } from 'react-router'
import { fetchTradingMode } from '../api/autopilotApi'
import { describeMode } from '../lib/tradingMode'

/**
 * Where this account's trades go, in the top bar on every page (U01): practice only, testnet
 * orders, or real money, read from the backend rather than assumed. Shares its cache with the
 * Autopilot page's mode card, so a switch there shows here at once. Links to Autopilot › Setup.
 */
export function TradingModeBadge() {
  const mode = useQuery({
    queryKey: ['autopilot', 'mode'],
    queryFn: fetchTradingMode,
    refetchInterval: 60_000,
  })
  const look = describeMode(mode.data, mode.isError)
  return (
    <NavLink
      to="/autopilot/setup"
      title={look.detail}
      aria-label={`Where trades go: ${look.label}. ${look.detail}`}
      className={`rounded-full border px-3 py-0.5 text-xs font-semibold tracking-wide whitespace-nowrap ${look.tone}`}
    >
      {look.label}
    </NavLink>
  )
}
