import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { SessionApp } from './SessionApp'
import { AuthProvider } from './auth/AuthProvider'
import './index.css'

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AuthProvider>
      <SessionApp />
    </AuthProvider>
  </StrictMode>,
)
