import {
  CandlestickSeries,
  ColorType,
  createChart,
  CrosshairMode,
  createSeriesMarkers,
  HistogramSeries,
  LineSeries,
  LineStyle,
  type AutoscaleInfo,
  type CandlestickData,
  type IChartApi,
  type MouseEventParams,
  type IPriceLine,
  type ISeriesApi,
  type ISeriesMarkersPluginApi,
  type SeriesMarker,
  type Time,
  type UTCTimestamp,
} from 'lightweight-charts'
import { useEffect, useRef, useState } from 'react'
import {
  ema,
  EMA_LINES,
  isLiveUpdate,
  type Bar,
  type ChartLevel,
  type ChartMarker,
  type PlanZone,
} from '../lib/candles'
import { formatWhen, formatNumber, tickDecimals } from '../lib/format'
import { PlanZonesPrimitive } from './planZones'

/** Props of {@link CandleChart}. */
export interface CandleChartProps {
  onInspect?: (seconds: number) => void
  bars: readonly Bar[]
  /** Instrument tick size; sets the price scale's precision. */
  tickSize?: string
  /** EMA periods to draw (subset of {@link EMA_LINES}). */
  emas?: readonly number[]
  showVolume?: boolean
  markers?: readonly ChartMarker[]
  levels?: readonly ChartLevel[]
  /** A trade plan to shade: red stop zone, green target zone (ADR-0029). */
  zone?: PlanZone | null
  /** Changing this (for example symbol + timeframe) re-fits the view to the data. */
  resetKey: string
  /** CSS height class of the chart area. */
  heightClass?: string
  /** Name shown at the top left, for example "Gold · 15m". */
  title?: string
  /** How many of the newest candles are in view when a chart opens; older ones are a scroll away. */
  visibleBars?: number
  /**
   * When set, a click on the chart gives the price under the pointer here instead of selecting a
   * candle, for drawing your own level (ADR-0111).
   */
  onPickPrice?: (price: number) => void
}

const UP = '#10b981'
const DOWN = '#f43f5e'
const GRID = '#1e293b'
const AXIS = '#334155'
/** Colour, width and dash of each kind of price line (see ChartLevel). */
const LEVEL_STYLE = {
  entry: { color: '#38bdf8', lineWidth: 2, lineStyle: LineStyle.Solid },
  stop: { color: DOWN, lineWidth: 1, lineStyle: LineStyle.Dashed },
  target: { color: UP, lineWidth: 1, lineStyle: LineStyle.Dashed },
  key: { color: '#64748b', lineWidth: 1, lineStyle: LineStyle.Dotted },
  readyLong: { color: UP, lineWidth: 1, lineStyle: LineStyle.LargeDashed },
  readyShort: { color: DOWN, lineWidth: 1, lineStyle: LineStyle.LargeDashed },
  mine: { color: '#f59e0b', lineWidth: 2, lineStyle: LineStyle.Dashed },
} as const
/** Empty candles kept at the right edge, and more of them when price lines bring labels. */
const RIGHT_GAP = 6
const RIGHT_GAP_WITH_LABELS = 26
/** A chart narrower than this (a phone) shows prices without names, and fewer, wider candles. */
const NAMES_MIN_WIDTH = 560
const PHONE_BARS = 60
/** The scale stretches to show the trade's own levels, but never past this many times the candles' range. */
const MAX_STRETCH = 1.8
/** Lines that belong to a trade, so they should be in view. */
const TRADE_LINES: ReadonlySet<ChartLevel['kind']> = new Set(['entry', 'stop', 'target'])
/** A line counts as hovered when the pointer is this many pixels from it. */
const HOVER_PX = 6
/** Width of the hover note in pixels (Tailwind w-72). */
const NOTE_WIDTH = 288
const MARKER_STYLE = {
  long: { position: 'belowBar', color: UP, shape: 'arrowUp' },
  short: { position: 'aboveBar', color: DOWN, shape: 'arrowDown' },
  skip: { position: 'aboveBar', color: '#64748b', shape: 'circle' },
  note: { position: 'aboveBar', color: '#f59e0b', shape: 'square' },
  step: { position: 'aboveBar', color: '#f59e0b', shape: 'circle' },
} as const

/** Chart time from Unix seconds. */
const t = (seconds: number) => seconds as UTCTimestamp

