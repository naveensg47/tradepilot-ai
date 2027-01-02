import { Suspense, lazy } from 'react'
import { Navigate, Route, Routes } from 'react-router'
import { RequireAuth } from './auth/RequireAuth'
import { DeltaShell } from './components/DeltaShell'
import { ZerodhaShell } from './components/ZerodhaShell'
import { LivePricesProvider } from './hooks/LivePricesProvider'
import { STRATEGIES_TABS, ZERODHA_STRATEGY_TABS } from './lib/areas'
import { DELTA, ZERODHA } from './lib/brokers'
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
const ZerodhaHomePage = lazy(() =>
  import('./pages/ZerodhaHomePage').then((m) => ({ default: m.ZerodhaHomePage })),
)
const IndexChartsPage = lazy(() =>
  import('./pages/IndexChartsPage').then((m) => ({ default: m.IndexChartsPage })),
)
const IndexOptionsPage = lazy(() =>
  import('./pages/IndexOptionsPage').then((m) => ({ default: m.IndexOptionsPage })),
)
const IndexTradePage = lazy(() =>
  import('./pages/IndexTradePage').then((m) => ({ default: m.IndexTradePage })),
)
const IndexTradesPage = lazy(() =>
  import('./pages/IndexTradesPage').then((m) => ({ default: m.IndexTradesPage })),
)
const IndexResultsPage = lazy(() =>
  import('./pages/IndexResultsPage').then((m) => ({ default: m.IndexResultsPage })),
)
const ZerodhaSettingsPage = lazy(() =>
  import('./pages/ZerodhaSettingsPage').then((m) => ({ default: m.ZerodhaSettingsPage })),
)
const AccountStrategiesPage = lazy(() =>
  import('./pages/AccountStrategiesPage').then((m) => ({ default: m.AccountStrategiesPage })),
)
const LeaguePage = lazy(() => import('./pages/LeaguePage').then((m) => ({ default: m.LeaguePage })))
const AccountsPage = lazy(() =>
  import('./pages/AccountsPage').then((m) => ({ default: m.AccountsPage })),
)
const PastDayPage = lazy(() =>
  import('./pages/PastDayPage').then((m) => ({ default: m.PastDayPage })),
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
 * signed-in user. /accounts is the choice of broker account after sign-in. Each broker then has its
 * own shell (ADR-0196): Zerodha under /zerodha, and Delta at the addresses it always had.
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
        path="/accounts"
        element={
          <RequireAuth>
            <Suspense fallback={<p className="p-8 text-slate-400">Loading…</p>}>
              <AccountsPage />
            </Suspense>
          </RequireAuth>
        }
      />
      <Route
        path="/zerodha"
        element={
          <RequireAuth>
            <ZerodhaShell />
          </RequireAuth>
        }
      >
        <Route index element={<ZerodhaHomePage />} />
        <Route path="charts" element={<IndexChartsPage />} />
        <Route path="past-day" element={<PastDayPage account="ZERODHA" />} />
        <Route path="options" element={<IndexOptionsPage />} />
        <Route path="trades" element={<IndexTradesPage />} />
        <Route path="trades/scalp" element={<IndexTradesPage type="SCALP" />} />
        <Route path="trades/intraday" element={<IndexTradesPage type="INTRADAY" />} />
        <Route path="trades/swing" element={<IndexTradesPage type="SWING" />} />
        <Route path="trades/:tradeId" element={<IndexTradePage />} />
        <Route
          path="strategies"
          element={<AccountStrategiesPage broker={ZERODHA} tabs={ZERODHA_STRATEGY_TABS} />}
        />
        <Route
          path="strategies/league"
          element={<LeaguePage broker={ZERODHA} tabs={ZERODHA_STRATEGY_TABS} />}
        />
        <Route path="results" element={<IndexResultsPage />} />
        <Route path="settings" element={<ZerodhaSettingsPage />} />
        <Route path="settings/alerts" element={<AlertSettingsPage />} />
        <Route path="settings/security" element={<SecuritySettingsPage />} />
        <Route path="*" element={<Navigate to="/zerodha" replace />} />
      </Route>
      <Route
        element={
          <RequireAuth>
            <DeltaShell />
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
        <Route
          path="strategies/league"
          element={<LeaguePage broker={DELTA} tabs={STRATEGIES_TABS} />}
        />
        <Route path="review/:view?" element={<ReviewPage />} />
        <Route path="reports" element={<ReportsPage />} />
        <Route path="my-trades" element={<OwnTradesPage />} />
        <Route path="indexes" element={<Navigate to="/zerodha" replace />} />
        <Route path="replay" element={<DayReplayPage />} />
        <Route path="past-day" element={<PastDayPage account="DELTA" />} />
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
