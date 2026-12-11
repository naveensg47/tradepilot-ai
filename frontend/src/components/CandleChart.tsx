import {
  CandlestickSeries,
  ColorType,
  createChart,
  createSeriesMarkers,
  HistogramSeries,
  LineSeries,
  LineStyle,
  type IChartApi,
  type IPriceLine,
  type ISeriesApi,
  type ISeriesMarkersPluginApi,
  type SeriesMarker,
  type Time,
  type UTCTimestamp,
} from 'lightweight-charts'
import { useEffect, useRef } from 'react'
import {
  ema,
  EMA_LINES,
  isLiveUpdate,
  type Bar,
  type ChartLevel,
  type ChartMarker,
  type PlanZone,
} from '../lib/candles'
import { tickDecimals } from '../lib/format'
import { PlanZonesPrimitive } from './planZones'

/** Props of {@link CandleChart}. */
export interface CandleChartProps {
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
}

const UP = '#10b981'
const DOWN = '#f43f5e'
const LEVEL_COLOURS = { entry: '#38bdf8', stop: DOWN, target: UP } as const
const MARKER_STYLE = {
  long: { position: 'belowBar', color: UP, shape: 'arrowUp' },
  short: { position: 'aboveBar', color: DOWN, shape: 'arrowDown' },
  skip: { position: 'aboveBar', color: '#64748b', shape: 'circle' },
  note: { position: 'aboveBar', color: '#f59e0b', shape: 'square' },
} as const

/** Chart time from Unix seconds. */
const t = (seconds: number) => seconds as UTCTimestamp

/**
 * Candlestick chart in the TradingView style, built on TradingView Lightweight Charts (ADR-0017):
 * candles with a volume pane underneath, optional EMA lines, AI decision markers, horizontal
 * lines for entry, stop and targets, and a shaded plan (red stop zone, green target zone).
 *
 * The library is imperative, so the chart and its series are created once in an effect and kept in
 * refs; each later effect updates only the part whose input changed. A live price changes only the
 * newest bar, and is pushed with `update` instead of redrawing every candle.
 */
export function CandleChart({
  bars,
  tickSize,
  emas = [],
  showVolume = true,
  markers = [],
  levels = [],
  zone = null,
  resetKey,
  heightClass = 'h-[28rem]',
}: CandleChartProps) {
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
        panes: { separatorColor: '#1e293b' },
      },
      grid: { vertLines: { color: '#1e293b' }, horzLines: { color: '#1e293b' } },
      timeScale: {
        timeVisible: true,
        secondsVisible: false,
        borderColor: '#334155',
        rightOffset: 6,
      },
      rightPriceScale: { borderColor: '#334155' },
    })
    candlesRef.current = chart.addSeries(CandlestickSeries, {
      upColor: UP,
      downColor: DOWN,
      borderVisible: false,
      wickUpColor: UP,
      wickDownColor: DOWN,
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
    const emaSeries = emaRefs.current
    return () => {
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
        chartRef.current?.timeScale().fitContent()
        pendingFitRef.current = false
      }
    }
    drawnRef.current = bars
  }, [bars])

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
    const sorted = [...markers].sort((a, b) => a.time - b.time)
    const drawn: SeriesMarker<Time>[] = sorted.map((m) => ({
      time: t(m.time),
      ...MARKER_STYLE[m.kind],
      text: m.text,
      size: m.kind === 'skip' || m.kind === 'note' ? 0.5 : 1,
    }))
    markersRef.current?.setMarkers(drawn)
  }, [markers])

  // Entry, stop and target lines.
  useEffect(() => {
    const candles = candlesRef.current
    if (!candles) {
      return
    }
    levelRefs.current.forEach((line) => candles.removePriceLine(line))
    levelRefs.current = levels.map((level) =>
      candles.createPriceLine({
        price: level.price,
        color: LEVEL_COLOURS[level.kind],
        lineWidth: 1,
        lineStyle: level.kind === 'entry' ? LineStyle.Solid : LineStyle.Dashed,
        axisLabelVisible: true,
        title: level.title,
      }),
    )
  }, [levels])

  // The shaded plan, drawn by a chart plug-in under the candles.
  useEffect(() => {
    zonesRef.current?.setZone(zone)
  }, [zone])

  // Fit the whole history into view once the data for a new instrument or timeframe arrives.
  // Declared before the data effect, so on the render that brings new bars the flag is already set.

  return <div ref={containerRef} className={`${heightClass} w-full`} data-testid="candle-chart" />
}

/** Volume column of a bar, tinted by the candle's direction. */
function volumeBar(b: Bar) {
  return { time: t(b.time), value: b.volume, color: b.close >= b.open ? `${UP}66` : `${DOWN}66` }
}

/** OHLC point of a bar in the library's format. */
function barOhlc(b: Bar) {
  return { time: t(b.time), open: b.open, high: b.high, low: b.low, close: b.close }
}
