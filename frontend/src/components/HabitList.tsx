import { Link } from 'react-router'
import type { Habit, OwnTradesTotals } from '../api/ownTradesTypes'
import { HABIT_TITLES, habitText, quietHabitLine, usd } from '../lib/ownTrades'

/**
 * The checked habits (ADR-0160): what cost money first, each with its amount, the numbers behind it
 * and one rule; then, in short, the checks that found nothing.
 */
export function HabitList({ habits, totals }: { habits: Habit[]; totals: OwnTradesTotals }) {
  const costly = habits.filter((h) => h.finding === 'COSTLY')
  const quiet = habits.filter((h) => h.finding !== 'COSTLY')
  return (
    <section aria-labelledby="habits-title" className="surface p-4 sm:p-5">
      <h2 id="habits-title" className="text-base font-semibold text-slate-100">
        What cost you the most
      </h2>
      <p className="mt-1 text-sm text-slate-400">
        {costly.length === 0
          ? 'None of the checked habits stands out as costly.'
          : 'One trade can count under several habits, so do not add these amounts up.'}
      </p>
      <ol className="mt-3 divide-y divide-slate-800">
        {costly.map((habit) => {
          const text = habitText(habit, totals)
          return (
            <li key={habit.key} className="grid gap-1 py-4 sm:grid-cols-[11rem_1fr] sm:gap-5">
              <p>
                <span className="block text-xl font-semibold text-rose-300 tabular-nums">
                  {usd(habit.cost)}
                </span>
                <span className="block text-xs text-slate-400">{text.costLabel}</span>
              </p>
              <div className="min-w-0">
                <h3 className="text-sm font-semibold text-slate-100">{text.title}</h3>
                <p className="mt-1 text-sm text-slate-300">{text.fact}</p>
                <p className="mt-1 text-sm text-sky-200">{text.rule}</p>
              </div>
            </li>
          )
        })}
      </ol>
      {quiet.length > 0 && (
        <>
          <h3 className="mt-2 border-t border-slate-800 pt-4 text-sm font-semibold text-slate-200">
            Also checked
          </h3>
          <ul className="mt-2 space-y-1.5 text-sm">
            {quiet.map((habit) => (
              <li key={habit.key} className="text-slate-400">
                <span className="text-slate-200">{HABIT_TITLES[habit.key]}:</span>{' '}
                {quietHabitLine(habit)}
              </li>
            ))}
          </ul>
        </>
      )}
      <p className="mt-4 border-t border-slate-800 pt-3 text-xs text-slate-400">
        The limits in{' '}
        <Link to="/settings/discipline" className="text-sky-300 hover:underline">
          Settings
        </Link>{' '}
        only hold back the autopilot. They cannot stop trades you place yourself on Delta.
      </p>
    </section>
  )
}