/**
 * Candlestick chart in the TradingView style, built on TradingView Lightweight Charts (ADR-0017,
 * ADR-0040): candles with a volume pane underneath, optional EMA lines, AI decision markers,
 * horizontal lines for entry, stop, targets, key levels and the AI's waiting trades, and a shaded
 * plan (red stop zone, green target zone).
 *
 * Like TradingView it shows the hovered candle's open, high, low, close and change at the top left
 * (the newest candle when the pointer is away), opens zoomed in on the newest candles, and explains
 * a line (for example why the AI waits to buy there) when the pointer rests on it.
 *
 * The library is imperative, so the chart and its series are created once in an effect and kept in
 * refs; each later effect updates only the part whose input changed. A live price changes only the
 * newest bar, and is pushed with `update` instead of redrawing every candle.
 */
export function CandleChart({
  onInspect,
  bars,
  tickSize,
  emas = [],
  showVolume = true,
  markers = [],
  levels = [],
  zone = null,
  resetKey,
  heightClass = 'h-[clamp(26rem,62vh,44rem)]',
  title,
  visibleBars = 120,
  onPickPrice,
}: CandleChartProps) {
  const inspect = useRef(onInspect)
  useEffect(() => {
    inspect.current = onInspect
  }, [onInspect])
  const pick = useRef(onPickPrice)
  useEffect(() => {
    pick.current = onPickPrice
  }, [onPickPrice])
  const containerRef = useRef<HTMLDivElement>(null)
  const chartRef = useRef<IChartApi | null>(null)
  const candlesRef = useRef<ISeriesApi<'Candlestick'> | null>(null)
  const volumeRef = useRef<ISeriesApi<'Histogram'> | null>(null)
  const emaRefs = useRef(new Map<number, ISeriesApi<'Line'>>())
  const markersRef = useRef<ISeriesMarkersPluginApi<Time> | null>(null)
  const levelRefs = useRef<IPriceLine[]>([])
  const zonesRef = useRef<PlanZonesPrimitive | null>(null)
  const drawnRef = useRef<readonly Bar[]>([])
  const pendingFitRef = useRef(true)
  const levelsRef = useRef<readonly ChartLevel[]>(levels)
  const markersByTimeRef = useRef(new Map<number, string>())
  const [hover, setHover] = useState<Hover | null>(null)

  const labelled = levels.length > 0

  // Create the chart once: candles in pane 0, volume in pane 1, one line per EMA period.
  useEffect(() => {
    if (!containerRef.current) {
      return
    }
    const chart = createChart(containerRef.current, {
      autoSize: true,
      layout: {
        background: { type: ColorType.Solid, color: 'transparent' },
        textColor: '#94a3b8',
        fontSize: 12,
        panes: { separatorColor: GRID },
      },
      grid: { vertLines: { color: `${GRID}99` }, horzLines: { color: `${GRID}99` } },
      // Free crosshair (not snapped to closes), dashed like TradingView's.
      crosshair: {
        mode: CrosshairMode.Normal,
        vertLine: { color: '#64748b', style: LineStyle.Dashed, labelBackgroundColor: AXIS },
        horzLine: { color: '#64748b', style: LineStyle.Dashed, labelBackgroundColor: AXIS },
      },
      timeScale: {
        timeVisible: true,
        secondsVisible: false,
        borderColor: AXIS,
        rightOffset: RIGHT_GAP,
      },
      rightPriceScale: { borderColor: AXIS, scaleMargins: { top: 0.08, bottom: 0.08 } },
    })
    candlesRef.current = chart.addSeries(CandlestickSeries, {
      upColor: UP,
      downColor: DOWN,
      borderVisible: false,
      wickUpColor: UP,
      wickDownColor: DOWN,
      autoscaleInfoProvider: (candleRange: () => AutoscaleInfo | null) => {
        const info = candleRange()
        return info?.priceRange
          ? { ...info, priceRange: rangeWithTrade(info.priceRange, levelsRef.current) }
          : info
      },
    })
    volumeRef.current = chart.addSeries(
      HistogramSeries,
      { priceFormat: { type: 'volume' }, lastValueVisible: false, priceLineVisible: false },
      1,
    )
    chart.panes()[1]?.setHeight(80)
    for (const line of EMA_LINES) {
      emaRefs.current.set(
        line.period,
        chart.addSeries(LineSeries, {
          color: line.color,
          lineWidth: 1,
          lastValueVisible: false,
          priceLineVisible: false,
          crosshairMarkerVisible: false,
        }),
      )
    }
    markersRef.current = createSeriesMarkers(candlesRef.current, [])
    const zones = new PlanZonesPrimitive()
    candlesRef.current.attachPrimitive(zones)
    zonesRef.current = zones
    chartRef.current = chart

    // Hover: the candle under the pointer for the legend, and a line near the pointer for its note.
    const onMove = (param: MouseEventParams<Time>) => {
      const series = candlesRef.current
      if (!series || !param.point || param.time == null) {
        setHover(null)
        return
      }
      const bar = param.seriesData.get(series) as CandlestickData<Time> | undefined
      const y = param.point.y
      const line = levelsRef.current.find((level) => {
        const ly = level.note ? series.priceToCoordinate(level.price) : null
        return ly != null && Math.abs(ly - y) <= HOVER_PX
      })
      setHover({
        bar: bar && 'open' in bar ? bar : null,
        marker: markersByTimeRef.current.get(Number(param.time)) ?? null,
        line: line
          ? {
              level: line,
              x: param.point.x,
              y,
              // near the right edge the note opens to the left of the pointer
              flip: param.point.x > (containerRef.current?.clientWidth ?? 0) - NOTE_WIDTH - 24,
            }
          : null,
      })
    }
    const click = (p: MouseEventParams<Time>) => {
      if (pick.current && p.point && candlesRef.current) {
        const price = candlesRef.current.coordinateToPrice(p.point.y)
        if (price != null) pick.current(price)
        return
      }
      if (
        p.point &&
        typeof p.time === 'number' &&
        candlesRef.current &&
        p.seriesData.has(candlesRef.current)
      )
        inspect.current?.(p.time)
    }
    chart.subscribeClick(click)
    chart.subscribeCrosshairMove(onMove)
    const emaSeries = emaRefs.current
    return () => {
      chart.unsubscribeClick(click)
      chart.unsubscribeCrosshairMove(onMove)
      chart.remove()
      chartRef.current = null
      candlesRef.current = null
      volumeRef.current = null
      markersRef.current = null
      zonesRef.current = null
      emaSeries.clear()
      levelRefs.current = []
      drawnRef.current = []
    }
  }, [])

  // Where names are drawn on the price lines, keep them beside the candles, not on top of them.
  useEffect(() => {
    chartRef.current?.timeScale().applyOptions({
      rightOffset:
        labelled && roomForNames(containerRef.current) ? RIGHT_GAP_WITH_LABELS : RIGHT_GAP,
    })
  }, [labelled])

  // Price precision follows the instrument's tick size, so the axis shows 46,460.5, not 46460.57.
  useEffect(() => {
    if (tickSize && Number(tickSize) > 0) {
      candlesRef.current?.applyOptions({
        priceFormat: {
          type: 'price',
          precision: tickDecimals(tickSize),
          minMove: Number(tickSize),
        },
      })
    }
  }, [tickSize])

  useEffect(() => {
    pendingFitRef.current = true
  }, [resetKey])

  // Candles and volume: a full redraw for new history, a single update for a live tick.
  useEffect(() => {
    const candles = candlesRef.current
    const volume = volumeRef.current
    if (!candles || !volume) {
      return
    }
    const previous = drawnRef.current
    const last = bars.at(-1)
    if (last && isLiveUpdate(previous, bars)) {
      candles.update(barOhlc(last))
      if (bars.length > previous.length) {
        volume.update(volumeBar(last))
      }
    } else {
      candles.setData(bars.map(barOhlc))
      volume.setData(bars.map(volumeBar))
      if (pendingFitRef.current && bars.length > 0) {
        // Open zoomed in on the newest candles, as TradingView does; older ones are a scroll away.
        const timeScale = chartRef.current?.timeScale()
        const names = roomForNames(containerRef.current)
        const shown = names ? visibleBars : Math.min(visibleBars, PHONE_BARS)
        if (bars.length > shown) {
          timeScale?.setVisibleLogicalRange({
            from: bars.length - shown,
            to: bars.length + (labelled && names ? RIGHT_GAP_WITH_LABELS : RIGHT_GAP),
          })
        } else {
          timeScale?.fitContent()
        }
        pendingFitRef.current = false
      }
    }
    drawnRef.current = bars
  }, [bars, visibleBars, labelled])

  // Volume pane on or off.
  useEffect(() => {
    volumeRef.current?.applyOptions({ visible: showVolume })
    chartRef.current?.panes()[1]?.setHeight(showVolume ? 80 : 0)
  }, [showVolume])

  // EMA lines, recomputed from the same bars the candles show.
  const emaKey = emas.join(',')
  useEffect(() => {
    const wanted = new Set(emaKey.split(',').filter(Boolean).map(Number))
    for (const [period, series] of emaRefs.current) {
      series.setData(
        wanted.has(period)
          ? ema(bars, period).map((p) => ({ time: t(p.time), value: p.value }))
          : [],
      )
    }
  }, [bars, emaKey])

  // Decision markers. The library needs them sorted by time.
  useEffect(() => {
    // Decisions are bare arrows (their text shows in the legend on hover), so labels never pile up;
    // the trade manager's notes keep their short text on the chart.
    const sorted = [...markers].sort((a, b) => a.time - b.time)
    const drawn: SeriesMarker<Time>[] = sorted.map((m) => ({
      time: t(m.time),
      ...MARKER_STYLE[m.kind],
      text: m.kind === 'note' ? m.text : undefined,
      size: m.kind === 'long' || m.kind === 'short' ? 1 : 0.5,
    }))
    markersRef.current?.setMarkers(drawn)
    const byTime = new Map<number, string>()
    for (const m of sorted) {
      if (m.text) {
        byTime.set(m.time, [byTime.get(m.time), m.text].filter(Boolean).join(' · '))
      }
    }
    markersByTimeRef.current = byTime
  }, [markers])

  // Price lines: the trade's entry, stop and targets, key levels and the AI's waiting trades.
  useEffect(() => {
    levelsRef.current = levels
    const candles = candlesRef.current
    if (!candles) {
      return
    }
    levelRefs.current.forEach((line) => candles.removePriceLine(line))
    const names = roomForNames(containerRef.current)
    levelRefs.current = levels.map((level) =>
      candles.createPriceLine({
        price: level.price,
        ...LEVEL_STYLE[level.kind],
        axisLabelVisible: true,
        title: names ? level.title : '',
      }),
    )
  }, [levels])

  // The shaded plan, drawn by a chart plug-in under the candles.
  useEffect(() => {
    zonesRef.current?.setZone(zone)
  }, [zone])

  const notes = markers.filter((m) => m.kind === 'note')
  const shown = hover?.bar ?? lastOhlc(bars)
  const decimals = tickSize && Number(tickSize) > 0 ? tickDecimals(tickSize) : 2
  return (
    <>
      {notes.length > 0 && (
        <nav
          aria-label="Jump to execution candle"
          className="flex items-center gap-2 overflow-x-auto pb-2 text-xs whitespace-nowrap"
        >
          <button
            type="button"
            className="rounded bg-slate-800 p-2 text-cyan-200"
            onClick={() => chartRef.current?.timeScale().scrollToRealTime()}
          >
            Latest candle
          </button>
          {notes.map((m) => {
            const i = bars.findIndex((b) => b.time === m.time)
            const from = Math.max(0, Math.min(i - 20, bars.length - 38))
            return (
              <button
                type="button"
                key={m.time}
                disabled={i < 0}
                className="rounded border border-slate-700 p-2 text-sky-200 disabled:text-slate-500"
                onClick={() =>
                  chartRef.current?.timeScale().setVisibleLogicalRange({ from, to: from + 40 })
                }
              >
                {m.text} · {formatWhen(m.time * 1000)}
                {i < 0 ? ' · outside chart' : ''}
              </button>
            )
          })}
        </nav>
      )}
      <div className={`relative ${heightClass} w-full`}>
        <div
          ref={containerRef}
          className={`h-full w-full ${onPickPrice ? 'cursor-crosshair' : ''}`}
          data-testid="candle-chart"
        />
        <OhlcLegend title={title} bar={shown} decimals={decimals} marker={hover?.marker ?? null} />
        {hover?.line && <LineNote hovered={hover.line} />}
      </div>
    </>
  )
}

