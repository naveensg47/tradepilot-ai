import { NavLink, useLocation } from 'react-router'
import { brokerOf } from '../lib/brokers'

/** Settings of the Delta account. */
const DELTA_TABS = [
  { to: '/settings/discipline', label: 'Discipline', hint: 'Limits & timing' },
  { to: '/settings/signals', label: 'Signals', hint: 'Signal preferences' },
  { to: '/settings/alerts', label: 'Alerts', hint: 'Notifications' },
  { to: '/settings/sleep', label: 'Sleep mode', hint: 'Pause schedule' },
  { to: '/settings/quiet-markets', label: 'Quiet markets', hint: 'Holidays & weekends' },
  { to: '/settings/exchange', label: 'Exchange', hint: 'Connection' },
  { to: '/settings/security', label: 'Security', hint: 'Account access' },
] as const

/** Settings of the Zerodha account; alerts and sign-in security use the same pages as Delta's. */
const ZERODHA_TABS = [
  { to: '/zerodha/settings', label: 'Connection', hint: 'Zerodha account' },
  { to: '/zerodha/settings/alerts', label: 'Alerts', hint: 'Notifications' },
  { to: '/zerodha/settings/security', label: 'Security', hint: 'Account access' },
] as const

/** The sections of the open broker account's Settings, shown at the top of each settings page. */
export function SettingsTabs() {
  const tabs = brokerOf(useLocation().pathname).id === 'zerodha' ? ZERODHA_TABS : DELTA_TABS
  return (
    <nav aria-label="Settings sections" className="settings-rail">
      {tabs.map((tab) => (
        <NavLink
          key={tab.to}
          to={tab.to}
          end
          className={({ isActive }) =>
            `px-3 py-2 text-sm ${
              isActive
                ? 'border-sky-500 text-slate-100'
                : 'border-transparent text-slate-400 hover:text-slate-200'
            }`
          }
        >
          {tab.label}
          <small aria-hidden>{tab.hint}</small>
        </NavLink>
      ))}
    </nav>
  )
}
