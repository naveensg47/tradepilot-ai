import type { SizeByResults, SizeByResultsRow } from '../api/sizeByResultsTypes'
import { assetName } from './decisions'

const STYLE_WORDS: Record<SizeByResultsRow['style'], string> = {
  SCALP: 'scalps',
  INTRADAY: 'intraday trades',
  SWING: 'swings',
}

/** One smaller group on Home: what trades smaller, and the results behind it. */
export interface SmallerGroup {
  key: string
  title: string
  text: string
}

/**
 * The markets and trade types that trade smaller now, in plain words. Types of one market that rest
 * on the same trades share a line, for example "Bitcoin trades at half size".
 *
 * @param view the backend's answer
 */
export function smallerGroups(view: SizeByResults | undefined): SmallerGroup[] {
  if (!view?.enabled) {
    return []
  }
  const groups = new Map<string, SizeByResultsRow[]>()
  for (const row of view.rows.filter((r) => Number(r.share) < 1)) {
    const key = row.basis === 'MARKET' ? row.symbol : `${row.symbol}-${row.style}`
    groups.set(key, [...(groups.get(key) ?? []), row])
  }
  return [...groups].map(([key, rows]) => {
    const [row] = rows
    const all = rows.length === view.rows.filter((r) => r.symbol === row.symbol).length
    const what = all ? 'trades' : joined(rows.map((r) => STYLE_WORDS[r.style]))
    return {
      key,
      title: `${assetName(row.symbol)} ${what} at ${sizeWords(Number(row.share))}`,
      text: `${row.winners} of the last ${row.trades} made money, and together they ${
        Number(row.averageR) < 0 ? 'lost after fees' : 'have not recovered enough yet'
      }. Full size returns when results recover.`,
    }
  })
}

/** "half size", or a percentage when the share is set differently. */
function sizeWords(share: number): string {
  return share === 0.5 ? 'half size' : `${Math.round(share * 100)}% size`
}

/** "a", "a and b", "a, b and c". */
function joined(words: string[]): string {
  return words.length < 2
    ? words.join('')
    : `${words.slice(0, -1).join(', ')} and ${words[words.length - 1]}`
}
