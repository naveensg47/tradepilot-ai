import { PageTabs } from '../components/PageTabs'
import { WorkspaceTitle } from '../components/Workspace'
import { ZERODHA_TRADE_TABS } from '../lib/areas'

/** What the tests on past prices said about one short trade type. */
const TYPES = {
  INTRADAY: {
    name: 'Intraday',
    held: 'Bought and sold the same day.',
    why: 'Nine ways of buying an option for the day were tested on real Nifty prices from 2017 to 2020. All nine lost money after charges. The best one, following a break of the first hour’s high or low, won 41 in 100 trades and lost about 1% of the option’s price per trade, in every one of the four years. The same break on the index itself lost too.',
  },
  SCALP: {
    name: 'Scalp',
    held: 'Held for 5 to 30 minutes.',
    why: 'Five ways of entering, each held for 5, 15 or 30 minutes, were tested on real Nifty option prices from 2017 to 2020. All of them lost money after charges, about 1% to 2% of the option’s price per trade. Before charges they made almost nothing, and every trade pays the charges again.',
  },
} as const

/**
 * The Intraday and Scalp tabs of the Zerodha account (/zerodha/intraday and /zerodha/scalp, ADR-0197).
 * They suggest nothing and say why: no rule tested so far made money after charges.
 */
export function IndexShortTradesPage({ type }: { type: keyof typeof TYPES }) {
  const { name, held, why } = TYPES[type]
  return (
    <div className="max-w-5xl space-y-5">
      <WorkspaceTitle area="Zerodha" title="Nifty & Sensex" />
      <PageTabs label="Trade type" tabs={ZERODHA_TRADE_TABS} />
      <section aria-label={name} className="surface space-y-3 p-5 text-sm">
        <h2 className="text-lg font-semibold">No {name.toLowerCase()} trades are suggested</h2>
        <p className="text-slate-300">{held} No rule tested so far made money after charges.</p>
        <details className="text-slate-400">
          <summary className="cursor-pointer text-slate-200">What was tested?</summary>
          <p className="mt-2">{why}</p>
        </details>
      </section>
    </div>
  )
}
