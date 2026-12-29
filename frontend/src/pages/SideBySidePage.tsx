import { PageTabs } from '../components/PageTabs'
import { CHARTS_TABS } from '../lib/areas'
import { useState } from 'react'
import { ChartPane } from '../components/ChartPane'
import { LayerChip } from '../components/LayerChip'
import { TimeframeTabs } from '../components/TimeframeTabs'
import { WorkspaceTitle } from '../components/Workspace'
import type { ChartLayers } from '../hooks/useChartOverlays'
import { useChartTimeframe } from '../hooks/useChartTimeframe'
import { useInstruments } from '../hooks/useInstruments'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { ChartSync } from '../lib/chartSync'

/** The layers that can be switched, in the order of the buttons. */
const LAYERS: readonly { key: keyof ChartLayers; label: string }[] = [
  { key: 'plan', label: 'AI plan' },
  { key: 'keyLevels', label: 'Key levels' },
  { key: 'ready', label: 'Waiting trades' },
]

/**
 * Charts side by side (/markets/side-by-side, ADR-0126): Bitcoin and gold on one screen with one
 * candle size and one set of layer buttons for both. The charts move together: scroll, zoom or point
 * at a candle on one and the other shows the same time. On a narrow screen they stack.
 *
 * The instruments are the followed ones from the backend, so a third one appears here by itself.
 */
export function SideBySidePage() {
  const { status } = useSharedLivePrices()
  const instruments = useInstruments()
  const symbols = status?.symbols ?? Object.keys(instruments)
  const [timeframe, setTimeframe] = useChartTimeframe()
  const [layers, setLayers] = useState<ChartLayers>({ plan: true, keyLevels: true, ready: true })
  const [sync] = useState(() => new ChartSync())

  return (
    <div className="space-y-4">
      <WorkspaceTitle area="Prices and charts" title="Side by side" />
      <PageTabs label="Charts" tabs={CHARTS_TABS} />
      <div className="flex flex-wrap items-center justify-between gap-3 surface px-3 py-2">
        <TimeframeTabs value={timeframe} onChange={setTimeframe} />
        <div
          role="group"
          aria-label="Chart layers"
          className="flex flex-wrap items-center gap-1.5 text-xs"
        >
          {LAYERS.map(({ key, label }) => (
            <LayerChip
              key={key}
              label={label}
              checked={layers[key]}
              onChange={(on) => setLayers((current) => ({ ...current, [key]: on }))}
            />
          ))}
        </div>
      </div>
      {symbols.length === 0 && <p className="text-slate-400">Waiting for the first prices…</p>}
      <div className="grid items-start gap-4 xl:grid-cols-2">
        {symbols.map((symbol) => (
          <ChartPane
            key={symbol}
            symbol={symbol}
            timeframe={timeframe}
            layers={layers}
            sync={sync}
          />
        ))}
      </div>
    </div>
  )
}
