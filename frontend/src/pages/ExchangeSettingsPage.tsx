import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import {
  fetchExchangeKey,
  removeExchangeKey,
  saveExchangeKey,
  type ExchangeKeyStatus,
  type KeySource,
} from '../api/exchangeKeyApi'
import { ApiError } from '../api/http'
import type { Venue } from '../api/venueApi'
import { SettingsTabs } from '../components/SettingsTabs'

/** Query key of one Delta account's key state. */
function keyQuery(venue: Venue) {
  return ['exchange-key', venue] as const
}

/** Heading and help line per Delta account (ADR-0109). */
const VENUE_COPY: Readonly<Record<Venue, { title: string; help: string }>> = {
  TESTNET: {
    title: 'Delta testnet key (demo money)',
    help: 'Create it at demo.delta.exchange. Used while the Delta account on the Autopilot page is the testnet.',
  },
  LIVE: {
    title: 'Real Delta account key (real money)',
    help: 'Create it at india.delta.exchange › API Keys. Used only after you switch to your real account on the Autopilot page.',
  },
}

/** Shared input look. */
const INPUT = 'mt-1 w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2 font-mono'

/** One line on where the key in use comes from. */
const SOURCE_TEXT: Record<KeySource, string> = {
  SETTINGS: 'The key saved here is used.',
  ENV: 'The key from the server’s .env file is used. A key saved here replaces it.',
  NONE: 'No key yet: the autopilot cannot place trades on this account.',
}

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown): string {
  return error instanceof ApiError && error.detail
    ? error.detail
    : 'Something went wrong. Try again.'
}

/**
 * Settings › Exchange (/settings/exchange, ADR-0057, ADR-0109): save the Delta API key and secret
 * for the testnet and for the real account. They are stored encrypted, checked with Delta on their
 * own account straight away, and used without a restart. Only the last four characters of a key
 * are ever shown again. Which account trades is chosen on the Autopilot page.
 */
export function ExchangeSettingsPage() {
  return (
    <div className="settings-layout">
      <h1 className="text-2xl font-bold">Settings · Exchange</h1>
      <SettingsTabs />
      <VenueKey venue="TESTNET" />
      <VenueKey venue="LIVE" />
    </div>
  )
}

/** Loads and shows one Delta account's key card. */
function VenueKey({ venue }: { venue: Venue }) {
  const state = useQuery({ queryKey: keyQuery(venue), queryFn: () => fetchExchangeKey(venue) })
  return (
    <>
      {state.isPending && <p className="text-slate-400">Loading…</p>}
      {state.error && <p className="text-rose-300">Could not load the exchange key.</p>}
      {state.data && <KeyCard status={state.data} venue={venue} />}
    </>
  )
}

/** One Delta account's key card: what is in use, the form, and Remove. */
function KeyCard({ status, venue }: { status: ExchangeKeyStatus; venue: Venue }) {
  return (
    <section
      aria-label={VENUE_COPY[venue].title}
      className={`space-y-4 rounded-lg border p-4 ${
        status.source === 'NONE' && venue === 'TESTNET'
          ? 'border-amber-600/50 bg-amber-950/20'
          : venue === 'LIVE'
            ? 'border-rose-700/40 bg-slate-900'
            : 'border-slate-800 bg-slate-900'
      }`}
    >
      <div className="space-y-1">
        <h2 className="text-lg font-semibold">{VENUE_COPY[venue].title}</h2>
        <p className="text-sm text-slate-400">{VENUE_COPY[venue].help}</p>
        {status.saved ? (
          <p className="text-sm text-emerald-300">
            🔑 Saved key ending <span className="font-mono">…{status.keyHint}</span>
            {status.savedAt && (
              <span className="text-slate-400">
                {' '}
                · saved {new Date(status.savedAt).toLocaleString()}
              </span>
            )}
          </p>
        ) : null}
        <p className="text-sm text-slate-300">{SOURCE_TEXT[status.source]}</p>
      </div>
      {status.available ? <KeyForm replacing={status.saved} venue={venue} /> : <NotAvailable />}
      {status.saved && <RemoveKey venue={venue} />}
    </section>
  )
}

