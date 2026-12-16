import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { useState, useSyncExternalStore, useEffect } from 'react'
import { BrowserRouter } from 'react-router'
import { session } from './auth/session'
import App from './App'

const subscribe = session.subscribe.bind(session)

export function SessionApp() {
  const generation = useSyncExternalStore(subscribe, () => session.generation)
  return <SessionRoutes key={generation} />
}

function SessionRoutes() {
  const [queryClient] = useState(
    () =>
      new QueryClient({
        defaultOptions: { queries: { refetchOnWindowFocus: false, retry: 2 } },
      }),
  )
  useEffect(() => () => queryClient.clear(), [queryClient])
  return (
    <QueryClientProvider client={queryClient}>
      <BrowserRouter>
        <App />
      </BrowserRouter>
    </QueryClientProvider>
  )
}
