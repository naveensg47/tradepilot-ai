import { describe, expect, it } from 'vitest'
import type { TradingModeInfo } from '../api/autopilotTypes'
import { describeMode } from './tradingMode'

const info = (over: Partial<TradingModeInfo>): TradingModeInfo => ({
  mode: 'PAPER',
  exchangeAvailable: true,
  blocker: null,
  testnet: true,
  exchange: 'Delta',
  ...over,
})

describe('describeMode', () => {
  it('names paper, testnet and real money in words', () => {
    expect(describeMode(info({}), false).label).toBe('Practice only')
    expect(describeMode(info({ mode: 'EXCHANGE' }), false).label).toBe('Testnet orders')
    expect(describeMode(info({ mode: 'EXCHANGE', testnet: false }), false).label).toBe('REAL MONEY')
  })

  it('never guesses when the mode is not known', () => {
    expect(describeMode(undefined, false).label).toBe('Checking mode…')
    expect(describeMode(undefined, true).label).toBe('Mode unknown')
  })

  it('never says live alone', () => {
    for (const look of [
      describeMode(info({}), false),
      describeMode(info({ mode: 'EXCHANGE' }), false),
      describeMode(info({ mode: 'EXCHANGE', testnet: false }), false),
      describeMode(undefined, true),
    ]) {
      expect(look.label).not.toMatch(/^live$/i)
    }
  })
})
