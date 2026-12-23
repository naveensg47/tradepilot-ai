import { describe, expect, it } from 'vitest'
import { ChartSync, type LogicalSpan, type SyncedChart } from './chartSync'

/** What a test can read back from a fake chart. */
interface FakeChart extends SyncedChart {
  span: LogicalSpan | null
  pointed?: number | null
  moves: number
}

/** A chart that reports its own moves to the group, as the real one does. */
function fakeChart(sync: ChartSync, count: number, span: LogicalSpan | null): FakeChart {
  const chart: FakeChart = {
    span,
    moves: 0,
    count: () => count,
    range: () => chart.span,
    setRange(next: LogicalSpan) {
      chart.span = next
      chart.moves++
      sync.moved(chart)
    },
    pointAt(time: number | null) {
      chart.pointed = time
    },
  }
  return chart
}

describe('ChartSync', () => {
  it('shows the same time on both charts, counted from the newest candle', () => {
    const sync = new ChartSync()
    const btc = fakeChart(sync, 500, { from: 300, to: 420 })
    const gold = fakeChart(sync, 480, { from: 400, to: 500 })
    sync.join(btc)
    sync.join(gold)
    sync.lead(btc)
    sync.moved(btc)
    expect(gold.span).toEqual({ from: 280, to: 400 })
    // gold's own report of the move does not push Bitcoin back
    expect(btc.moves).toBe(0)
  })

  it('leaves the other chart alone when a chart moves on its own', () => {
    const sync = new ChartSync()
    const btc = fakeChart(sync, 500, { from: 300, to: 420 })
    const gold = fakeChart(sync, 500, { from: 380, to: 526 })
    sync.join(btc)
    sync.join(gold)
    sync.moved(btc)
    sync.lead(gold)
    sync.moved(btc)
    expect(gold.moves).toBe(0)
  })

  it('does not move a chart that already shows that time or has no candles', () => {
    const sync = new ChartSync()
    const btc = fakeChart(sync, 500, { from: 300, to: 420 })
    const same = fakeChart(sync, 500, { from: 300.001, to: 420 })
    const empty = fakeChart(sync, 0, null)
    ;[btc, same, empty].forEach((c) => sync.join(c))
    sync.lead(btc)
    sync.moved(btc)
    expect(same.moves).toBe(0)
    expect(empty.moves).toBe(0)
  })

  it('points at the same candle, and stops when the pointer leaves', () => {
    const sync = new ChartSync()
    const btc = fakeChart(sync, 500, null)
    const gold = fakeChart(sync, 500, null)
    sync.join(btc)
    sync.join(gold)
    sync.lead(btc)
    sync.point(btc, 1_800_000_000)
    expect(gold.pointed).toBe(1_800_000_000)
    sync.release(btc)
    expect(gold.pointed).toBeNull()
    sync.point(btc, 1_800_000_900)
    expect(gold.pointed).toBeNull()
  })

  it('forgets a chart that left', () => {
    const sync = new ChartSync()
    const btc = fakeChart(sync, 500, { from: 300, to: 420 })
    const gold = fakeChart(sync, 500, { from: 0, to: 100 })
    sync.join(btc)
    const leave = sync.join(gold)
    leave()
    sync.lead(btc)
    sync.moved(btc)
    expect(gold.moves).toBe(0)
  })
})