/** Whether the chart is wide enough to write the names of the price lines next to the candles. */
function roomForNames(container: HTMLElement | null): boolean {
  return (container?.clientWidth ?? 0) >= NAMES_MIN_WIDTH
}

/**
 * The price range to show: the candles in view plus the trade's entry, stop and targets, so an open
 * trade is never cut off. A target far away does not squash the candles: the range stops growing at
 * {@link MAX_STRETCH} times theirs.
 */
function rangeWithTrade(
  candles: { minValue: number; maxValue: number },
  levels: readonly ChartLevel[],
): { minValue: number; maxValue: number } {
  const room = ((MAX_STRETCH - 1) * (candles.maxValue - candles.minValue)) / 2
  const prices = levels.filter((l) => TRADE_LINES.has(l.kind)).map((l) => l.price)
  return {
    minValue: Math.max(candles.minValue - room, Math.min(candles.minValue, ...prices)),
    maxValue: Math.min(candles.maxValue + room, Math.max(candles.maxValue, ...prices)),
  }
}

/** What the pointer is over: a candle, a decision marker on it, and maybe a price line. */
interface Hover {
  bar: OhlcValues | null
  marker: string | null
  line: HoveredLine | null
}

/** A price line under the pointer and where to show its note. */
interface HoveredLine {
  level: ChartLevel
  x: number
  y: number
  flip: boolean
}

