import { act, renderHook } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { CHART_TIMEFRAME_KEY, useChartTimeframe } from './useChartTimeframe'

describe('useChartTimeframe', () => {
  afterEach(() => localStorage.clear())

  it('opens on 15m, then remembers the pick', () => {
    const first = renderHook(() => useChartTimeframe())
    expect(first.result.current[0]).toBe('15m')
    act(() => first.result.current[1]('5m'))
    expect(first.result.current[0]).toBe('5m')
    expect(localStorage.getItem(CHART_TIMEFRAME_KEY)).toBe('5m')

    const again = renderHook(() => useChartTimeframe())
    expect(again.result.current[0]).toBe('5m')
  })

  it('ignores an unknown saved value', () => {
    localStorage.setItem(CHART_TIMEFRAME_KEY, '7m')
    expect(renderHook(() => useChartTimeframe()).result.current[0]).toBe('15m')
  })
})
