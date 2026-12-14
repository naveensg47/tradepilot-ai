import { getAuthJson, requestJson } from './http'

const TWO_FACTOR_API = '/api/v1/auth/two-factor'

/** Two-step sign-in state for Settings › Security (ADR-0054). */
export interface TwoFactorStatus {
  /** False when the server has no TRADEPILOT_ENCRYPTION_KEY, so it cannot be switched on. */
  available: boolean
  /** Whether sign-in asks for a code. */
  enabled: boolean
  /** Unused recovery codes. */
  recoveryCodesLeft: number
}

/** What the authenticator app needs: the secret, or the link inside the QR code. */
export interface TwoFactorSetup {
  /** Base32 secret, for typing into the app by hand. */
  secret: string
  /** otpauth:// link the QR code encodes. */
  otpauthUri: string
}

/** Reads whether two-step sign-in is available and on. */
export function fetchTwoFactor(): Promise<TwoFactorStatus> {
  return getAuthJson<TwoFactorStatus>(TWO_FACTOR_API)
}

/** Starts setup: a new secret. Nothing changes at sign-in until {@link enableTwoFactor}. */
export function startTwoFactorSetup(): Promise<TwoFactorSetup> {
  return requestJson<TwoFactorSetup>(`${TWO_FACTOR_API}/setup`, { method: 'POST', auth: true })
}

/**
 * Confirms the first code and switches it on.
 *
 * @param code six digits from the app
 * @returns the recovery codes, shown once
 */
export async function enableTwoFactor(code: string): Promise<string[]> {
  const body = await requestJson<{ recoveryCodes: string[] }>(`${TWO_FACTOR_API}/enable`, {
    method: 'POST',
    auth: true,
    body: { code: code.trim() },
  })
  return body.recoveryCodes
}

/**
 * Switches it off; needs the password and a current or recovery code.
 *
 * @param password the account password
 * @param code current app code or a recovery code
 */
export function disableTwoFactor(password: string, code: string): Promise<void> {
  return requestJson<void>(`${TWO_FACTOR_API}/disable`, {
    method: 'POST',
    auth: true,
    body: { password, code: code.trim() },
  })
}
