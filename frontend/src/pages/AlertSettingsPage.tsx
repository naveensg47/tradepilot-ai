import { formatWhen } from '../lib/format'
import { WorkspaceTitle } from '../components/Workspace'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useLocation } from 'react-router'
import {
  fetchAlertDelivery,
  fetchAlertSettings,
  sendTestAlert,
  updateAlertSettings,
} from '../api/alertsApi'
import { ProblemNote } from '../components/ProblemNote'
import { alertTestProblem } from '../lib/problems'
import { deliveryLines, deliveryState } from '../lib/deliveryHealth'
import type { AlertItem, AlertSettings } from '../api/alertsTypes'
import { ApiError } from '../api/http'
import { SettingsTabs } from '../components/SettingsTabs'
import { brokerOf, isAlertOf, type Broker } from '../lib/brokers'

/** Query key of the alert settings. */
const ALERTS_KEY = ['alerts', 'settings'] as const

/** Error text from a failed call: the server's explanation when it gave one. */
function errorText(error: unknown, fallback: string): string {
  return error instanceof ApiError && error.detail ? error.detail : fallback
}

/**
 * Settings › Alerts (/settings/alerts, ADR-0050): which Telegram messages reach the phone, whether
 * Telegram is set up, a test message, and how to act from the phone (ADR-0051). Each broker account
 * lists only its own alerts (ADR-0196); the phone commands act on Delta, so only Delta shows them.
 */
export function AlertSettingsPage() {
  const broker = brokerOf(useLocation().pathname)
  const settings = useQuery({ queryKey: ALERTS_KEY, queryFn: fetchAlertSettings })
  return (
    <div className="settings-layout">
      <WorkspaceTitle area="Settings" title="Alerts" />
      <SettingsTabs />
      {settings.isPending && <p className="text-slate-400">Loading…</p>}
      {settings.error && <p className="text-rose-300">Could not load the alert settings.</p>}
      {settings.data && (
        <>
          {settings.data.canChange === false && <ReadOnlyNote />}
          <TelegramStatus view={settings.data} />
          {settings.data.canChange !== false && <Delivery />}
          <AlertSwitches view={settings.data} broker={broker} />
        </>
      )}
      {broker.id === 'delta' && <PhoneControls />}
    </div>
  )
}

/** Shown to an account whose phone does not get the alerts (R13). */
function ReadOnlyNote() {
  return (
    <p
      role="note"
      className="rounded-lg border border-slate-700 bg-slate-900 p-3 text-sm text-slate-300"
    >
      These alerts go to the trader&apos;s own Telegram, so only that account can change them or
      send a test. You can see them here.
    </p>
  )
}

/** What is missing from the Telegram set-up, as plain lines (R13); nothing when unknown. */
function SetupChecklist({ view }: { view: AlertSettings }) {
  if (!view.setup) return null
  const rows = [
    { label: 'Bot token (TELEGRAM_BOT_TOKEN)', ok: view.setup.botTokenSet },
    { label: 'Chat id (TELEGRAM_CHAT_ID)', ok: view.setup.chatIdSet },
  ]
  return (
    <ul aria-label="Set-up" className="space-y-0.5 text-sm">
      {rows.map((r) => (
        <li key={r.label} className={r.ok ? 'text-emerald-300' : 'text-amber-300'}>
          {r.ok ? '✓' : '✗'} {r.label}: {r.ok ? 'set' : 'missing'}
        </li>
      ))}
    </ul>
  )
}

/** Whether Telegram is set up, how to set it up, and the test button. */
function TelegramStatus({ view }: { view: AlertSettings }) {
  const test = useMutation({ mutationFn: sendTestAlert })
  const canChange = view.canChange !== false
  if (!view.configured) {
    return (
      <section
        aria-label="Telegram"
        className="space-y-2 rounded-lg border border-amber-700/60 bg-amber-950/30 p-4"
      >
        <h2 className="text-lg font-semibold">Telegram is not set up yet</h2>
        <SetupChecklist view={view} />
        <p className="text-sm text-slate-300">
          Alerts go to your own Telegram chat through a free bot. It takes about two minutes:
        </p>
        <ol className="list-decimal space-y-1 pl-5 text-sm text-slate-300">
          <li>
            In Telegram, open <strong>@BotFather</strong>, send <code>/newbot</code> and copy the
            token it gives you.
          </li>
          <li>Open your new bot, press Start and send it any message.</li>
          <li>
            Put <code>TELEGRAM_BOT_TOKEN</code> and <code>TELEGRAM_CHAT_ID</code> in the{' '}
            <code>.env</code> file and restart the app.
          </li>
        </ol>
        <p className="text-sm text-slate-400">
          Full steps, including how to find your chat id: docs/setup/credentials.md, section 7.
        </p>
      </section>
    )
  }
  return (
    <section
      aria-label="Telegram"
      className="flex flex-wrap items-center gap-3 rounded-lg border border-emerald-700/60 bg-emerald-950/30 p-4"
    >
      <div className="flex-1">
        <h2 className="text-lg font-semibold">Telegram is connected</h2>
        <p className="text-sm text-slate-300">
          {view.enabled
            ? 'Alerts you switch on below arrive within a few seconds.'
            : 'Alerts are switched off on the server (TRADEPILOT_ALERTS_ENABLED=false).'}
        </p>
        {view.setup && !view.setup.commandsOn && (
          <p className="text-sm text-amber-300">
            Phone commands (/status, /panic) are switched off on the server.
          </p>
        )}
        {test.isSuccess && (
          <p role="status" className="text-sm text-emerald-300">
            Test message sent. Check Telegram.
          </p>
        )}
        {test.error && <ProblemNote problem={alertTestProblem(test.error)} />}
      </div>
      <button
        type="button"
        onClick={() => test.mutate()}
        disabled={test.isPending || !canChange}
        className="rounded-md bg-sky-600 px-3 py-2 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
      >
        {test.isPending ? 'Sending…' : 'Send test message'}
      </button>
    </section>
  )
}

