import type { NewsMove } from '../api/newsMoveTypes'
import type { RangeTrial } from '../api/rangeTrialTypes'
import type { AdoptedStrategy, StrategyLive } from '../api/researchTypes'
import { groupInUse } from './research'

const DAY_MS = 86_400_000
/** Dates are days in India, like the date filters. */
const DAY_ZONE = 'Asia/Kolkata'

/**
 * A test whose rules and dates were fixed before it began. Its result is worked out once, at the
 * end, so this holds dates only and must never get a result.
 */
export interface DatedTest {
  id: string
  name: string
  /** What the test will answer. */
  question: string
  /** What it looks at. */
  uses: string
  /** First moment that counts. */
  from: string
  /** First moment that no longer counts. */
  until: string
  /** The answer may be worked out from this moment. */
  answerFrom: string
}

/**
 * The dated tests. The dates are copies of the ones in the named tool and its ADR, which decide;
 * runningTests.test.ts fails when they differ. Remove a test here once its answer has been read.
 */
export const DATED_TESTS: readonly DatedTest[] = [
  {
    // A6, tools/decision-study/entry-evidence.md (ADR-0176)
    id: 'A6',
    name: 'Entry test',
    question: 'Would skipping costly or sudden trades have earned more?',
    uses: 'your testnet trades',
    from: '2026-12-31T00:00:00+05:30',
    until: '2027-03-01T00:00:00+05:30',
    answerFrom: '2027-03-08T00:00:00+05:30',
  },
  {
    // B2, tools/decision-study/countertrend.py (ADR-0178)
    id: 'B2',
    name: 'False break test',
    question: 'Does it pay to trade against a break that fails?',
    uses: 'market prices only',
    from: '2027-01-04T00:00:00Z',
    until: '2027-05-03T00:00:00Z',
    answerFrom: '2027-05-04T00:00:00Z',
  },
  {
    // B5, tools/decision-study/opportunity_rank.py (ADR-0178)
    id: 'B5',
    name: 'Strong move test',
    question: 'Does it pay to follow the trend only when price moves cleanly?',
    uses: 'market prices only',
    from: '2027-01-04T00:00:00Z',
    until: '2027-05-03T00:00:00Z',
    answerFrom: '2027-05-04T00:00:00Z',
  },
  {
    // F6, tools/decision-study/retention.py (ADR-0182)
    id: 'F6',
    name: 'Exit test',
    question: 'Would leaving early, before the first target, lose less?',
    uses: 'your testnet trades',
    from: '2027-01-04T00:00:00Z',
    until: '2027-05-03T00:00:00Z',
    answerFrom: '2027-05-10T00:00:00Z',
  },
  {
    // K, tools/strategy-evidence/forward.py (ADR-0189)
    id: 'K',
    name: 'Trade size test',
    question: 'Should each strategy get its own size, based on its results?',
    uses: 'your testnet trades',
    from: '2027-01-01T00:00:00Z',
    until: '2027-07-01T00:00:00Z',
    answerFrom: '2027-07-08T00:00:00Z',
  },
]

/** One line of the card. */
export interface TestLine {
  id: string
  name: string
  /** What it answers, in one sentence. */
  about: string
  /** How far it is, for example "Day 3 of 119". */
  progress: string
  /** When the answer comes. */
  answer: string
  /** Something can be decided or read now. */
  due: boolean
  /** The page with the full detail, when there is one. */
  to?: string
}

/** A day in India, for example "10 May"; with the year when it is another one. */
function dayName(iso: string, now: number): string {
  const year = (value: number) =>
    new Intl.DateTimeFormat('en-GB', { timeZone: DAY_ZONE, year: 'numeric' }).format(value)
  const at = Date.parse(iso)
  return new Intl.DateTimeFormat('en-GB', {
    timeZone: DAY_ZONE,
    day: 'numeric',
    month: 'short',
    year: year(at) === year(now) ? undefined : 'numeric',
  }).format(at)
}

/**
 * Where a dated test is: not started, collecting, waiting for its answer date, or ready to read.
 *
 * @param test the test
 * @param now the time now
 */
export function datedLine(test: DatedTest, now: number): TestLine {
  const from = Date.parse(test.from)
  const until = Date.parse(test.until)
  const due = now >= Date.parse(test.answerFrom)
  const days = Math.round((until - from) / DAY_MS)
  const progress =
    now < from
      ? `Starts ${dayName(test.from, now)}`
      : now < until
        ? `Day ${Math.floor((now - from) / DAY_MS) + 1} of ${days}`
        : `All ${days} days done`
  return {
    id: test.id,
    name: test.name,
    about: `${test.question} Uses ${test.uses}.`,
    progress,
    answer: due ? 'Answer can be read now' : `Answer from ${dayName(test.answerFrom, now)}`,
    due,
  }
}

/** All dated tests, the one that answers first on top. */
export function datedLines(now: number): TestLine[] {
  return DATED_TESTS.toSorted((a, b) => Date.parse(a.answerFrom) - Date.parse(b.answerFrom)).map(
    (t) => datedLine(t, now),
  )
}

/**
 * A trial that is judged after a number of trades. Null when it is switched off.
 *
 * @param trial its switch and counts
 * @param line how to name it and where its page is
 */
function countedLine(
  trial: Pick<RangeTrial, 'enabled' | 'closed' | 'reviewAfter'> | undefined,
  line: Pick<TestLine, 'id' | 'name' | 'about' | 'to'>,
): TestLine | null {
  if (!trial?.enabled) return null
  const due = trial.closed >= trial.reviewAfter
  return {
    ...line,
    progress: due
      ? `${trial.closed} trades closed`
      : `${trial.closed} of ${trial.reviewAfter} trades closed`,
    answer: due ? 'Time to decide' : `Decide after ${trial.reviewAfter} trades`,
    due,
  }
}

/** The app's own trials as far as they are loaded. */
export interface AppTrials {
  range: RangeTrial | undefined
  news: NewsMove | undefined
  live: StrategyLive[] | undefined
  adopted: AdoptedStrategy[] | undefined
}

/**
 * The app's own trials that are on: new strategies still practising, the sideways trial and the
 * news trades. Counts and dates only; how each is doing is on its own page.
 *
 * @param trials what is loaded so far
 * @param now the time now
 */
export function appTrialLines({ range, news, live, adopted }: AppTrials, now: number): TestLine[] {
  const practising = groupInUse(adopted ?? []).flatMap((item): TestLine[] => {
    // A playbook has one row per part; they are on trial together.
    const parts = [item.single, item.trending, item.ranging].map((p) => p?.id)
    const trial = live?.find((l) => l.trial && parts.includes(l.adoptedStrategyId))?.trial
    if (!trial) return []
    return [
      {
        id: item.key,
        name: item.name,
        about: 'New strategy, practises before it places orders.',
        progress: trial.extended ? 'Longer than planned' : `Day ${trial.day} of ${trial.days}`,
        answer: trial.extended
          ? 'Starts once practice goes better'
          : `May start ${dayName(trial.endsAt, now)}`,
        due: false,
        to: '/strategies',
      },
    ]
  })
  const counted = [
    countedLine(range, {
      id: 'range',
      name: 'Sideways trial',
      about: 'Does trading back into a 4-day range make money?',
      to: '/positions',
    }),
    countedLine(news, {
      id: 'news',
      name: 'News trades',
      about: 'Does following gold’s first move after big news make money?',
      to: '/autopilot/news',
    }),
  ]
  return [...practising, ...counted.filter((l) => l !== null)]
}
