import type { IndexState, IndexTrade } from '../api/indexesTypes'

/** Made-up Nifty and Sensex answers for tests. */

/** A Nifty day inside yesterday's range and inside its first 15 minutes, with some fields changed. */
export function indexState(changes: Partial<IndexState> = {}): IndexState {
  return {
    market: 'NIFTY50',
    name: 'Nifty 50',
    open: true,
    nextOpen: null,
    last: 25275,
    at: '2027-01-04T05:00:00Z',
    changePoints: -35,
    changePct: -0.14,
    dayOpen: 25260,
    dayHigh: 25360,
    dayLow: 25210,
    openingHigh: 25320,
    openingLow: 25240,
    previousHigh: 25400,
    previousLow: 25100,
    previousClose: 25310,
    average50: 25800,
    vix: 13.4,
    vixAt: '2027-01-04T05:00:00Z',
    ...changes,
  }
}

/** A running Nifty scalp with one bought call, with some fields changed. */
export function indexTrade(changes: Partial<IndexTrade> = {}): IndexTrade {
  return {
    id: 'P1',
    market: 'NIFTY50',
    type: 'SCALP',
    strategy: 'Breakout scalp',
    reason: 'Price broke the high of the first hour.',
    state: 'OPEN',
    side: 'BUY',
    entryIndex: 25290,
    stopIndex: 25260,
    targetIndex: 25350,
    exitIndex: null,
    legs: [
      {
        side: 'BUY',
        kind: 'CE',
        strike: 25300,
        expiry: '2027-01-05',
        units: 65,
        entry: 90,
        last: 97.5,
        exit: null,
      },
    ],
    lots: 1,
    openedAt: '2027-01-04T04:50:00Z',
    closedAt: null,
    exitReason: null,
    grossRupees: 487.5,
    chargesRupees: 60,
    netRupees: 427.5,
    maxLossRupees: 5850,
    estimated: true,
    ...changes,
  }
}
