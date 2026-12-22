import { WorkspaceTitle } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import QRCode from 'qrcode'
import { useEffect, useState, type FormEvent } from 'react'
import { ApiError } from '../api/http'
import {
  disableTwoFactor,
  enableTwoFactor,
  fetchTwoFactor,
  startTwoFactorSetup,
  type TwoFactorSetup,
  type TwoFactorStatus,
} from '../api/twoFactorApi'
import { SettingsTabs } from '../components/SettingsTabs'

/** Query key of the two-step sign-in state. */
const TWO_FACTOR_KEY = ['two-factor'] as const

/** Shared input look. */
const INPUT = 'mt-1 w-full rounded-md border border-slate-700 bg-slate-950 px-3 py-2'

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown): string {
  return error instanceof ApiError && error.detail
    ? error.detail
    : 'Something went wrong. Try again.'
}

/**
 * Settings › Security (/settings/security, ADR-0054): switch two-step sign-in on or off. On means
 * sign-in asks for a six-digit code from an authenticator app after the password.
 */
export function SecuritySettingsPage() {
  const state = useQuery({ queryKey: TWO_FACTOR_KEY, queryFn: fetchTwoFactor })
  return (
    <div className="settings-layout">
      <WorkspaceTitle area="Settings" title="Security" />
      <SettingsTabs />
      {state.isPending && <p className="text-slate-400">Loading…</p>}
      {state.error && <p className="text-rose-300">Could not load security settings.</p>}
      {state.data && <TwoFactorCard status={state.data} />}
    </div>
  )
}

/** The two-step sign-in card in whichever state it is in. */
function TwoFactorCard({ status }: { status: TwoFactorStatus }) {
  const [recoveryCodes, setRecoveryCodes] = useState<string[] | null>(null)
  return (
    <section
      aria-label="Two-step sign-in"
      className={`space-y-4 rounded-lg border p-4 ${
        status.enabled ? 'border-emerald-600/50 bg-emerald-950/30' : 'border-slate-800 bg-slate-900'
      }`}
    >
      <div>
        <h2 className="text-lg font-semibold">
          {status.enabled ? '🔒 Two-step sign-in is on' : 'Two-step sign-in is off'}
        </h2>
        <p className="text-sm text-slate-300">
          After your password, the app also asks for a 6-digit code from your phone. Someone who
          learns your password still cannot trade or close your positions.
        </p>
      </div>
      {recoveryCodes ? (
        <RecoveryCodes codes={recoveryCodes} onDone={() => setRecoveryCodes(null)} />
      ) : !status.available ? (
        <NotAvailable />
      ) : status.enabled ? (
        <SwitchOff left={status.recoveryCodesLeft} />
      ) : (
        <SetUp onEnabled={setRecoveryCodes} />
      )}
    </section>
  )
}

