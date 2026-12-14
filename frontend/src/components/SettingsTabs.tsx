import { NavLink } from 'react-router'

const TABS = [
  { to: '/settings/discipline', label: 'Discipline' },
  { to: '/settings/signals', label: 'Signals' },
  { to: '/settings/alerts', label: 'Alerts' },
  { to: '/settings/sleep', label: 'Sleep mode' },
  { to: '/settings/exchange', label: 'Exchange' },
  { to: '/settings/security', label: 'Security' },
] as const

/** The sections of Settings, shown at the top of each settings page. */
export function SettingsTabs() {
  return (
    <nav aria-label="Settings sections" className="flex gap-2 border-b border-slate-800">
      {TABS.map((tab) => (
        <NavLink
          key={tab.to}
          to={tab.to}
          className={({ isActive }) =>
            `-mb-px border-b-2 px-3 py-2 text-sm ${
              isActive
                ? 'border-sky-500 text-slate-100'
                : 'border-transparent text-slate-400 hover:text-slate-200'
            }`
          }
        >
          {tab.label}
        </NavLink>
      ))}
    </nav>
  )
}
