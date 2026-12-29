import type {
  IPrimitivePaneRenderer,
  IPrimitivePaneView,
  ISeriesApi,
  ISeriesPrimitive,
  SeriesAttachedParameter,
  SeriesType,
  Time,
} from 'lightweight-charts'
import type { ChartLevel } from '../lib/candles'

/** Text colour per kind of trade line, as on the lines themselves. */
const COLOUR: Partial<Record<ChartLevel['kind'], string>> = {
  entry: '#38bdf8',
  stop: '#fb7185',
  target: '#34d399',
}
const BACK = 'rgba(15, 23, 42, 0.9)'
const FONT = '11px "Inter Variable", sans-serif'
const ROW = 18
const PAD = 6
const EDGE = 4

/** Drawing context the library passes to a renderer. */
type Target = Parameters<IPrimitivePaneRenderer['draw']>[0]

/**
 * A chart plug-in (Lightweight Charts "series primitive") that names the trade lines which are above
 * or below the part of the chart in view, for example "↑ TP3 97,400" (ADR-0159). The target of a
 * multi-day trade is often further away than the candles on screen; without this the trade would
 * look as if it had no target.
 */
export class OffViewLevelsPrimitive implements ISeriesPrimitive<Time> {
  private series: ISeriesApi<SeriesType, Time> | null = null
  private requestUpdate: (() => void) | null = null
  private levels: readonly ChartLevel[] = []
  private readonly views: readonly IPrimitivePaneView[]

  /** Creates the plug-in with no lines. */
  constructor() {
    const renderer: IPrimitivePaneRenderer = { draw: (target) => this.draw(target) }
    this.views = [{ zOrder: () => 'top', renderer: () => renderer }]
  }

  /** Called by the library when the plug-in is attached to a series. */
  attached(param: SeriesAttachedParameter<Time>): void {
    this.series = param.series
    this.requestUpdate = param.requestUpdate
  }

  /** Called by the library when the plug-in is removed. */
  detached(): void {
    this.series = null
    this.requestUpdate = null
  }

  /** The views the library draws. */
  paneViews(): readonly IPrimitivePaneView[] {
    return this.views
  }

  /**
   * Sets the trade lines to watch.
   *
   * @param levels entry, stop and targets of the running trades; empty for none
   */
  setLevels(levels: readonly ChartLevel[]): void {
    this.levels = levels
    this.requestUpdate?.()
  }

  /**
   * Lists the lines out of view at the bottom left, an arrow saying which way each one is. All in one
   * place, because the names of the running trades are at the top and those of the lines at the right.
   */
  private draw(target: Target): void {
    const series = this.series
    if (!series || this.levels.length === 0) {
      return
    }
    const format = series.priceFormatter()
    target.useMediaCoordinateSpace(({ context, mediaSize }) => {
      const placed = this.levels
        .map((level) => ({ level, y: series.priceToCoordinate(level.price) }))
        .filter((l): l is { level: ChartLevel; y: NonNullable<typeof l.y> } => l.y !== null)
      const above = placed.filter((l) => l.y < 0).sort((a, b) => b.y - a.y)
      const below = placed.filter((l) => l.y > mediaSize.height).sort((a, b) => a.y - b.y)
      context.font = FONT
      context.textBaseline = 'middle'
      const rows = [
        ...above.map((l) => ({ ...l, arrow: '↑' })),
        ...below.map((l) => ({ ...l, arrow: '↓' })),
      ]
      rows.forEach(({ level, arrow }, i) => {
        const text = `${arrow} ${level.title} ${format.format(level.price)}`
        const top = mediaSize.height - EDGE - (rows.length - i) * ROW
        context.fillStyle = BACK
        context.fillRect(EDGE, top, context.measureText(text).width + 2 * PAD, ROW - 2)
        context.fillStyle = COLOUR[level.kind] ?? '#cbd5e1'
        context.fillText(text, EDGE + PAD, top + ROW / 2 - 1)
      })
    })
  }
}
