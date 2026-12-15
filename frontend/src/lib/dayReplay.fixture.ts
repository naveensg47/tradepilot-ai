/** A sample day for the day replay tests (ADR-0066). */
import type { DayReplay } from '../api/dayReplayTypes'

/** 14 Dec 2026 00:00 IST. */
export const FROM = Date.parse('2026-12-13T18:30:00Z') / 1000
export const at = (minutes: number) => new Date((FROM + minutes * 60) * 1000).toISOString()

/** A day with three hours of 1m candles, one plan that fired and its trade. */
export function sampleDay(): DayReplay {
  return {
    symbol: 'XAUTUSD',
    date: '2026-12-14',
    zone: 'Asia/Kolkata',
    from: at(0),
    to: at(24 * 60),
    candleSize: '1m',
    candles: Array.from({ length: 180 }, (_, i) => ({
      time: FROM + 60 + i * 60,
      open: 2650,
      high: 2651,
      low: 2649,
      close: 2650,
    })),
    plans: [
      {
        plan: {
          id: 7,
          symbol: 'XAUTUSD',
          direction: 'LONG',
          setupType: 'BREAKOUT',
          conviction: 4,
          trigger: 2650,
          stop: 2642,
          target1: 2658,
          target2: 2666,
          target3: 2675,
          atr: 3,
          reason: 'Buyers held 2648.',
          createdAt: at(70),
          expiresAt: at(300),
          status: 'FIRED',
          closedAt: at(90),
          closedDetail: null,
          reEntry: false,
        },
        whatIf: 'WIN',
        whatIfR: 1.4,
      },
    ],
    trades: [
      {
        id: 3,
        direction: 'LONG',
        status: 'CLOSED',
        plannedEntry: '2650',
        entryPrice: '2650.4',
        stopPrice: '2642',
        exitPrice: '2662',
        pnl: '24',
        exitReason: 'TAKE_PROFIT',
        createdAt: at(90),
        openedAt: at(91),
        closedAt: at(140),
        planId: 7,
      },
    ],
    events: [
      { at: at(70), kind: 'PLAN', price: 2650, text: 'AI plan: Buy…', planId: 7, tradeId: null },
      { at: at(90), kind: 'TRIGGER', price: 2650, text: 'Trigger', planId: 7, tradeId: null },
      { at: at(91), kind: 'ENTRY', price: 2650.4, text: 'Buy entered', planId: 7, tradeId: 3 },
      {
        at: at(120),
        kind: 'TARGET',
        price: 2658,
        text: 'Target 1 (2658) reached at 2658.',
        planId: null,
        tradeId: 3,
      },
      {
        at: at(140),
        kind: 'EXIT',
        price: 2662,
        text: 'Buy took profit at 2662: +$24.00.',
        planId: 7,
        tradeId: 3,
      },
    ],
    note: null,
  }
}
