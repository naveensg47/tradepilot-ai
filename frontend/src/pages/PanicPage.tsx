import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect } from 'react'
import { Link } from 'react-router'
import { fetchExchangeAccount, pressKillSwitch } from '../api/autopilotApi'
import type { ExchangeAccount, KillSummary } from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import { KillResult } from '../components/KillSwitchButton'
import { useAutopilotStatus } from '../hooks/useAutopilotStatus'
import { useHoldToConfirm } from '../hooks/useHoldToConfirm'
import { useSharedLivePrices } from '../hooks/useSharedLivePrices'
import { STATE_LABELS, TONE_CLASS, stateTone } from '../lib/discipline'
import { instrumentName } from '../lib/instruments'
import { formatSignedUsd, moneyTone } from '../lib/money'
import {
  PANIC_HOLD_MS,
  afterPanic,
  exposureOf,
  formatPoints,
  networkLabel,
  panicQuestion,
  pointsInFavour,
} from '../lib/panic'

/** Query key of the live Delta account (shared with the Trades page). */
const EXCHANGE_KEY = ['autopilot', 'exchange'] as const

/**
 * The phone Panic page (ADR-0020, ADR-0051): the only page designed phone-first. What is open
 * comes first, so the decision is an informed one; then one big round button that must be held
 * for 2 seconds, so a pocket tap does nothing. It calls the same kill switch as the top-bar
 * button and shows exactly what was closed and cancelled. It can be added to the phone's home
 * screen, where it opens straight on this page.
 */
export function PanicPage() {
  useInstallableAsPanicApp()
  const queryClient = useQueryClient()
  const status = useAutopilotStatus()
  const account = useQuery({
    queryKey: EXCHANGE_KEY,
    queryFn: fetchExchangeAccount,
    refetchInterval: 10_000,
  })
  const kill = useMutation({
    mutationFn: pressKillSwitch,
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['autopilot'] }),
  })
  const hold = useHoldToConfirm(PANIC_HOLD_MS, () => kill.mutate(), kill.isPending)

  const exposure = exposureOf(account.data, account.isError)
  const state = status.data?.state

  return (
    <main className="mx-auto flex min-h-screen max-w-md flex-col gap-5 px-4 pt-5 pb-8">
      <header className="flex items-center justify-between">
        <Link to="/" className="text-sm text-slate-400 hover:text-slate-200">
          ← TradePilot
        </Link>
        <h1 className="text-base font-semibold">Panic button</h1>
        <span className="w-20" />
      </header>

      <div
        className={`rounded-full border px-4 py-2 text-center text-sm font-semibold ${
          state ? TONE_CLASS[stateTone(state)] : 'border-slate-700 text-slate-400'
        }`}
      >
        {networkLabel(account.data)} · {state ? `Autopilot: ${STATE_LABELS[state]}` : 'Checking…'}
      </div>

      <Exposure
        account={account.data}
        exposure={exposure}
        loading={account.isLoading}
        pnlToday={status.data?.meters.pnlToday ?? null}
      />

      {kill.data ? (
        <section className="space-y-4 rounded-xl border border-rose-500/40 bg-slate-900 p-4">
          <KillResult summary={kill.data} />
          <Confirmation summary={kill.data} account={account.data} failed={account.isError} />
          <Link
            to="/autopilot"
            className="block rounded-md border border-slate-700 px-3 py-2 text-center text-sm hover:border-slate-500"
          >
            Open the Autopilot page
          </Link>
        </section>
      ) : (
        <section className="flex flex-col items-center gap-4 pt-2">
          <p className="text-center text-base text-slate-200">
            {exposure.known
              ? panicQuestion(exposure.positions, exposure.orders)
              : 'Pause autopilot? Only the designated owner can request exchange closures. Exposure is unknown.'}
          </p>
          <button
            type="button"
            aria-label={`Panic: hold for ${PANIC_HOLD_MS / 1000} seconds to close everything`}
            aria-busy={kill.isPending}
            disabled={kill.isPending}
            {...hold.handlers}
            className="relative grid h-60 w-60 touch-none place-items-center rounded-full bg-rose-600 text-white shadow-[0_0_40px_rgba(225,29,72,0.35)] select-none active:bg-rose-700 disabled:opacity-70"
          >
            <HoldRing progress={hold.progress} />
            <span className="flex flex-col items-center">
              <span className="text-4xl font-black tracking-wide">
                {kill.isPending ? 'CLOSING…' : 'PANIC'}
              </span>
              <span className="mt-1 text-sm text-rose-100">pause · request closure</span>
            </span>
          </button>
          <p className="text-center text-sm text-slate-400">
            {hold.holding
              ? 'Keep holding…'
              : `Hold for ${PANIC_HOLD_MS / 1000} seconds. Letting go early does nothing.`}
          </p>
          {kill.error && (
            <p role="alert" className="text-center text-sm text-rose-300">
              Could not reach the app
              {kill.error instanceof ApiError && kill.error.detail
                ? `: ${kill.error.detail}`
                : '.'}{' '}
              Try again, or close the trades in the Delta app.
            </p>
          )}
          <p className="text-center text-xs text-slate-500">
            Trading stays off until you ask to resume; it then restarts at midnight. In Telegram,
            /panic does the same.
          </p>
        </section>
      )}
    </main>
  )
}

