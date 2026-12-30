import { prepareEntry } from '../lib/entryPreparation'
import { planEconomics } from '../lib/planEconomics'
import { planPath } from '../lib/planPath'
import { MemoryRouter } from 'react-router'
import { OpportunityQueue } from './OpportunityQueue'
import { observePlan } from '../lib/planObservation'
import { render, screen, fireEvent, within } from '@testing-library/react'
import { expect, it } from 'vitest'
import type { ReadyTrade } from '../api/insightsTypes'
import type { LivePrices } from '../hooks/useLivePrices'
import { PlanWatch, PlanDetails } from './PlanWatch'
import { RangeStrip } from './RangeStrip'

const time = new Date().toISOString()
const trade: ReadyTrade = {
  id: 1,
  symbol: 'XAUTUSD',
  direction: 'SHORT',
  setupType: 'RETEST',
  conviction: 4,
  triggerPrice: '4035',
  stopPrice: '4041',
  target1: '4027',
  target2: '0',
  target3: '0',
  reason: 'Rejection',
  createdAt: time,
  expiresAt: new Date(Date.now() + 600000).toISOString(),
  sourceDecisionId: 3,
  context: {
    triggerSense: 'AT_OR_ABOVE',
    priceAtArming: '4030',
    chaseBoundary: '4032.33333333',
    costPoints: '3',
    targetFloor: '6',
    netTargetPoints: '5',
    netRiskReward: '0.56',
  },
}
function live(markPrice: string | null = '4033', timestamp = time): LivePrices {
  return {
    book: {
      XAUTUSD: {
        ticker: {
          symbol: 'XAUTUSD',
          markPrice,
          lastPrice: '4036',
          bestBid: null,
          bestAsk: null,
          volume24h: null,
          timestamp,
          stale: false,
        },
        direction: 'flat',
        changeCount: 1,
        delayMs: 1,
      },
    },
    connection: 'open',
    status: { state: 'CONNECTED', since: time, lastTickAt: time, symbols: ['XAUTUSD'] },
    loadError: null,
  }
}
it('tracks a short retest from below using mark before last', () => {
  render(
    <>
      <PlanWatch trade={trade} live={live()} />
      <PlanDetails trade={trade} />
    </>,
  )
  expect(screen.getByText(/Trigger ≥/, { selector: 'strong' })).toBeInTheDocument()
  expect(screen.getByText(/2 pts away · Mark/)).toBeInTheDocument()
  expect(screen.getByText(/Net to TP1 5 pts/)).toBeInTheDocument()
})
it('separates price observations from execution', () => {
  const view = render(<PlanWatch trade={trade} live={live(null)} />)
  expect(screen.getByText(/Level reached/)).toBeInTheDocument()
  view.rerender(<PlanWatch trade={trade} live={live('4042')} />)
  expect(screen.getByText(/Stop reached/)).toBeInTheDocument()
})
it('suppresses distances on old or disconnected quotes and expired plans', () => {
  const view = render(<PlanWatch trade={trade} live={live('4033', new Date(0).toISOString())} />)
  expect(screen.getByText(/Quote stale/)).toBeInTheDocument()
  view.rerender(<PlanWatch trade={trade} live={{ ...live(), connection: 'error' }} />)
  expect(screen.getByText(/Live quote unavailable/)).toBeInTheDocument()
  view.rerender(
    <PlanWatch trade={{ ...trade, expiresAt: new Date(0).toISOString() }} live={live()} />,
  )
  expect(screen.getByText(/Expired/)).toBeInTheDocument()
  expect(screen.queryByText(/pts away/)).toBeNull()
})
it('labels incomplete and historical range snapshots', () => {
  const view = render(<RangeStrip range={null} />)
  expect(screen.getByText(/comparison unavailable/)).toBeInTheDocument()
  view.rerender(
    <RangeStrip
      range={{
        closedAt: new Date(0).toISOString(),
        close: '11',
        high: '12',
        low: '10',
        state: 'FAILED_BREAK_LOW',
        rangeMultiple: '2.00',
      }}
    />,
  )
  expect(screen.getByText('Low rejected')).toBeInTheDocument()
  expect(screen.getByText(/Latest close unconfirmed/)).toBeInTheDocument()
})

