import { describe, expect, it } from 'vitest'
import type { LeagueLevel, LeagueRow, StrategyLeague } from '../api/workshopTypes'
import { leagueNews, luckLine, shareOfRisk, wholeMoney } from './workshop'

/** A member at a level, with a number of finished trades. */
function row(level: LeagueLevel, trades: number, luckPct: number | null = null): LeagueRow {
  return {
    id: trades,
    card: {
      id: 's1',
      market: 'NIFTY50',
      type: 'SCALP',
      name: 'Stone Hare',
      kind: 'Breakout',
      candle: '5m',
      entry: '',
      exit: '',
    },
    level,
    trading: false,
    joinedAt: '2027-01-01T00:00:00Z',
    leftAt: null,
    result: { trades, won: 0, average: 0, total: 0, worstDip: 0 },
    money: 0,
    luckPct,
    curve: [],
  }
}

/** A league with these members. */
function league(...rows: LeagueRow[]): StrategyLeague {
  return {
    markets: [],
    stake: { currency: 'INR', start: 200_000, perTrade: 10_000 },
    enoughTrades: 30,
    maxLuckPct: 5,
    picks: true,
    rows,
  }
}

describe('strategy tools wording', () => {
  it('writes results with a sign and money in the account currency', () => {
    expect(shareOfRisk(0.0834)).toBe('+8.3%')
    expect(shareOfRisk(-0.03)).toBe('−3.0%')
    expect(shareOfRisk(0)).toBe('0.0%')
    expect(wholeMoney(205_000, 'INR')).toBe('₹2,05,000')
    expect(wholeMoney(10_100, 'USD')).toBe('$10,100')
  })

  it('sums the league up without praising anyone early', () => {
    expect(leagueNews(league())).toContain('Nobody plays yet')
    expect(leagueNews(league(row('STARTING', 4)))).toContain('None has enough trades yet')
    expect(leagueNews(league(row('BEHIND', 40), row('STARTING', 4)))).toContain(
      'None is in profit after enough trades',
    )
    expect(leagueNews(league(row('AHEAD', 30)))).toContain('none has beaten luck yet')
    expect(leagueNews(league(row('PROVEN', 90, 2)))).toContain('Proven so far: Stone Hare')
    expect(leagueNews(league(row('OUT', 30)))).toContain('Nobody plays yet')
  })

  it('says how far a member is from counting, and what luck would do', () => {
    const l = league()
    expect(luckLine(row('STARTING', 12), l)).toContain('18 more trades')
    expect(luckLine(row('BEHIND', 40), l)).toContain('only because it is in use')
    expect(luckLine(row('AHEAD', 40), l)).toContain('too few weeks')
    expect(luckLine(row('AHEAD', 40, 61.4), l)).toContain('61% of the time')
  })
})