/** Open, high, low and close of one candle. */
interface OhlcValues {
  open: number
  high: number
  low: number
  close: number
}

/**
 * TradingView-style legend at the top left: name, then O H L C and the change of the candle under
 * the pointer, green when it closed up and red when down.
 */
function OhlcLegend({
  title,
  bar,
  decimals,
  marker,
}: {
  title?: string
  bar: OhlcValues | null
  decimals: number
  marker: string | null
}) {
  const up = bar ? bar.close >= bar.open : true
  const change = bar ? bar.close - bar.open : 0
  const pct = bar && bar.open ? (change / bar.open) * 100 : 0
  const tone = up ? 'text-emerald-300' : 'text-rose-300'
  const value = (v: number) => formatNumber(v, decimals)
  return (
    <div
      className="pointer-events-none absolute top-1 left-2 z-10 space-y-0.5 text-xs"
      data-testid="chart-legend"
    >
      <div className="flex flex-wrap items-center gap-x-3 font-mono tabular-nums">
        {title && <span className="font-sans font-semibold text-slate-200">{title}</span>}
        {bar && (
          <>
            <span className="text-slate-500">
              O <span className={tone}>{value(bar.open)}</span>
            </span>
            <span className="text-slate-500">
              H <span className={tone}>{value(bar.high)}</span>
            </span>
            <span className="text-slate-500">
              L <span className={tone}>{value(bar.low)}</span>
            </span>
            <span className="text-slate-500">
              C <span className={tone}>{value(bar.close)}</span>
            </span>
            <span className={tone}>
              {change >= 0 ? '+' : ''}
              {value(change)} ({pct >= 0 ? '+' : ''}
              {pct.toFixed(2)}%)
            </span>
          </>
        )}
      </div>
      {marker && <div className="text-amber-200">{marker}</div>}
    </div>
  )
}

