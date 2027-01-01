import { ZERODHA } from '../lib/brokers'
import { AppShell } from './AppShell'

/**
 * The Zerodha account's pages (ADR-0196). It opens no Delta price stream and has no kill switch:
 * nothing here can place an order, and a stop button that stops another account would mislead.
 */
export function ZerodhaShell() {
  return (
    <AppShell
      broker={ZERODHA}
      bar={
        <span
          title="Trades are followed on paper. No order goes to Zerodha."
          className="rounded-full border border-slate-500/50 bg-slate-500/15 px-3 py-0.5 text-xs font-semibold tracking-wide whitespace-nowrap text-slate-200"
        >
          Paper only
        </span>
      }
    />
  )
}
