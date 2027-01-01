import { SettingsTabs } from '../components/SettingsTabs'
import { WorkspaceTitle } from '../components/Workspace'

/** What the Zerodha account can do today, in the order a trader would ask. */
const PARTS = [
  {
    name: 'Index prices and charts',
    state: 'Working',
    note: 'Free prices, about a minute apart. They can be late; each page shows how old they are.',
  },
  {
    name: 'Paper trades',
    state: 'Working',
    note: 'Option prices in them are worked out, not real quotes.',
  },
  {
    name: 'Real option prices, second by second',
    state: 'Not yet',
    note: 'Needs the Kite plan, ₹500 a month.',
  },
  {
    name: 'Balance and positions',
    state: 'Not yet',
    note: 'Needs the account holder to sign in at Zerodha each trading day.',
  },
  {
    name: 'Real orders',
    state: 'Off',
    note: 'The app cannot send any. That will be a separate step you have to approve.',
  },
] as const

/**
 * Settings › Connection of the Zerodha account (/zerodha/settings, ADR-0196): what works without a
 * connection and what one would add. There is no connect button until the Kite sign-in exists.
 */
export function ZerodhaSettingsPage() {
  return (
    <div className="settings-layout">
      <WorkspaceTitle area="Settings" title="Connection" />
      <SettingsTabs />
      <section aria-label="Zerodha account" className="surface space-y-4 p-5">
        <div>
          <h2 className="text-lg font-semibold">Zerodha is not connected</h2>
          <p className="mt-1 text-sm text-slate-400">
            You do not need to connect it, or buy anything, for what works today.
          </p>
        </div>
        <ul className="divide-y divide-slate-800 text-sm">
          {PARTS.map((part) => (
            <li key={part.name} className="flex items-baseline justify-between gap-4 py-3">
              <span>
                <span className="block font-medium text-slate-100">{part.name}</span>
                <span className="text-slate-400">{part.note}</span>
              </span>
              <span
                className={`shrink-0 font-semibold ${
                  part.state === 'Working' ? 'text-emerald-300' : 'text-slate-400'
                }`}
              >
                {part.state}
              </span>
            </li>
          ))}
        </ul>
        <p className="text-sm text-slate-400">
          The Zerodha password, PIN and one-time codes never go into this app. The account holder
          will sign in on Zerodha&rsquo;s own page. The steps are in docs/setup/credentials.md,
          section 11.
        </p>
      </section>
    </div>
  )
}