/** The note of the price line under the pointer, in a small card beside it. */
function LineNote({ hovered }: { hovered: HoveredLine }) {
  const { level, x, y, flip } = hovered
  return (
    <div
      role="tooltip"
      className="pointer-events-none absolute z-20 w-72 rounded-md border border-slate-700 bg-slate-900/95 px-3 py-2 text-xs text-slate-200 shadow-lg"
      style={{ left: flip ? Math.max(8, x - NOTE_WIDTH - 14) : x + 14, top: Math.max(8, y + 10) }}
    >
      <p className="font-semibold">{level.title}</p>
      <p className="mt-0.5 text-slate-300">{level.note}</p>
    </div>
  )
}

/** The newest candle's values, for the legend while the pointer is off the chart. */
function lastOhlc(bars: readonly Bar[]): OhlcValues | null {
  const last = bars.at(-1)
  return last ? { open: last.open, high: last.high, low: last.low, close: last.close } : null
}

/** Volume column of a bar, tinted by the candle's direction. */
function volumeBar(b: Bar) {
  return { time: t(b.time), value: b.volume, color: b.close >= b.open ? `${UP}66` : `${DOWN}66` }
}

/** OHLC point of a bar in the library's format. */
function barOhlc(b: Bar) {
  return { time: t(b.time), open: b.open, high: b.high, low: b.low, close: b.close }
}