it('checks extension only after a fresh breakout and keeps the exact boundary inclusive', () => {
  const short: ReadyTrade = {
    ...trade,
    context: { ...trade.context!, triggerSense: 'AT_OR_BELOW', priceAtArming: '4040' },
    shadowWindow: { limit: 'FIRST_TARGET', firstMinimum: '6', headroom: '2', boundary: '4033' },
  }
  const view = render(<PlanWatch trade={short} live={live('4033')} />)
  expect(screen.getByText(/2 pts beyond trigger/)).toBeInTheDocument()
  expect(screen.queryByText(/beyond fixed-target/)).toBeNull()
  view.rerender(<PlanWatch trade={short} live={live('4032.99')} />)
  expect(screen.getByText(/beyond fixed-target/)).toBeInTheDocument()
  view.rerender(
    <PlanWatch
      trade={short}
      live={live('4032.99', new Date(Date.parse(time) - 1).toISOString())}
    />,
  )
  expect(screen.getByText(/Awaiting first quote/)).toBeInTheDocument()
  expect(screen.queryByText(/beyond fixed-target/)).toBeNull()
})
it('distinguishes a long at zero headroom from unavailable context', () => {
  const long: ReadyTrade = {
    ...trade,
    direction: 'LONG',
    stopPrice: '4025',
    target1: '4041',
    shadowWindow: { limit: 'FIRST_TARGET', firstMinimum: '6', headroom: '0', boundary: '4035' },
  }
  const view = render(<PlanWatch trade={long} live={live('4036')} />)
  expect(screen.getByText('No extension')).toBeInTheDocument()
  expect(screen.getByText(/beyond fixed-target/)).toBeInTheDocument()
  view.rerender(
    <PlanWatch
      trade={{
        ...long,
        shadowWindow: { limit: 'UNKNOWN_COST', firstMinimum: null, headroom: null, boundary: null },
      }}
      live={live('4036')}
    />,
  )
  expect(screen.getByText(/missing cost estimate/)).toBeInTheDocument()
  expect(screen.queryByText(/beyond fixed-target/)).toBeNull()
})

it('ranks relative distance rather than point size and leaves stale and expired plans unranked', () => {
  const prices = live()
  const gold = prices.book.XAUTUSD
  prices.book = {
    ...prices.book,
    BTCUSD: { ...gold, ticker: { ...gold.ticker!, symbol: 'BTCUSD', markPrice: '99990' } },
  }
  const btc: ReadyTrade = {
    ...trade,
    id: 2,
    symbol: 'BTCUSD',
    reason: 'BTC candidate',
    triggerPrice: '100000',
    stopPrice: '100100',
    context: { ...trade.context!, priceAtArming: '99900' },
    expiresAt: new Date(Date.now() + 900000).toISOString(),
  }
  const expired = { ...trade, id: 3, reason: 'Old plan', expiresAt: new Date(0).toISOString() }
  const plans = [expired, trade, btc]
  const queue = () => (
    <MemoryRouter>
      <OpportunityQueue plans={plans} live={prices} instruments={{}} updatedAt={Date.now()} />
    </MemoryRouter>
  )
  const view = render(queue())
  const first = () =>
    within(screen.getByRole('list', { name: 'Waiting plans' })).getAllByRole('listitem')[0]
  const sort = (value: string) =>
    fireEvent.change(screen.getByLabelText('Sort waiting plans'), { target: { value } })
  expect(first()).toHaveTextContent('Old plan')
  sort('nearest')
  expect(first()).toHaveTextContent('BTC candidate')
  expect(within(first()).getByRole('meter')).toHaveAttribute('aria-valuenow', '90')
  sort('expiry')
  expect(first()).toHaveTextContent('Rejection')
  prices.book.BTCUSD.ticker!.stale = true
  view.rerender(queue())
  sort('nearest')
  expect(first()).toHaveTextContent('Rejection')
  expect(screen.getAllByRole('meter')).toHaveLength(1)
  expect(plans[0]).toBe(expired)
})
it('does not rank crossed levels, missing geometry or expired snapshots', () => {
  const now = Date.now()
  expect(observePlan(trade, live('4035'), now).distancePct).toBeUndefined()
  expect(observePlan({ ...trade, triggerPrice: 'bad' }, live(), now).distancePct).toBeUndefined()
  expect(observePlan({ ...trade, createdAt: 'bad' }, live(), now).distancePct).toBeUndefined()
  expect(observePlan(trade, live('4031'), now).progress).toBeCloseTo(20)
  render(
    <MemoryRouter>
      <OpportunityQueue plans={[trade]} live={live()} instruments={{}} updatedAt={now - 61000} />
    </MemoryRouter>,
  )
  expect(screen.getByText('Waiting plans out of date')).toBeInTheDocument()
  expect(screen.queryByRole('meter')).toBeNull()
})

