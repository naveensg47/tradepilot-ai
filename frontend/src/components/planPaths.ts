import type {
  IChartApiBase,
  IPrimitivePaneRenderer,
  IPrimitivePaneView,
  ISeriesApi,
  ISeriesPrimitive,
  Logical,
  SeriesAttachedParameter,
  SeriesType,
  Time,
} from 'lightweight-charts'
import type { ChartPlan, PlanPath, PlanTrade } from '../lib/aiPlan'

/** How many empty candles to the right of the newest one the plan is drawn over. */
export const PLAN_BARS = 24

const UP = '#10b981'
const DOWN = '#f43f5e'
/** The way to a level is only an "if", so it is grey; the expected move after it has a colour. */
const IF_COLOUR = '#94a3b8'
const LABEL_BACK = 'rgba(15, 23, 42, 0.85)'
const TARGET_FILL = 'rgba(16, 185, 129, 0.16)'
const STOP_FILL = 'rgba(244, 63, 94, 0.18)'
const ARROW = 8

/** Drawing context the library passes to a renderer. */
type Target = Parameters<IPrimitivePaneRenderer['draw']>[0]
/** A corner of a path in pixels. */
type Pixel = { x: number; y: number }

/**
 * A chart plug-in (Lightweight Charts "series primitive") that draws the AI's plan in the empty
 * space right of the newest candle (ADR-0124): a path per level call, grey up to the level and
 * green or red with an arrow after it, and a small box for the next waiting trade.
 *
 * Prices are turned into pixels at every redraw, so the plan follows zooming and scrolling.
 */
export class PlanPathsPrimitive implements ISeriesPrimitive<Time> {
  private chart: IChartApiBase<Time> | null = null
  private series: ISeriesApi<SeriesType, Time> | null = null
  private requestUpdate: (() => void) | null = null
  private plan: ChartPlan | null = null
  private lastIndex = 0
  private labels = true
  private readonly views: readonly IPrimitivePaneView[]

  /** Creates the plug-in with no plan shown. */
  constructor() {
    const renderer: IPrimitivePaneRenderer = { draw: (target) => this.draw(target) }
    this.views = [{ zOrder: () => 'normal', renderer: () => renderer }]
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
   * @param plan what to draw
   * @param lastIndex position of the newest candle, where the plan starts
   * @param labels whether there is room to write on the chart (not on a phone)
   */
  setPlan(plan: ChartPlan | null, lastIndex: number, labels: boolean): void {
    this.plan = plan
    this.lastIndex = lastIndex
    this.labels = labels
    this.requestUpdate?.()
  }

  /** Paints the trade box first, so the paths stay readable on top of it. */
  private draw(target: Target): void {
    const plan = this.plan
    if (!plan) {
      return
    }
    target.useMediaCoordinateSpace(({ context }) => {
      context.save()
      if (plan.trade) {
        this.drawTrade(context, plan.trade)
      }
      plan.paths.forEach((path) => this.drawPath(context, path))
      context.restore()
    })
  }

  /** Pixel of a price at a share (0 to 1) of the plan's width, or null while it is unknown. */
  private pixel(at: number, price: number): Pixel | null {
    // The library knows only whole candles, so the place between two comes from their spacing.
    const scale = this.chart?.timeScale()
    const start = scale?.logicalToCoordinate(this.lastIndex as Logical)
    const x = scale && start != null ? start + at * PLAN_BARS * scale.options().barSpacing : null
    const y = this.series?.priceToCoordinate(price)
    return x === null || y == null ? null : { x, y }
  }

  /** The waiting trade: green from entry to target, red from entry to stop. */
  private drawTrade(context: CanvasRenderingContext2D, trade: PlanTrade): void {
    const from = this.pixel(0.08, trade.trigger)
    const to = this.pixel(1, trade.trigger)
    const target = this.pixel(1, trade.target)
    const stop = this.pixel(1, trade.stop)
    if (!from || !to || !target || !stop) {
      return
    }
    const width = to.x - from.x
    context.fillStyle = TARGET_FILL
    context.fillRect(from.x, Math.min(from.y, target.y), width, Math.abs(target.y - from.y))
    context.fillStyle = STOP_FILL
    context.fillRect(from.x, Math.min(from.y, stop.y), width, Math.abs(stop.y - from.y))
  }

  /** One path: the grey "if" part, the coloured expected part with its arrow, and the label. */
  private drawPath(context: CanvasRenderingContext2D, path: PlanPath): void {
    const pixels = path.points.map((p) => this.pixel(p.at, p.price))
    if (!pixels.every((p) => p !== null)) {
      return
    }
    const turn = pixels[path.turn]
    const end = pixels[pixels.length - 1]
    const before = pixels[pixels.length - 2]
    const colour = path.up ? UP : DOWN
    context.lineJoin = 'round'
    context.lineWidth = 1.5
    context.strokeStyle = IF_COLOUR
    context.setLineDash([3, 4])
    line(context, pixels.slice(0, path.turn + 1))
    context.lineWidth = 2
    context.strokeStyle = colour
    context.setLineDash([7, 4])
    line(context, pixels.slice(path.turn))
    context.setLineDash([])
    arrow(context, before, end, colour)
    if (this.labels) {
      // Beside the corner, on the side the path does not go to, so the line never crosses it.
      writeLabel(context, path.label, turn.x, turn.y + (path.up ? 14 : -14), colour)
    }
  }
}

/** Strokes a line through the given corners. */
function line(context: CanvasRenderingContext2D, pixels: readonly Pixel[]): void {
  if (pixels.length < 2) {
    return
  }
  context.beginPath()
  pixels.forEach((p, i) => (i === 0 ? context.moveTo(p.x, p.y) : context.lineTo(p.x, p.y)))
  context.stroke()
}

/** Fills an arrow head at the end of a line. */
function arrow(context: CanvasRenderingContext2D, from: Pixel, to: Pixel, colour: string): void {
  const angle = Math.atan2(to.y - from.y, to.x - from.x)
  context.fillStyle = colour
  context.beginPath()
  context.moveTo(to.x, to.y)
  for (const side of [-1, 1]) {
    const a = angle + Math.PI + side * 0.45
    context.lineTo(to.x + ARROW * Math.cos(a), to.y + ARROW * Math.sin(a))
  }
  context.closePath()
  context.fill()
}

/** Writes a short text centred on a point, on a dark back so candles and lines do not cut it. */
function writeLabel(
  context: CanvasRenderingContext2D,
  text: string,
  x: number,
  y: number,
  colour: string,
): void {
  context.font = "500 11px 'Inter Variable', Inter, sans-serif"
  context.textAlign = 'center'
  context.textBaseline = 'middle'
  const width = context.measureText(text).width
  context.fillStyle = LABEL_BACK
  context.fillRect(x - width / 2 - 4, y - 8, width + 8, 16)
  context.fillStyle = colour
  context.fillText(text, x, y)
}
