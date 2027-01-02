import { getAuthJson } from './http'

/** A story many publishers write about (ADR-0212). */
export interface NewsStory {
  topic: string
  headline: { title: string; source: string; url: string | null; publishedAt: string }
  publishers: number
  firstAt: string
}

/** Markets that trade longer than others. */
export type WorldMarket = 'US_SHARES' | 'OIL' | 'GOLD_TOKEN' | 'BITCOIN'

/** A market that is shut now, and what the others did since its close. */
export interface ShutMarket {
  market: { key: string; name: string; closedAt: string; opensAt: string }
  /** Moves in percent; `trading` is false when that market is shut itself. */
  moves: { market: WorldMarket; percent: number; trading: boolean }[]
  /** Where it is likely to open; null when nothing reliable can be said now. */
  opening: {
    side: 'HIGHER' | 'LOWER' | 'UNCLEAR'
    percent: number
    right: number
    judged: number
  } | null
  /** When US share futures trade again, which makes an answer possible. */
  clearerAt: string | null
}

/** GET /api/v1/market/closed-news. */
export interface ClosedNews {
  since: string
  stories: NewsStory[]
  shut: ShutMarket[]
}

/**
 * Big stories and the shut markets.
 *
 * @param markets keys of the markets to ask about
 */
export function fetchClosedNews(markets: readonly string[]): Promise<ClosedNews> {
  return getAuthJson<ClosedNews>(`/api/v1/market/closed-news?markets=${markets.join(',')}`)
}
