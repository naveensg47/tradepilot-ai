import { lazy } from 'react'
import { Navigate, Route, Routes } from 'react-router'
import { RequireAuth } from './auth/RequireAuth'
import { AppShell } from './components/AppShell'
import { LivePricesProvider } from './hooks/LivePricesProvider'
import { LoginPage } from './pages/LoginPage'

// Pages load on first visit (code splitting). The chart library is the largest dependency, so the
// sign-in page stays small and each page downloads only what it uses.
const MarketsPage = lazy(() =>
  import('./pages/MarketsPage').then((m) => ({ default: m.MarketsPage })),
)
const InstrumentDetailPage = lazy(() =>
  import('./pages/InstrumentDetailPage').then((m) => ({ default: m.InstrumentDetailPage })),
)
const InsightsPage = lazy(() =>
  import('./pages/InsightsPage').then((m) => ({ default: m.InsightsPage })),
)
const NoDecisionSelected = lazy(() =>
  import('./pages/InsightsPage').then((m) => ({ default: m.NoDecisionSelected })),
)
const DecisionDetailPanel = lazy(() =>
  import('./pages/DecisionDetailPanel').then((m) => ({ default: m.DecisionDetailPanel })),
)

/**
 * Routes of the web app (ADR-0011). /login is public and has no shell; every other page needs a
 * signed-in user and renders inside the app shell, which also opens the shared live price stream.
 * Until the Autopilot page exists (Phase 2c), / opens Markets.
 */
export default function App() {
  return (
    <Routes>
      <Route path="/login" element={<LoginPage />} />
      <Route
        element={
          <RequireAuth>
            <LivePricesProvider>
              <AppShell />
            </LivePricesProvider>
          </RequireAuth>
        }
      >
        <Route index element={<Navigate to="/markets" replace />} />
        <Route path="markets" element={<MarketsPage />} />
        <Route path="markets/:symbol" element={<InstrumentDetailPage />} />
        <Route path="insights" element={<InsightsPage />}>
          <Route index element={<NoDecisionSelected />} />
          <Route path=":decisionId" element={<DecisionDetailPanel />} />
        </Route>
        <Route path="*" element={<Navigate to="/markets" replace />} />
      </Route>
    </Routes>
  )
}
