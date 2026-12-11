import type { BigPictureTrend } from '../api/insightsTypes'
import { BIG_PICTURE_LABELS, BIG_PICTURE_MEANING, plainFrames } from '../lib/bigPicture'

const COLOURS: Readonly<Record<BigPictureTrend, string>> = {
  UP: 'border-emerald-500/40 bg-emerald-500/10 text-emerald-300',
  DOWN: 'border-rose-500/40 bg-rose-500/10 text-rose-300',
  MIXED: 'border-slate-600 bg-slate-700/30 text-slate-300',
}

const ARROWS: Readonly<Record<BigPictureTrend, string>> = { UP: '↑', DOWN: '↓', MIXED: '↔' }

/**
 * "Big picture: up / down / mixed" (ADR-0033): which way the 1 hour and 4 hour charts go. Scalps
 * only trade with it. Hovering shows each chart's trend and what it means.
 */
export function BigPictureBadge({
  trend,
  detail,
}: {
  trend: BigPictureTrend | null | undefined
  /** Each size's trend, for example "1h up, 4h down". */
  detail?: string | null
}) {
  if (!trend) {
    return null
  }
  const frames = plainFrames(detail)
  return (
    <span
      className={`inline-flex items-center gap-1 rounded-full border px-2 py-0.5 text-xs font-medium ${COLOURS[trend]}`}
      title={`${frames ? `${frames}. ` : ''}${BIG_PICTURE_MEANING[trend]}`}
      data-testid="big-picture"
    >
      <span aria-hidden="true">{ARROWS[trend]}</span>
      {BIG_PICTURE_LABELS[trend]}
    </span>
  )
}
