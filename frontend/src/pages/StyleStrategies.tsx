import { useQueries, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect } from 'react'
import { fetchInstruments } from '../api/marketApi'
import { fetchTradingMoods, MOOD_KEY } from '../api/moodApi'
import {
  fetchAdopted,
  fetchSearch,
  fetchSearches,
  fetchStrategyHealth,
  fetchStrategyLive,
  fetchStrategyRecords,
} from '../api/researchApi'
import type { StrategySearch, TradingStyle } from '../api/researchTypes'
import { DailyStrategyTest } from '../components/DailyStrategyTest'
import { MarketStrategies } from '../components/MarketStrategies'
import { OwnTradeRecord } from '../components/OwnTradeRecord'
import { StrategySearchBar } from '../components/StrategySearchBar'
import { useAccountChoice } from '../hooks/useAccountChoice'
import { STYLE_HINTS } from '../lib/research'
import { ADOPTED_KEY, HEALTH_KEY, LIVE_KEY, RECORDS_KEY, SEARCHES_KEY } from '../lib/strategyKeys'
import { newestSearchFor } from '../lib/strategySlots'

/**
 * Everything about one trade type and nothing else (ADR-0139): for each market the strategy in use
 * and the ones found in backtests, how our own trades did, then a search for new ones. No AI calls.
 */
export function StyleStrategies({ style }: { style: TradingStyle }) {
  const queryClient = useQueryClient()
  const instruments = useQuery({ queryKey: ['market', 'instruments'], queryFn: fetchInstruments })
  const searches = useQuery({ queryKey: SEARCHES_KEY, queryFn: () => fetchSearches(50) })
  const adopted = useQuery({ queryKey: ADOPTED_KEY, queryFn: fetchAdopted })
  const anyInUse = (adopted.data ?? []).some((a) => a.style === style)
  const health = useQuery({ queryKey: HEALTH_KEY, queryFn: fetchStrategyHealth })
  const live = useQuery({
    queryKey: LIVE_KEY,
    queryFn: fetchStrategyLive,
    refetchInterval: 60_000,
    enabled: anyInUse,
  })
  const choice = useAccountChoice()
  const records = useQuery({
    queryKey: [...RECORDS_KEY, choice.account],
    queryFn: () => fetchStrategyRecords(choice.account),
    enabled: choice.ready,
    refetchInterval: 60_000,
  })
  const symbols = instruments.data?.map((i) => i.symbol) ?? []
  // Strategy trades have the usual size, not that of an A+ setup (ADR-0064, ADR-0143), and never
  // more than the server's own cap, however high the limit in Settings is (ADR-0127).
  const mood = useQuery({ queryKey: MOOD_KEY, queryFn: fetchTradingMoods })
  const riskPct = mood.data ? Number(mood.data.risk.otherSetups) : null

  const latest = searches.data?.[0]
  const running = useQuery({
    queryKey: [...SEARCHES_KEY, latest?.id, 'progress'],
    queryFn: () => fetchSearch(latest?.id as number),
    enabled: latest?.status === 'RUNNING',
    refetchInterval: (q) => (q.state.data && q.state.data.status !== 'RUNNING' ? false : 2000),
  })
  const finished = running.data != null && running.data.status !== 'RUNNING'
  useEffect(() => {
    if (finished) {
      void queryClient.invalidateQueries({ queryKey: SEARCHES_KEY, exact: true })
    }
  }, [finished, queryClient])

  // The daily test searches one market at a time, so each market may have its own newest search.
  const searchOf = (symbol: string) => newestSearchFor(searches.data ?? [], { symbol, style })
  const ids = [
    ...new Set(symbols.map((s) => searchOf(s)?.id).filter((id): id is number => id != null)),
  ]
  const details = useQueries({
    queries: ids.map((id) => ({
      queryKey: [...SEARCHES_KEY, id],
      queryFn: () => fetchSearch(id),
      staleTime: Infinity,
    })),
  })
  const detailOf = (symbol: string): StrategySearch | null | undefined => {
    const search = searchOf(symbol)
    if (!search) {
      return searches.data ? null : undefined
    }
    return details[ids.indexOf(search.id)]?.data
  }
  const failed = [instruments, searches, adopted, records, ...details].some((q) => q.isError)
  const busy = latest?.status === 'RUNNING' && !finished

  return (
    <div className="space-y-6">
      <p className="max-w-3xl text-sm text-slate-300">
        {STYLE_HINTS[style]} Test results are from the newest months, which the search never saw,
        after costs. R is the amount risked on one trade.
      </p>
      {(instruments.isPending || adopted.isPending) && <p className="text-slate-400">Loading…</p>}
      {failed && (
        <p role="alert" className="text-sm text-rose-300">
          Could not load all of your strategies. Reload the page to try again.
        </p>
      )}
      {records.data && <OwnTradeRecord style={style} records={records.data} choice={choice} />}
      {adopted.data && (
        <div className="grid items-start gap-6 xl:grid-cols-2">
          {symbols.map((symbol) => (
            <MarketStrategies
              key={symbol}
              slot={{ symbol, style }}
              adopted={adopted.data}
              search={detailOf(symbol)}
              health={health.data?.latest ?? []}
              live={live.data ?? []}
              riskPct={riskPct}
            />
          ))}
        </div>
      )}
      {symbols.length > 0 && searches.data && (
        <StrategySearchBar
          style={style}
          symbols={symbols}
          latest={latest}
          progress={busy ? (running.data?.progress ?? 'Starting') : null}
          onStarted={() => {
            void queryClient.invalidateQueries({ queryKey: SEARCHES_KEY, exact: true })
          }}
        />
      )}
      {anyInUse && (
        <DailyStrategyTest
          actions={(health.data?.actions ?? []).filter((a) => a.style === style)}
        />
      )}
      <p className="max-w-3xl text-xs text-slate-400">
        On the testnet, strategies trade without asking the AI. With the real account the AI must
        agree before each trade. Each market runs one trade at a time, so an open trade holds back
        the others there.
      </p>
    </div>
  )
}