/** How often the delivery health is read again. */
const DELIVERY_POLL_MS = 30_000

/**
 * Whether alerts are actually reaching Telegram (R18, U15): the last send, the last failure and
 * its kind, and charts sent as text only. Shown to the alert account only; an older server without
 * the endpoint shows a short "not available" line instead of guessing.
 */
function Delivery() {
  const health = useQuery({
    queryKey: ['alerts', 'delivery'],
    queryFn: fetchAlertDelivery,
    refetchInterval: DELIVERY_POLL_MS,
    retry: false,
  })
  const when = (iso: string) => formatWhen(iso)
  const state = health.data ? deliveryState(health.data) : null
  return (
    <section
      aria-label="Delivery"
      className="space-y-1 rounded-lg border border-slate-800 bg-slate-900 p-4 text-sm"
    >
      <h2 className="text-lg font-semibold">
        Delivery{' '}
        {state && (
          <span
            className={`text-sm font-normal ${
              state === 'OK'
                ? 'text-emerald-300'
                : state === 'PROBLEM'
                  ? 'text-rose-300'
                  : 'text-slate-400'
            }`}
          >
            ·{' '}
            {state === 'OK'
              ? 'Working'
              : state === 'PROBLEM'
                ? 'Last try failed'
                : state === 'OFF'
                  ? 'Off'
                  : 'Nothing sent yet'}
          </span>
        )}
      </h2>
      {health.isPending && <p className="text-slate-400">Checking…</p>}
      {health.isError && (
        <p className="text-slate-400">Delivery health is not available from this server.</p>
      )}
      {health.data &&
        deliveryLines(health.data, when).map((line) => (
          <p key={line} className="text-slate-300">
            {line}
          </p>
        ))}
    </section>
  )
}

/** One switch per alert kind of this broker account. */
function AlertSwitches({ view, broker }: { view: AlertSettings; broker: Broker }) {
  const queryClient = useQueryClient()
  const change = useMutation({
    mutationFn: (values: Record<string, boolean>) => updateAlertSettings(values),
    onSuccess: (next) => queryClient.setQueryData(ALERTS_KEY, next),
  })
  const canChange = view.canChange !== false
  return (
    <section aria-label="Which alerts" className="space-y-3">
      <h2 className="text-lg font-semibold">Which alerts</h2>
      <ul className="divide-y divide-slate-800 rounded-lg border border-slate-800">
        {view.alerts
          .filter((item) => isAlertOf(broker, item.key))
          .map((item) => (
            <AlertRow
              key={item.key}
              item={item}
              busy={change.isPending || !canChange}
              onChange={(on) => change.mutate({ [item.key]: on })}
            />
          ))}
      </ul>
      {change.error && (
        <p role="alert" className="text-sm text-rose-300">
          {errorText(change.error, 'Could not save. Try again.')}
        </p>
      )}
    </section>
  )
}

/** One alert kind: name, when it is sent, and an on/off switch. */
function AlertRow({
  item,
  busy,
  onChange,
}: {
  item: AlertItem
  busy: boolean
  onChange: (on: boolean) => void
}) {
  return (
    <li className="flex items-center gap-4 px-4 py-3">
      <div className="flex-1">
        <p className="font-medium">{item.label}</p>
        <p className="text-sm text-slate-400">{item.description}</p>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={item.enabled}
        aria-label={item.label}
        disabled={busy}
        onClick={() => onChange(!item.enabled)}
        className={`relative h-6 w-11 shrink-0 rounded-full transition-colors disabled:opacity-60 ${
          item.enabled ? 'bg-emerald-500' : 'bg-slate-600'
        }`}
      >
        <span
          aria-hidden
          className={`absolute top-0.5 left-0.5 h-5 w-5 rounded-full bg-white transition-transform ${
            item.enabled ? 'translate-x-5' : ''
          }`}
        />
      </button>
    </li>
  )
}

/** How to act from the phone: the Telegram commands and the Panic page (ADR-0051). */
function PhoneControls() {
  return (
    <section aria-label="Act from your phone" className="space-y-3">
      <h2 className="text-lg font-semibold">Act from your phone</h2>
      <ul className="space-y-2 text-sm text-slate-300">
        <li>
          <span className="font-code text-slate-100">/status</span> in your Telegram chat with the
          bot: is the autopilot on, today&apos;s result and what is open.
        </li>
        <li>
          <span className="font-code text-slate-100">/panic</span>: shows what is open and a{' '}
          <span className="font-medium">Yes, close everything</span> button that works once, for 60
          seconds.
        </li>
        <li>
          Or open the{' '}
          <Link to="/panic" className="text-sky-300 underline hover:text-sky-200">
            Panic page
          </Link>{' '}
          on your phone and add it to your home screen (browser menu › Add to Home Screen). It opens
          straight on one big button you hold for 2 seconds.
        </li>
      </ul>
    </section>
  )
}
