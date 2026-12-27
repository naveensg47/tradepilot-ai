import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/http'
import { fetchGoLive } from '../api/reportsApi'
import { VENUE_KEY, fetchVenue, switchVenue, type Venue, type VenueInfo } from '../api/venueApi'
import { LIVE_KEY } from '../lib/strategyKeys'
import { VENUE_HINTS, VENUE_LABELS } from '../lib/venue'
import { SectionHeader } from './SectionHeader'

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown): string {
  return error instanceof ApiError && error.detail
    ? error.detail
    : 'Could not switch the Delta account. Try again.'
}

/**
 * "Delta account" (ADR-0109): trade on the Delta testnet (demo money) or on your real Delta
 * account (real money). Switching to the real account opens a confirmation that spells out what
 * changes, shows the go-live check, and asks for the password. Switching back is one click.
 * While a trade is open, or a key is missing, the other choice is disabled and the reason shown.
 */
export function DeltaAccountCard() {
  const queryClient = useQueryClient()
  const venue = useQuery({ queryKey: VENUE_KEY, queryFn: fetchVenue, refetchInterval: 30_000 })
  const [confirming, setConfirming] = useState(false)
  const change = useMutation({
    mutationFn: ({ next, password }: { next: Venue; password?: string }) =>
      switchVenue(next, password),
    onSuccess: (info) => {
      setConfirming(false)
      queryClient.setQueryData(VENUE_KEY, info)
      // The top-bar badge, mode card, wallet and trades all follow the account.
      void queryClient.invalidateQueries({ queryKey: ['autopilot'] })
      void queryClient.invalidateQueries({ queryKey: LIVE_KEY })
    },
  })
  if (!venue.data) {
    return null
  }
  const info = venue.data
  const choose = (next: Venue) => {
    if (next === info.venue) {
      return
    }
    change.reset()
    if (next === 'LIVE') {
      setConfirming(true)
    } else {
      change.mutate({ next })
    }
  }
  return (
    <section
      aria-label="Delta account"
      className={`surface space-y-4 p-5 ${info.venue === 'LIVE' ? 'ring-1 ring-rose-500/50' : ''}`}
    >
      <SectionHeader
        icon="wallet"
        title="Delta account"
        subtitle={info.venue === 'LIVE' ? 'Real money' : 'Demo money on the testnet'}
      />
      <div role="radiogroup" aria-label="Delta account" className="grid gap-2 sm:grid-cols-2">
        {(['TESTNET', 'LIVE'] as const).map((v) => {
          const selected = info.venue === v
          const disabled = !selected && info.blocker !== null
          return (
            <button
              key={v}
              type="button"
              role="radio"
              aria-checked={selected}
              disabled={disabled || change.isPending}
              onClick={() => choose(v)}
              className={`rounded-lg border p-3 text-left disabled:cursor-not-allowed disabled:opacity-50 ${
                selected
                  ? v === 'LIVE'
                    ? 'border-rose-500/60 bg-rose-500/10'
                    : 'border-sky-500/60 bg-sky-500/10'
                  : 'border-slate-700 hover:border-slate-500'
              }`}
            >
              <span className="block text-sm font-medium text-slate-100">
                {selected ? '● ' : '○ '}
                {VENUE_LABELS[v]}
              </span>
              <span className="mt-1 block text-xs text-slate-400">{VENUE_HINTS[v]}</span>
            </button>
          )
        })}
      </div>
      {info.blocker && !confirming && <p className="text-xs text-amber-200">{info.blocker}</p>}
      {!info.liveKey && info.venue === 'TESTNET' && (
        <p className="text-xs text-slate-400">
          To use your real account, first add its API key in{' '}
          <Link to="/settings/exchange" className="text-sky-300 underline">
            Settings › Exchange
          </Link>
          .
        </p>
      )}
      {confirming && (
        <ConfirmReal
          pending={change.isPending}
          onConfirm={(password) => change.mutate({ next: 'LIVE', password })}
          onCancel={() => {
            setConfirming(false)
            change.reset()
          }}
          error={change.error ? errorText(change.error) : null}
        />
      )}
      {!confirming && change.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(change.error)}
        </p>
      )}
      {change.data && <Switched info={change.data} />}
    </section>
  )
}