it('compares levels and keeps reached warnings visible before inspecting a plan', () => {
  const queue = (price: string) => (
    <MemoryRouter>
      <OpportunityQueue
        plans={[trade]}
        live={live(price)}
        instruments={{}}
        updatedAt={Date.now()}
      />
    </MemoryRouter>
  )
  const view = render(queue('4033'))
  fireEvent.click(screen.getByRole('button', { name: 'Compare levels' }))
  expect(screen.getByText('0.050%')).toBeInTheDocument()
  expect(screen.queryByText('Rejection')).toBeNull()
  view.rerender(queue('4036'))
  expect(screen.queryByText('0.050%')).toBeNull()
  expect(screen.getByText(/Level reached/)).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: /Inspect XAUTUSD/ }))
  expect(screen.getByText('Rejection')).toBeInTheDocument()
})

it('withholds expired levels during comparison', () => {
  render(
    <MemoryRouter>
      <OpportunityQueue
        plans={[{ ...trade, expiresAt: new Date(0).toISOString() }]}
        live={live()}
        instruments={{}}
        updatedAt={Date.now()}
      />
    </MemoryRouter>,
  )
  fireEvent.click(screen.getByText('Compare levels'))
  expect(screen.getByText(/Expired/)).toBeInTheDocument()
  expect(screen.queryByText('TP1')).toBeNull()
})

it('reassesses only complete post-arm bars and never guesses intrabar sequence', () => {
  const plan = {
    ...trade,
    createdAt: new Date(1).toISOString(),
    expiresAt: new Date(2000000).toISOString(),
  }
  const b = { time: 300, open: 4030, high: 4032, low: 4029, close: 4031, volume: 1 }
  const c = { ...b, time: 600, high: 4034, close: 4033 }
  const read = (high: number) =>
    planPath(
      plan,
      [{ ...b, time: 0, high: 4050 }, b, { ...c, high }, { ...b, time: 900, high: 4050 }],
      900000,
    )
  expect(read(4034)).toMatch(/Approaching/)
  expect(read(4036)).toMatch(/faded/)
  expect(read(4042)).toMatch(/unknown/)
  expect(planPath(plan, [c], 900000)).toMatch(/Incomplete/)
  expect(planPath(plan, [b, c], 2000000)).toMatch(/Expired/)
})

it('measures stressed room symmetrically and withholds bad inputs', () => {
  const quote = { message: 'watch', distancePct: 0.1 }
  const short = planEconomics(trade, quote)
  expect(short?.stressed).toBeCloseTo(3.5 / 10.5)
  expect(short?.margin).toBe(-3.5)
  expect(
    planEconomics({ ...trade, direction: 'LONG', stopPrice: '4029', target1: '4043' }, quote),
  ).toEqual(short)
  expect(
    planEconomics({ ...trade, context: { ...trade.context!, costPoints: null } }, quote),
  ).toBeNull()
  expect(planEconomics(trade, { ...quote, expired: true })).toBeNull()
  expect(planEconomics(trade, { ...quote, warning: true })).toBeNull()
})

it('keeps original order by default and ranks fresh plans by stressed R on request', () => {
  const second = { ...trade, id: 2, reason: 'More room', target1: '4010' }
  const queue = (q: LivePrices) => (
    <MemoryRouter>
      <OpportunityQueue plans={[trade, second]} live={q} instruments={{}} updatedAt={Date.now()} />
    </MemoryRouter>
  )
  const view = render(queue(live()))
  const first = () =>
    within(screen.getByRole('list', { name: 'Waiting plans' })).getAllByRole('listitem')[0]
  expect(first()).toHaveTextContent('Rejection')
  fireEvent.change(screen.getByLabelText('Sort waiting plans'), { target: { value: 'economics' } })
  expect(first()).toHaveTextContent('More room')
  expect(first()).toHaveTextContent('Stressed 1.95 R')
  view.rerender(queue(live('4036')))
  expect(first()).toHaveTextContent('Unranked')
  expect(screen.queryByText(/Stressed 1.95 R/)).toBeNull()
})