/**
 * After the press: whether a fresh Delta read confirms nothing is open (U13). A failed read says
 * "unknown", never "confirmed".
 */
function Confirmation({
  summary,
  account,
  failed,
}: {
  summary: KillSummary
  account: ExchangeAccount | undefined
  failed: boolean
}) {
  const after = afterPanic(summary, account, failed)
  const tone =
    after.state === 'FLAT'
      ? 'border-emerald-500/40 text-emerald-200'
      : after.state === 'CHECKING'
        ? 'border-slate-700 text-slate-300'
        : 'border-amber-500/40 text-amber-200'
  return (
    <p
      role={after.state === 'FLAT' || after.state === 'CHECKING' ? 'status' : 'alert'}
      className={`rounded-md border px-3 py-2 text-sm ${tone}`}
    >
      {after.text}
    </p>
  )
}

/**
 * What is open on Delta right now: trades with live points, waiting orders, today's result. When
 * Delta cannot be read the counts say "Unknown", never 0 (U13).
 */
function Exposure({
  account,
  exposure,
  loading,
  pnlToday,
}: {
  account: ExchangeAccount | undefined
  exposure: ReturnType<typeof exposureOf>
  loading: boolean
  pnlToday: number | null
}) {
  const { book } = useSharedLivePrices()
  if (loading) {
    return <p className="text-center text-sm text-slate-400">Reading Delta…</p>
  }
  const positions = exposure.known ? (account?.positions ?? []) : []
  return (
    <section aria-label="What is open" className="rounded-xl border border-slate-800 bg-slate-900">
      {!exposure.known && (
        <p role="alert" className="border-b border-slate-800 px-4 py-3 text-sm text-amber-200">
          {exposure.reason} What is open is unknown: check the Delta app.
        </p>
      )}
      <dl className="divide-y divide-slate-800 text-base">
        <Row
          label="Open trades"
          value={exposure.known ? String(exposure.positions) : 'Unknown'}
          valueClass={exposure.known ? undefined : 'text-amber-200'}
        />
        <Row
          label="Waiting orders"
          value={exposure.known ? String(exposure.orders) : 'Unknown'}
          valueClass={exposure.known ? undefined : 'text-amber-200'}
        />
        <Row
          label="Today so far"
          value={formatSignedUsd(pnlToday)}
          valueClass={moneyTone(pnlToday)}
        />
      </dl>
      {positions.length > 0 && (
        <ul className="space-y-2 border-t border-slate-800 px-4 py-3 text-sm">
          {positions.map((p) => {
            const points = pointsInFavour(p, book[p.symbol]?.ticker.lastPrice ?? null)
            return (
              <li key={`${p.symbol}-${p.side}`} className="flex justify-between gap-3">
                <span className="text-slate-300">
                  {instrumentName(p.symbol) ?? p.symbol} {p.side === 'LONG' ? 'buy' : 'sell'} ·{' '}
                  {p.contracts} from {p.entryPrice ?? '–'}
                </span>
                <span className={`font-semibold whitespace-nowrap ${moneyTone(points)}`}>
                  {formatPoints(points)}
                </span>
              </li>
            )
          })}
        </ul>
      )}
    </section>
  )
}

/** One label and value line. */
function Row({ label, value, valueClass }: { label: string; value: string; valueClass?: string }) {
  return (
    <div className="flex items-center justify-between px-4 py-3">
      <dt className="text-slate-400">{label}</dt>
      <dd className={`font-semibold ${valueClass ?? 'text-slate-100'}`}>{value}</dd>
    </div>
  )
}

/** The white ring that fills while the button is held. */
function HoldRing({ progress }: { progress: number }) {
  const radius = 112
  const length = 2 * Math.PI * radius
  return (
    <svg
      aria-hidden
      viewBox="0 0 240 240"
      className="pointer-events-none absolute inset-0 -rotate-90"
    >
      <circle
        cx="120"
        cy="120"
        r={radius}
        fill="none"
        stroke="white"
        strokeOpacity={progress > 0 ? 0.95 : 0}
        strokeWidth={8}
        strokeLinecap="round"
        strokeDasharray={length}
        strokeDashoffset={length * (1 - progress)}
      />
    </svg>
  )
}

/**
 * While this page is open, point the browser at the Panic web app manifest, so "Add to Home
 * Screen" installs an icon that opens straight on /panic. Removed again when leaving the page,
 * so the rest of the app is unaffected.
 */
function useInstallableAsPanicApp() {
  useEffect(() => {
    const added = [
      head('link', { rel: 'manifest', href: '/panic.webmanifest' }),
      head('link', { rel: 'apple-touch-icon', href: '/panic-icon-192.png' }),
      head('meta', { name: 'apple-mobile-web-app-capable', content: 'yes' }),
      head('meta', { name: 'apple-mobile-web-app-title', content: 'Panic' }),
      head('meta', { name: 'theme-color', content: '#020617' }),
    ]
    return () => added.forEach((el) => el.remove())
  }, [])
}

/** Adds one element to the document head. */
function head(tag: 'link' | 'meta', attributes: Record<string, string>): HTMLElement {
  const el = document.createElement(tag)
  Object.entries(attributes).forEach(([k, v]) => el.setAttribute(k, v))
  document.head.appendChild(el)
  return el
}
