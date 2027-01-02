import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { fetchPastDay, fetchPractice, startPractice } from '../../api/pastDayApi'
import type { PastDayMarket } from '../../api/pastDayTypes'
import { practiceKey, starsText, streakText, todaysRound } from '../../lib/practice'
import { Board, GameRecord, LoadProblem, PickingDay } from './HiddenDayGame'

/** Speeds that bring a day to about ten minutes with pauses: an index day is short, Delta's is 24 hours. */
const SPEED = { ZERODHA: 60, DELTA: 300 } as const

/**
 * Today's practice round (ADR-0205): the same hidden day until tomorrow, played on the board of
 * "You against the AI". The AI joins only when the user accepts its price there.
 */
export function PracticeGame({
  account,
  markets,
}: {
  account: PastDayMarket['account']
  markets: readonly PastDayMarket[]
}) {
  const round = useQuery({
    // Not under practiceKey: a finished round must not take the board away.
    queryKey: ['past-day', 'practice-round', account],
    queryFn: () => startPractice(account),
    staleTime: Infinity,
    // A tab left open over night must get the new day.
    gcTime: 0,
    retry: false,
  })
  const { market, day, stars } = round.data ?? {}
  const already = stars != null
  const past = useQuery({
    queryKey: ['past-day', market, day],
    queryFn: () => fetchPastDay(market!, day!),
    enabled: market != null && !already,
    staleTime: Infinity,
    retry: false,
  })
  const problem = round.error ?? past.error
  return (
    <div className="space-y-4">
      {problem ? (
        <LoadProblem error={problem} />
      ) : already ? (
        <div className="surface p-4">
          <Stars account={account} />
        </div>
      ) : past.data && day ? (
        <Board
          past={past.data}
          day={day}
          speed={SPEED[account]}
          after={<Stars account={account} />}
        />
      ) : (
        <PickingDay />
      )}
      <GameRecord markets={markets} />
    </div>
  )
}

/** What the round earned, once it is stored. */
function Stars({ account }: { account: PastDayMarket['account'] }) {
  const practice = useQuery({
    queryKey: practiceKey(account),
    queryFn: () => fetchPractice(account),
  })
  const p = practice.data
  const stars = p && todaysRound(p)?.stars
  if (!p || stars == null) return null
  return (
    <section
      aria-label="Practice result"
      className="flex flex-wrap items-center justify-between gap-x-6 gap-y-3"
    >
      <div>
        <p className="text-2xl text-amber-300" role="img" aria-label={`${stars} of 3 stars`}>
          {starsText(stars)}
        </p>
        <p className="text-sm text-slate-300">Done for today. {streakText(p)}</p>
        <p className="mt-1 text-xs text-slate-400">
          One star for finishing, one for a day that made money, one for beating your strategies.
          The last two need a trade.
        </p>
      </div>
      <Link to="?" className="text-sm text-sky-300 hover:underline">
        Play more days
      </Link>
    </section>
  )
}
