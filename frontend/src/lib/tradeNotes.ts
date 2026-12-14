/** Query key prefix of the notes on the Trades list (ADR-0056). */
export const TRADE_NOTES_KEY = ['journal', 'notes'] as const

/** Tags offered with one tap; any other tag can be typed. */
export const SUGGESTED_TAGS = ['news', 'late-entry', 'stop-too-tight', 'good-exit', 'chop'] as const

/** Splits typed tags ("news, late entry") into clean labels, the same way the server does. */
export function parseTags(text: string): string[] {
  const out: string[] = []
  for (const raw of text.split(',')) {
    const tag = raw.trim().toLowerCase().replace(/\s+/g, '-')
    if (tag && !out.includes(tag)) out.push(tag)
  }
  return out
}
