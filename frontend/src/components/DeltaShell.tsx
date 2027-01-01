import { LivePricesProvider } from '../hooks/LivePricesProvider'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { DELTA } from '../lib/brokers'
import { AppShell } from './AppShell'
import { AutopilotStatusPill } from './AutopilotStatusPill'
import { FeedStatusBadge } from './FeedStatusBadge'
import { KillSwitchButton } from './KillSwitchButton'
import { MarketTicker } from './MarketTicker'
import { TradingModeBadge } from './TradingModeBadge'

/** The Delta account's pages, with the live price stream they share (ADR-0196). */
export function DeltaShell() {
  return (
    <LivePricesProvider>
      <DeltaLayout />
    </LivePricesProvider>
  )
}

/**
 * The layout with Delta's top bar: where trades go (practice, testnet or real money: U01), the
 * autopilot's state, live prices, the feed's state and the kill switch, on every Delta page.
 */
function DeltaLayout() {
  const { status, connection } = useSharedLivePrices()
  return (
    <AppShell
      broker={DELTA}
      bar={
        <>
          <TradingModeBadge />
          <span className="pilot-state hidden sm:inline-flex">
            <AutopilotStatusPill />
          </span>
          <MarketTicker />
        </>
      }
      actions={<KillSwitchButton />}
      feed={<FeedStatusBadge status={status} connection={connection} />}
    />
  )
}
