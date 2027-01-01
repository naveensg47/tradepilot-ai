import { Suspense, lazy } from 'react'
import { Navigate, Route, Routes } from 'react-router'
import { RequireAuth } from './auth/RequireAuth'
import { AppShell } from './components/AppShell'
import { LivePricesProvider } from './hooks/LivePricesProvider'
import { LoginPage } from './pages/LoginPage'

// Pages load on first visit (code splitting). The chart library is the largest dependency, so the
// sign-in page stays small and each page downloads only what it uses.
const ReviewPage = lazy(() => import('./pages/ReviewPage'))
const HomePage = lazy(() => import('./pages/HomePage').then((m) => ({ default: m.HomePage })))
const MarketsPage = lazy(() =>
  import('./pages/MarketsPage').then((m) => ({ default: m.MarketsPage })),
)
const InstrumentDetailPage = lazy(() =>
  import('./pages/InstrumentDetailPage').then((m) => ({ default: m.InstrumentDetailPage })),
)
const SideBySidePage = lazy(() =>
  import('./pages/SideBySidePage').then((m) => ({ default: m.SideBySidePage })),
)
const InsightsPage = lazy(() =>
  import('./pages/InsightsPage').then((m) => ({ default: m.InsightsPage })),
)
const NoDecisionSelected = lazy(() =>
  import('./pages/InsightsPage').then((m) => ({ default: m.NoDecisionSelected })),
)
const AutopilotPage = lazy(() =>
  import('./pages/AutopilotPage').then((m) => ({ default: m.AutopilotPage })),
)
const PositionsPage = lazy(() =>
  import('./pages/PositionsPage').then((m) => ({ default: m.PositionsPage })),
)
const TradePage = lazy(() => import('./pages/TradePage').then((m) => ({ default: m.TradePage })))
const SignalSettingsPage = lazy(() =>
  import('./pages/SignalSettingsPage').then((m) => ({ default: m.SignalSettingsPage })),
)
const AlertSettingsPage = lazy(() =>
  import('./pages/AlertSettingsPage').then((m) => ({ default: m.AlertSettingsPage })),
)
const SleepSettingsPage = lazy(() =>
  import('./pages/SleepSettingsPage').then((m) => ({ default: m.SleepSettingsPage })),
)
const QuietMarketsSettingsPage = lazy(() =>
  import('./pages/QuietMarketsSettingsPage').then((m) => ({
    default: m.QuietMarketsSettingsPage,
  })),
)
const ReportsPage = lazy(() =>
  import('./pages/ReportsPage').then((m) => ({ default: m.ReportsPage })),
)
const OwnTradesPage = lazy(() =>
  import('./pages/OwnTradesPage').then((m) => ({ default: m.OwnTradesPage })),
)
const IndexesPage = lazy(() =>
  import('./pages/IndexesPage').then((m) => ({ default: m.IndexesPage })),
)
const DayReplayPage = lazy(() =>
  import('./pages/DayReplayPage').then((m) => ({ default: m.DayReplayPage })),
)
const ExchangeSettingsPage = lazy(() =>
  import('./pages/ExchangeSettingsPage').then((m) => ({ default: m.ExchangeSettingsPage })),
)
const SecuritySettingsPage = lazy(() =>
  import('./pages/SecuritySettingsPage').then((m) => ({ default: m.SecuritySettingsPage })),
)
const DisciplineSettingsPage = lazy(() =>
  import('./pages/DisciplineSettingsPage').then((m) => ({ default: m.DisciplineSettingsPage })),
)
const StrategiesPage = lazy(() =>
  import('./pages/StrategiesPage').then((m) => ({ default: m.StrategiesPage })),
)
const PanicPage = lazy(() => import('./pages/PanicPage').then((m) => ({ default: m.PanicPage })))
const DecisionDetailPanel = lazy(() =>
  import('./pages/DecisionDetailPanel').then((m) => ({ default: m.DecisionDetailPanel })),
)

/**
 * Routes of the web app (ADR-0011). /login is public and has no shell; every other page needs a
 * signed-in user and renders inside the app shell, which also opens the shared live price stream.
 * / opens Home (ADR-0042): today's result, open trades, limits and the AI's calls on one screen.
 * /panic (ADR-0051) is signed in but has no shell: a full-screen phone page with one big button.
 */
export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route
        path="/panic"
        element={
          <RequireAuth>
            <LivePricesProvider>
              <Suspense fallback={<p className="p-8 text-slate-400">Loading…</p>}>
                <PanicPage />
              </Suspense>
            </LivePricesProvider>
          </RequireAuth>
        }
      />
      <Route
        element={
          <RequireAuth>
            <LivePricesProvider>
              <AppShell />
            </LivePricesProvider>
          </RequireAuth>
        }
      >
        <Route index element={<HomePage />} />
        <Route path="autopilot/:part?" element={<AutopilotPage />} />
        <Route path="positions" element={<PositionsPage />} />
        <Route path="positions/:tradeId" element={<TradePage />} />
        <Route path="markets" element={<MarketsPage />} />
        <Route path="markets/side-by-side" element={<SideBySidePage />} />
        <Route path="markets/:symbol" element={<InstrumentDetailPage />} />
        <Route path="insights" element={<InsightsPage />}>
          <Route index element={<NoDecisionSelected />} />
          <Route path=":decisionId" element={<DecisionDetailPanel />} />
        </Route>
        <Route path="strategies" element={<StrategiesPage />} />
        <Route path="review/:view?" element={<ReviewPage />} />
        <Route path="reports" element={<ReportsPage />} />
        <Route path="my-trades" element={<OwnTradesPage />} />
        <Route path="indexes" element={<IndexesPage />} />
        <Route path="replay" element={<DayReplayPage />} />
        <Route path="settings/discipline" element={<DisciplineSettingsPage />} />
        <Route path="settings/signals" element={<SignalSettingsPage />} />
        <Route path="settings/alerts" element={<AlertSettingsPage />} />
        <Route path="settings/sleep" element={<SleepSettingsPage />} />
        <Route path="settings/quiet-markets" element={<QuietMarketsSettingsPage />} />
        <Route path="settings/exchange" element={<ExchangeSettingsPage />} />
        <Route path="settings/security" element={<SecuritySettingsPage />} />
        <Route path="settings" element={<Navigate to="/settings/discipline" replace />} />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Route>
    </Routes>
  )
}