/** The server has no encryption key, so it cannot be switched on yet. */
function NotAvailable() {
  return (
    <div className="space-y-2 text-sm text-amber-200">
      <p>The server needs a key before this can be switched on. One-time setup:</p>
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

/** Step 1 scan the QR code, step 2 type the first code. */
function SetUp({ onEnabled }: { onEnabled: (codes: string[]) => void }) {
  const queryClient = useQueryClient()
  const [code, setCode] = useState('')
  const start = useMutation({ mutationFn: () => startTwoFactorSetup() })
  const enable = useMutation({
    mutationFn: (typed: string) => enableTwoFactor(typed),
    onSuccess: (codes) => {
      onEnabled(codes)
      void queryClient.invalidateQueries({ queryKey: TWO_FACTOR_KEY })
    },
  })

  if (!start.data) {
    return (
      <div className="space-y-2">
        <p className="text-sm text-slate-400">
          You need an authenticator app on your phone, such as Google Authenticator, Microsoft
          Authenticator, 2FAS or 1Password.
        </p>
        <button
          type="button"
          onClick={() => start.mutate()}
          disabled={start.isPending}
          className="rounded-md bg-sky-600 px-4 py-2 font-medium hover:bg-sky-500 disabled:opacity-60"
        >
          {start.isPending ? 'Preparing…' : 'Set up two-step sign-in'}
        </button>
        {start.error && <p className="text-sm text-rose-300">{errorText(start.error)}</p>}
      </div>
    )
  }

  /** Sends the first code. */
  function onSubmit(event: FormEvent) {
    event.preventDefault()
    enable.mutate(code)
  }

  return (
    <div className="space-y-4">
      <ScanStep setup={start.data} />
      <form onSubmit={onSubmit} className="space-y-2">
        <label className="block text-sm">
          <span className="block text-slate-300">2. Type the 6-digit code the app shows now</span>
          <input
            inputMode="numeric"
            autoComplete="one-time-code"
            required
            maxLength={7}
            value={code}
            onChange={(e) => setCode(e.target.value)}
            className={`${INPUT} block max-w-40 text-center font-code text-xl tracking-[0.3em]`}
          />
        </label>
        {enable.error && <p className="text-sm text-rose-300">{errorText(enable.error)}</p>}
        <button
          type="submit"
          disabled={enable.isPending}
          className="rounded-md bg-emerald-600 px-4 py-2 font-medium hover:bg-emerald-500 disabled:opacity-60"
        >
          {enable.isPending ? 'Checking…' : 'Switch on'}
        </button>
      </form>
    </div>
  )
}

/** The QR code, with the secret for typing by hand. */
function ScanStep({ setup }: { setup: TwoFactorSetup }) {
  const [image, setImage] = useState<string | null>(null)
  useEffect(() => {
    let cancelled = false
    QRCode.toDataURL(setup.otpauthUri, { margin: 1, width: 192 })
      .then((url) => !cancelled && setImage(url))
      .catch(() => !cancelled && setImage(null))
    return () => {
      cancelled = true
    }
  }, [setup.otpauthUri])
  return (
    <div className="space-y-2">
      <p className="text-sm text-slate-300">1. In the app, add an account and scan this code.</p>
      {image && (
        <img
          src={image}
          alt="QR code for your authenticator app"
          width={192}
          height={192}
          className="rounded-md bg-white p-1"
        />
      )}
      <details className="text-sm text-slate-400">
        <summary className="cursor-pointer">Can't scan? Type this key instead</summary>
        <code className="mt-1 block break-all rounded bg-slate-800 px-2 py-1 font-code text-slate-200">
          {setup.secret.replace(/(.{4})/g, '$1 ').trim()}
        </code>
      </details>
    </div>
  )
}

/** Shown once after switching on: the recovery codes. */
function RecoveryCodes({ codes, onDone }: { codes: string[]; onDone: () => void }) {
  const [copied, setCopied] = useState(false)
  return (
    <div className="space-y-3">
      <p className="text-sm font-medium text-amber-200">
        Save these recovery codes now. They are shown only once.
      </p>
      <p className="text-sm text-slate-300">
        If you lose your phone, each code lets you sign in one time instead of an app code. Keep
        them somewhere safe and offline, such as a password manager or on paper.
      </p>
      <ul
        aria-label="Recovery codes"
        className="grid grid-cols-2 gap-2 rounded-md bg-slate-950 p-3 font-code text-slate-100 sm:grid-cols-5"
      >
        {codes.map((c) => (
          <li key={c}>{c}</li>
        ))}
      </ul>
      <div className="flex gap-2">
        <button
          type="button"
          onClick={() => {
            void navigator.clipboard?.writeText(codes.join('\n')).then(() => setCopied(true))
          }}
          className="rounded-md border border-slate-600 px-3 py-2 text-sm hover:bg-slate-800"
        >
          {copied ? 'Copied' : 'Copy codes'}
        </button>
        <button
          type="button"
          onClick={onDone}
          className="rounded-md bg-sky-600 px-3 py-2 text-sm font-medium hover:bg-sky-500"
        >
          I saved them
        </button>
      </div>
    </div>
  )
}

/** Recovery codes left and the switch-off form (password and code). */
function SwitchOff({ left }: { left: number }) {
  const queryClient = useQueryClient()
  const [open, setOpen] = useState(false)
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const disable = useMutation({
    mutationFn: (input: { password: string; code: string }) =>
      disableTwoFactor(input.password, input.code),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: TWO_FACTOR_KEY }),
  })

  /** Sends the password and code. */
  function onSubmit(event: FormEvent) {
    event.preventDefault()
    disable.mutate({ password, code })
  }

  return (
    <div className="space-y-3">
      <p className={`text-sm ${left <= 2 ? 'text-amber-200' : 'text-slate-400'}`}>
        {left} recovery {left === 1 ? 'code' : 'codes'} left.
        {left <= 2 && ' Switch off and on again to get a fresh set.'}
      </p>
      {!open ? (
        <button
          type="button"
          onClick={() => setOpen(true)}
          className="rounded-md border border-slate-600 px-3 py-2 text-sm hover:bg-slate-800"
        >
          Switch off…
        </button>
      ) : (
        <form onSubmit={onSubmit} className="space-y-2 rounded-md border border-slate-700 p-3">
          <p className="text-sm text-slate-300">
            Switching off makes your account easier to take over. Confirm with your password and a
            code.
          </p>
          <label className="block text-sm">
            <span className="text-slate-300">Password</span>
            <input
              type="password"
              autoComplete="current-password"
              required
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              className={INPUT}
            />
          </label>
          <label className="block text-sm">
            <span className="text-slate-300">Code from the app (or a recovery code)</span>
            <input
              autoComplete="one-time-code"
              required
              maxLength={16}
              value={code}
              onChange={(e) => setCode(e.target.value)}
              className={INPUT}
            />
          </label>
          {disable.error && <p className="text-sm text-rose-300">{errorText(disable.error)}</p>}
          <div className="flex gap-2">
            <button
              type="submit"
              disabled={disable.isPending}
              className="rounded-md bg-rose-700 px-3 py-2 text-sm font-medium hover:bg-rose-600 disabled:opacity-60"
            >
              {disable.isPending ? 'Switching off…' : 'Switch off'}
            </button>
            <button
              type="button"
              onClick={() => setOpen(false)}
              className="rounded-md px-3 py-2 text-sm text-slate-400 hover:text-slate-200"
            >
              Cancel
            </button>
          </div>
        </form>
      )}
    </div>
  )
}
