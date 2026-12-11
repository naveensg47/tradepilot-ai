import type { BigPictureTrend } from '../api/insightsTypes'
import type { BigPictureReading } from '../api/signalsTypes'

/** The badge text per trend (ADR-0033). */
export const BIG_PICTURE_LABELS: Readonly<Record<BigPictureTrend, string>> = {
  UP: 'Big picture: up',
  DOWN: 'Big picture: down',
  MIXED: 'Big picture: mixed',
}

/** One plain sentence on what the trend means for a scalp. */
export const BIG_PICTURE_MEANING: Readonly<Record<BigPictureTrend, string>> = {
  UP: 'The 1 hour and 4 hour charts are both rising, so scalps may only buy.',
  DOWN: 'The 1 hour and 4 hour charts are both falling, so scalps may only sell.',
  MIXED: 'The 1 hour and 4 hour charts do not agree, so scalps wait.',
}

/** Plain names of the bigger candle sizes. */
const SIZE_NAMES: Readonly<Record<string, string>> = {
  '1h': '1 hour',
  '4h': '4 hours',
  '1d': '1 day',
}

/**
 * Each size's trend in plain words, for example "1 hour up, 4 hours down".
 *
 * @param detail the backend's short line, for example "1h up, 4h down"
 */
export function plainFrames(detail: string | null | undefined): string | null {
  if (!detail) {
    return null
  }
  return detail
    .split(', ')
    .map((part) => {
      const [size, trend] = part.split(' ')
      return `${SIZE_NAMES[size] ?? size} ${trend ?? ''}`.trim()
    })
    .join(', ')
}

/**
 * The backend's short line from a full reading, for example "1h up, 4h down".
 *
 * @param reading the big picture
 */
export function framesLine(reading: BigPictureReading): string {
  return reading.frames.map((f) => `${f.timeframe} ${f.trend.toLowerCase()}`).join(', ')
}
