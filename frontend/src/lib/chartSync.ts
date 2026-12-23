/**
 * Moves charts together (ADR-0126): scroll, zoom or point at a candle on one, and the others show
 * the same stretch of time and the same candle. It knows nothing about the chart library beyond the
 * few methods below, so it can be tested without a canvas.
 */

/** The part of a chart the group needs. */
export interface SyncedChart {
  /** How many candles are drawn. */
  count(): number
  /** Candle numbers at the left and right edge, or null before anything is drawn. */
  range(): LogicalSpan | null
  setRange(range: LogicalSpan): void
  /** Points the crosshair at the candle opened at this time (Unix seconds), or hides it on null. */
  pointAt(time: number | null): void
}

/** The visible stretch, in candle numbers (0 is the oldest candle; fractions are allowed). */
export interface LogicalSpan {
  from: number
  to: number
}

/** Smaller differences than this many candles cannot be seen, so they are not passed on. */
const SAME = 0.01

/**
 * A group of charts that follow each other.
 *
 * Only the chart the trader is using leads. Charts also move on their own (a new candle, a redraw,
 * room made for the AI's plan), and if those moves were passed on two charts would push each other.
 */
export class ChartSync {
  private readonly charts = new Set<SyncedChart>()
  private leader: SyncedChart | null = null

  /**
   * Adds a chart.
   *
   * @returns a function that takes it out again
   */
  join(chart: SyncedChart): () => void {
    this.charts.add(chart)
    return () => {
      this.charts.delete(chart)
      this.release(chart)
    }
  }

  /** The trader started using this chart: from now on the others follow it. */
  lead(chart: SyncedChart): void {
    this.leader = chart
  }

  /** The trader left this chart: nothing leads, and the crosshairs on the others go away. */
  release(chart: SyncedChart): void {
    if (this.leader === chart) {
      this.point(chart, null)
      this.leader = null
    }
  }

  /**
   * The visible stretch of a chart changed. Counted from the newest candle and not from the oldest,
   * so charts with a different number of candles still show the same time.
   */
  moved(chart: SyncedChart): void {
    const span = chart.range()
    if (!span || chart.count() === 0) {
      return
    }
    for (const other of this.followersOf(chart)) {
      if (other.count() === 0) {
        continue
      }
      const shift = other.count() - chart.count()
      const wanted = { from: span.from + shift, to: span.to + shift }
      const now = other.range()
      if (!now || Math.abs(now.from - wanted.from) > SAME || Math.abs(now.to - wanted.to) > SAME) {
        other.setRange(wanted)
      }
    }
  }

  /** The pointer is over the candle opened at this time, or over none (null). */
  point(chart: SyncedChart, time: number | null): void {
    this.followersOf(chart).forEach((other) => other.pointAt(time))
  }

  /** The other charts, but only when this one leads. */
  private followersOf(chart: SyncedChart): SyncedChart[] {
    return this.leader === chart ? [...this.charts].filter((c) => c !== chart) : []
  }
}