/** Paste key and secret, then save and check with Delta. */
function KeyForm({ replacing, venue }: { replacing: boolean; venue: Venue }) {
  const queryClient = useQueryClient()
  const [apiKey, setApiKey] = useState('')
  const [apiSecret, setApiSecret] = useState('')
  const save = useMutation({
    mutationFn: () => saveExchangeKey(apiKey, apiSecret, venue),
    onSuccess: (result) => {
      queryClient.setQueryData(keyQuery(venue), result.status)
      void queryClient.invalidateQueries({ queryKey: ['autopilot', 'venue'] })
      setApiKey('')
      setApiSecret('')
    },
  })

  /** Sends the key. */
  function onSubmit(event: FormEvent) {
    event.preventDefault()
    save.mutate()
  }

  return (
    <form onSubmit={onSubmit} className="space-y-3">
      <p className="text-sm text-slate-400">
        Create the key on Delta with <strong>Read Data</strong> and <strong>Trading</strong> only
        (never withdrawals) and whitelist your server’s IP.
        {venue === 'LIVE' ? ' This is a live key: it trades real money.' : ' Use a demo key here.'}
      </p>
      <label className="block text-sm">
        API key
        <input
          className={INPUT}
          value={apiKey}
          onChange={(e) => setApiKey(e.target.value)}
          autoComplete="off"
          spellCheck={false}
          required
        />
      </label>
      <label className="block text-sm">
        API secret
        <input
          className={INPUT}
          type="password"
          value={apiSecret}
          onChange={(e) => setApiSecret(e.target.value)}
          autoComplete="new-password"
          spellCheck={false}
          required
        />
      </label>
      <button
        type="submit"
        disabled={save.isPending || !apiKey.trim() || !apiSecret.trim()}
        className="rounded-md bg-sky-600 px-4 py-2 font-medium hover:bg-sky-500 disabled:opacity-60"
      >
        {save.isPending
          ? 'Checking with Delta…'
          : replacing
            ? 'Replace and check'
            : 'Save and check'}
      </button>
      {save.data && (
        <p
          role="status"
          className={`text-sm ${
            save.data.check === 'ACCEPTED' ? 'text-emerald-300' : 'text-amber-200'
          }`}
        >
          {save.data.check === 'ACCEPTED' ? '✅ ' : '⚠️ '}
          {save.data.message}
        </p>
      )}
      {save.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(save.error)}
        </p>
      )}
      <p className="text-xs text-slate-500">
        Stored encrypted. The key and secret are never shown again, only the last four characters.
      </p>
    </form>
  )
}

/** Deletes the saved key after a second click. */
function RemoveKey({ venue }: { venue: Venue }) {
  const queryClient = useQueryClient()
  const [confirming, setConfirming] = useState(false)
  const remove = useMutation({
    mutationFn: () => removeExchangeKey(venue),
    onSuccess: (status) => {
      queryClient.setQueryData(keyQuery(venue), status)
      void queryClient.invalidateQueries({ queryKey: ['autopilot', 'venue'] })
      setConfirming(false)
    },
  })
  return (
    <div className="space-y-2 border-t border-slate-800 pt-3">
      {confirming ? (
        <div className="flex flex-wrap items-center gap-2 text-sm">
          <span className="text-amber-200">
            Remove it? The autopilot goes back to the key in .env, or cannot trade without one.
          </span>
          <button
            type="button"
            onClick={() => remove.mutate()}
            disabled={remove.isPending}
            className="rounded-md bg-rose-700 px-3 py-1 hover:bg-rose-600 disabled:opacity-60"
          >
            Yes, remove
          </button>
          <button
            type="button"
            onClick={() => setConfirming(false)}
            className="rounded-md border border-slate-700 px-3 py-1 hover:bg-slate-800"
          >
            Keep it
          </button>
        </div>
      ) : (
        <button
          type="button"
          onClick={() => setConfirming(true)}
          className="text-sm text-rose-300 underline hover:text-rose-200"
        >
          Remove saved key
        </button>
      )}
      {remove.error && <p className="text-sm text-rose-300">{errorText(remove.error)}</p>}
    </div>
  )
}

/** The server has no encryption key, so keys cannot be saved yet. */
function NotAvailable() {
  return (
    <div className="space-y-2 text-sm text-amber-200">
      <p>
        The server needs an encryption key before a Delta key can be saved here. One-time setup:
      </p>
      <ol className="list-decimal space-y-1 pl-5 text-slate-300">
        <li>
          Run <code className="rounded bg-slate-800 px-1">openssl rand -base64 32</code>
        </li>
        <li>
          Put the result in <code className="rounded bg-slate-800 px-1">.env</code> as{' '}
          <code className="rounded bg-slate-800 px-1">TRADEPILOT_ENCRYPTION_KEY=…</code> and restart
          the backend.
        </li>
      </ol>
      <p className="text-xs text-slate-500">Details: docs/setup/credentials.md, section 8.</p>
    </div>
  )
}
