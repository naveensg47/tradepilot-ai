import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { fetchTradingMode, setTradingMode } from '../api/autopilotApi'
import type { TradingMode } from '../api/autopilotTypes'
import { ApiError } from '../api/http'
import { AUTOPILOT_STATUS_KEY } from '../hooks/useAutopilotStatus'
import { SectionHeader } from './SectionHeader'
import { MODE_HINTS, MODE_LABELS } from '../lib/trades'

/** Query key of the trading mode. */
const TRADING_MODE_KEY = ['autopilot', 'mode'] as const

/**
 * "Where trades go" (Phase 2c, ADR-0024): practice only, or real orders on the Delta account chosen
 * in the Delta account card (testnet or real money, ADR-0109).
 * Switching to the testnet asks once more before it takes effect; switching back is one click.
 * When testnet orders are not possible (no key, not a testnet), the choice is disabled and the
 * reason is shown instead.
 */
export function TradingModeCard() {
  const queryClient = useQueryClient()
  const mode = useQuery({ queryKey: TRADING_MODE_KEY, queryFn: fetchTradingMode })
  const [confirming, setConfirming] = useState(false)
  const change = useMutation({
    mutationFn: (next: TradingMode) => setTradingMode(next),
    onSuccess: (info) => {
      setConfirming(false)
      // The answer is the new mode; the status card shows it too, so refresh that.
      queryClient.setQueryData(TRADING_MODE_KEY, info)
      void queryClient.invalidateQueries({ queryKey: AUTOPILOT_STATUS_KEY })
    },
  })
  if (!mode.data) {
    return null
  }
  const current = mode.data.mode
  const choose = (next: TradingMode) => {
    if (next === current) {
      return
    }
    if (next === 'EXCHANGE') {
      setConfirming(true)
    } else {
      change.mutate('PAPER')
    }
  }
  return (
    <section aria-label="Where trades go" className="surface space-y-4 p-5">
      <SectionHeader
        icon="route"
        title="Where trades go"
        subtitle={
          mode.data.testnet ? 'Practice or testnet orders' : 'Practice or real-money orders'
        }
      />
      <div role="radiogroup" aria-label="Where trades go" className="grid gap-2 sm:grid-cols-2">
        {(['PAPER', 'EXCHANGE'] as const).map((m) => {
          const disabled = m === 'EXCHANGE' && !mode.data.exchangeAvailable && current !== m
          const selected = current === m
          return (
            <button
              key={m}
              type="button"
              role="radio"
              aria-checked={selected}
              disabled={disabled || change.isPending}
              onClick={() => choose(m)}
              className={`rounded-lg border p-3 text-left disabled:cursor-not-allowed disabled:opacity-50 ${
                selected
                  ? 'border-sky-500/60 bg-sky-500/10'
                  : 'border-slate-700 hover:border-slate-500'
              }`}
            >
              <span className="block text-sm font-medium text-slate-100">
                {selected ? '● ' : '○ '}
                {MODE_LABELS[m]}
              </span>
              <span className="mt-1 block text-xs text-slate-400">{MODE_HINTS[m]}</span>
            </button>
          )
        })}
      </div>
      {mode.data.blocker && current === 'PAPER' && (
        <p className="text-xs text-amber-200">{mode.data.blocker}</p>
      )}
      {confirming && (
        <div role="alert" className="space-y-2 rounded-lg border border-amber-500/40 p-3 text-sm">
          <p className="text-amber-100">
            {mode.data.testnet
              ? 'From now on, every trade your rules allow is sent to the Delta testnet at once. Test money only; your limits and the kill switch still apply.'
              : 'From now on, every trade your rules allow is sent to your REAL Delta account at once, with real money. Your limits and the kill switch still apply.'}
          </p>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => change.mutate('EXCHANGE')}
              disabled={change.isPending}
              className="rounded-md bg-amber-500/20 px-3 py-1 text-amber-100 hover:bg-amber-500/30"
            >
              {mode.data.testnet ? 'Yes, send testnet orders' : 'Yes, send real-money orders'}
            </button>
            <button
              type="button"
              onClick={() => setConfirming(false)}
              className="rounded-md border border-slate-600 px-3 py-1 text-slate-200"
            >
              Keep practising
            </button>
          </div>
        </div>
      )}
      {change.error && (
        <p role="alert" className="text-sm text-rose-300">
          {change.error instanceof ApiError && change.error.detail
            ? change.error.detail
            : 'Could not change where trades go.'}
        </p>
      )}
    </section>
  )
}
