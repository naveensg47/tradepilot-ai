import { NavLink } from 'react-router'

const TABS = [
  { to: '/settings/discipline', label: 'Discipline', hint: 'Limits & timing' },
  { to: '/settings/signals', label: 'Signals', hint: 'Signal preferences' },
  { to: '/settings/alerts', label: 'Alerts', hint: 'Notifications' },
  { to: '/settings/sleep', label: 'Sleep mode', hint: 'Pause schedule' },
  { to: '/settings/quiet-markets', label: 'Quiet markets', hint: 'Holidays & weekends' },
  { to: '/settings/exchange', label: 'Exchange', hint: 'Connection' },
  { to: '/settings/security', label: 'Security', hint: 'Account access' },
] as const

/** The sections of Settings, shown at the top of each settings page. */
export function SettingsTabs() {
  return (
    <nav aria-label="Settings sections" className="settings-rail">
      {TABS.map((tab) => (
        <NavLink
          key={tab.to}
          to={tab.to}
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