it('keeps decimal floor equality and distinguishes zero stressed room', () => {
  const plan = {
    ...trade,
    triggerPrice: '100.3',
    target1: '100.0',
    stopPrice: '101',
    context: { ...trade.context!, targetFloor: '0.3', costPoints: '0.2' },
  }
  const observation = { message: 'watch', distancePct: 1 }
  expect(planEconomics(plan, observation)).toMatchObject({ belowFloor: false, stressed: 0 })
  expect(planEconomics({ ...plan, target1: '100.01' }, observation)?.belowFloor).toBe(true)
})

it('prepares a short retest without confusing approach and execution direction', () => {
  const prices = live()
  const quote = prices.book.XAUTUSD.ticker
  const now = Date.parse(time)
  Object.assign(quote, { bestBid: '4032', bestAsk: '4033' })
  const armed = {
    ...trade,
    createdAt: new Date(now - 120000).toISOString(),
    expiresAt: new Date(now + 600000).toISOString(),
  }
  const p = prepareEntry(armed, prices, now)
  expect(p?.observed).toBeCloseTo(1.5)
  expect(p?.pace).toBeCloseTo(0.2)
  expect(p?.score).toBeCloseTo(2.5 / 11.5)
  render(
    <MemoryRouter>
      <OpportunityQueue plans={[armed]} live={prices} instruments={{}} updatedAt={Date.now()} />
    </MemoryRouter>,
  )
  fireEvent.change(screen.getByLabelText('Sort waiting plans'), { target: { value: 'prepare' } })
  expect(screen.getByText(/Stress scenario · 0.22 R/)).toBeVisible()
  expect(prepareEntry(armed, prices, now + 16000)).toBeNull()
  Object.assign(quote, { bestAsk: '4035' })
  expect(prepareEntry(armed, prices, now)?.reason).toBe('Beyond chase limit')
  Object.assign(quote, { bestAsk: '4031' })
  expect(prepareEntry(armed, prices, now)?.score).toBeNull()
})
it('uses the configured BTC floor and cost rather than a fixed target', () => {
  const prices = live('99990')
  prices.book = {
    BTCUSD: {
      ...prices.book.XAUTUSD,
      ticker: {
        ...prices.book.XAUTUSD.ticker,
        symbol: 'BTCUSD',
        bestAsk: '99995',
        bestBid: '99985',
      },
    },
  }
  const plan = {
    ...trade,
    symbol: 'BTCUSD',
    direction: 'LONG' as const,
    triggerPrice: '100000',
    target1: '100205',
    stopPrice: '99900',
    context: {
      ...trade.context!,
      chaseBoundary: '100060',
      priceAtArming: '99950',
      targetFloor: '200',
      costPoints: '20',
    },
  }
  expect(prepareEntry(plan, prices, Date.parse(time))?.reason).toBe('Below target floor')
  plan.context.targetFloor = '195'
  expect(prepareEntry(plan, prices, Date.parse(time))?.score).toBeCloseTo(165 / 140)
  plan.context.costPoints = '130'
  expect(prepareEntry(plan, prices, Date.parse(time))?.reason).toBe('Costs consume reward')
})

it('does not warn about target 1 when the plan started beyond it', () => {
  const plan = {
    ...trade,
    direction: 'SHORT' as const,
    triggerPrice: '4050',
    stopPrice: '4060',
    target1: '4040',
    context: { ...trade.context!, triggerSense: 'AT_OR_ABOVE' as const, priceAtArming: '4030' },
    createdAt: new Date(1).toISOString(),
    expiresAt: new Date(2000000).toISOString(),
  }
  const b = { time: 300, open: 4030, high: 4032, low: 4029, close: 4031, volume: 1 }
  const below = [b, { ...b, time: 600, close: 4032 }]
  expect(planPath(plan, below, 900000)).toBe('Approaching trigger')
  // Once the trigger was hit, target 1 counts again.
  const hit = [
    { ...b, low: 4045, open: 4046, high: 4051, close: 4048 },
    { ...b, time: 600 },
  ]
  expect(planPath(plan, hit, 900000)).toMatch(/Target 1 touched after trigger bar/)
  // A plan that started short of target 1 still warns.
  const short = { ...plan, context: { ...plan.context, priceAtArming: '4045' } }
  expect(planPath(short, below, 900000)).toMatch(/Target 1 touched before trigger/)
})