/** One line after a switch: where trades go now and the new account's balance. */
function Switched({ info }: { info: VenueInfo }) {
  return (
    <p role="status" className="text-sm text-emerald-300">
      ✅ Now trading on: {VENUE_LABELS[info.venue]}.{info.balance && ` Balance: $${info.balance}.`}
    </p>
  )
}

/**
 * The confirmation before real money: what changes, the go-live check, and the password. Nothing
 * is switched until the password is right.
 */
function ConfirmReal({
  pending,
  onConfirm,
  onCancel,
  error,
}: {
  pending: boolean
  onConfirm: (password: string) => void
  onCancel: () => void
  error: string | null
}) {
  const [password, setPassword] = useState('')
  const [understood, setUnderstood] = useState(false)
  const goLive = useQuery({ queryKey: ['reports', 'go-live'], queryFn: fetchGoLive })

  /** Sends the switch with the password. */
  function onSubmit(event: FormEvent) {
    event.preventDefault()
    onConfirm(password)
  }

  const notYet = goLive.data?.checks.filter((c) => c.result === 'NOT_YET') ?? []
  return (
    <form
      onSubmit={onSubmit}
      role="alert"
      className="space-y-3 rounded-lg border border-rose-500/50 bg-rose-950/30 p-3 text-sm"
    >
      <p className="font-semibold text-rose-100">Switch to your real Delta account?</p>
      <ul className="list-disc space-y-1 pl-5 text-rose-100/90">
        <li>With “Real orders” on, every trade the autopilot takes from now on uses real money.</li>
        <li>
          Your limits still apply. Check risk per trade and daily loss in{' '}
          <Link to="/settings/discipline" className="underline">
            Discipline settings
          </Link>{' '}
          first.
        </li>
        <li>
          The kill switch and panic button close every position on this Delta account, including any
          you opened yourself.
        </li>
      </ul>
      {goLive.data &&
        (goLive.data.ready ? (
          <p className="text-emerald-300">✅ Your testnet record passed the go-live check.</p>
        ) : (
          <div className="text-amber-200">
            <p>⚠️ The go-live check has not passed yet:</p>
            <ul className="list-disc pl-5">
              {notYet.map((c) => (
                <li key={c.key}>{c.title}</li>
              ))}
            </ul>
            <p className="text-xs text-amber-200/80">
              You can still switch. Details on the{' '}
              <Link to="/reports" className="underline">
                Reports
              </Link>{' '}
              page.
            </p>
          </div>
        ))}
      <label className="flex items-start gap-2 text-rose-100">
        <input
          type="checkbox"
          checked={understood}
          onChange={(e) => setUnderstood(e.target.checked)}
          className="mt-1"
        />
        I understand the autopilot will trade real money.
      </label>
      <label className="block text-rose-100">
        Your TradePilot password
        <input
          type="password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          autoComplete="current-password"
          className="mt-1 w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2"
          required
        />
      </label>
      {error && <p className="text-rose-300">{error}</p>}
      <div className="flex flex-wrap gap-2">
        <button
          type="submit"
          disabled={pending || !understood || !password}
          className="rounded-md bg-rose-600 px-3 py-1.5 font-medium text-white hover:bg-rose-500 disabled:opacity-50"
        >
          {pending ? 'Checking with Delta…' : 'Use my real account'}
        </button>
        <button
          type="button"
          onClick={onCancel}
          className="rounded-md border border-slate-600 px-3 py-1.5 text-slate-200"
        >
          Stay on testnet
        </button>
      </div>
    </form>
  )
}
