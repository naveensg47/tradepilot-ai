import type {
  IChartApiBase,
  IPrimitivePaneRenderer,
  IPrimitivePaneView,
  ISeriesApi,
  ISeriesPrimitive,
  SeriesAttachedParameter,
  SeriesType,
  Time,
} from 'lightweight-charts'
import type { PlanZone } from '../lib/candles'
import { toChartTime } from '../lib/chartTime'

/** Red for the risk between entry and stop, green for the reward between entry and targets. */
const STOP_FILL = 'rgba(244, 63, 94, 0.25)'
const TARGET_FILL = 'rgba(16, 185, 129, 0.16)'
const FIRST_TARGET_FILL = 'rgba(16, 185, 129, 0.28)'

/** Where the boxes start, as a share of the width, when the trade began before the candles in view. */
const OLD_ZONE_START = 0.75

/** Drawing context the library passes to a renderer. */
type Target = Parameters<IPrimitivePaneRenderer['draw']>[0]

/**
 * A chart plug-in (Lightweight Charts "series primitive") that shades a trade plan the way
 * TradingView's long/short tool does: a red box from the entry to the stop-loss and a green box
 * from the entry to the targets (stronger up to target 1), starting a few candles before the analysed one and
 * running to the right edge (ADR-0029, "Analyse now").
 *
 * Prices and times are turned into pixels at every redraw, so the boxes follow zooming and scrolling.
 */
export class PlanZonesPrimitive implements ISeriesPrimitive<Time> {
  private chart: IChartApiBase<Time> | null = null
  private series: ISeriesApi<SeriesType, Time> | null = null
  private requestUpdate: (() => void) | null = null
  private zone: PlanZone | null = null
  private readonly views: readonly IPrimitivePaneView[]

  /** Creates the plug-in with no plan shown. */
  constructor() {
    const renderer: IPrimitivePaneRenderer = { draw: (target) => this.draw(target) }
    this.views = [{ zOrder: () => 'bottom', renderer: () => renderer }]
  }

  /** Called by the library when the plug-in is attached to a series. */
  attached(param: SeriesAttachedParameter<Time>): void {
    this.chart = param.chart
    this.series = param.series
    this.requestUpdate = param.requestUpdate
  }

  /** Called by the library when the plug-in is removed. */
  detached(): void {
    this.chart = null
    this.series = null
    this.requestUpdate = null
  }

  /** The views the library draws. */
  paneViews(): readonly IPrimitivePaneView[] {
    return this.views
  }

  /**
   * Shows a plan, or clears it with null.
   *
   * @param zone the plan to shade
   */
  setZone(zone: PlanZone | null): void {
    this.zone = zone
    this.requestUpdate?.()
  }

  /** Paints both boxes in bitmap pixels (sharp on high-density screens). */
  private draw(target: Target): void {
    const zone = this.zone
    const chart = this.chart
    const series = this.series
    if (!zone || !chart || !series) {
      return
    }
    const x = chart.timeScale().timeToCoordinate(toChartTime(zone.from))
    const entry = series.priceToCoordinate(zone.entry)
    const stop = series.priceToCoordinate(zone.stop)
    const t1 = series.priceToCoordinate(zone.target1)
    const last = series.priceToCoordinate(zone.lastTarget)
    if (entry == null || stop == null || t1 == null || last == null) {
      return
    }
    target.useBitmapCoordinateSpace(
      ({ context, bitmapSize, horizontalPixelRatio, verticalPixelRatio }) => {
        // A trade that began before the candles in view would tint all of them; mark the right side.
        const left =
          x === null || x < 0
            ? Math.round(bitmapSize.width * OLD_ZONE_START)
            : Math.round(x * horizontalPixelRatio)
        const width = bitmapSize.width - left
        const box = (fill: string, from: number, to: number) => {
          const top = Math.round(Math.min(from, to) * verticalPixelRatio)
          const height = Math.round(Math.abs(to - from) * verticalPixelRatio)
          context.fillStyle = fill
          context.fillRect(left, top, width, height)
        }
        box(STOP_FILL, entry, stop)
        box(TARGET_FILL, t1, last)
        box(FIRST_TARGET_FILL, entry, t1)
      },
    )
  }
}
