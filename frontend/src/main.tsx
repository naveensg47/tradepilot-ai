import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { session } from './auth/session'
import { StrictMode, useMemo, useSyncExternalStore, useEffect } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'
import App from './App'
import { AuthProvider } from './auth/AuthProvider'
import './index.css'

/**
 * One TanStack Query client for the app. It caches server data and retries failed requests; live
 * updates arrive through the price stream, so cached data never needs refetching on window focus.
 */
const subscribe = session.subscribe.bind(session)
function SessionApp() {
  const generation = useSyncExternalStore(subscribe, () => session.generation)
  const queryClient = useMemo(
    () =>
      new QueryClient({
        defaultOptions: {
          queries: { refetchOnWindowFocus: false, retry: 2 },
        },
      }),
    [generation],
  )
  useEffect(() => () => queryClient.clear(), [queryClient])
  return (
    <QueryClientProvider key={generation} client={queryClient}>
      <BrowserRouter>
        <App />
      </BrowserRouter>
    </QueryClientProvider>
  )
}
createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AuthProvider>
      <SessionApp />
    </AuthProvider>
  </StrictMode>,
)
