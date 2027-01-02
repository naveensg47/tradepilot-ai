import { useQuery } from '@tanstack/react-query'
import { Link, useParams } from 'react-router'
import { ApiError } from '../api/http'
import { fetchIndexTradeFilm } from '../api/tradeFilmApi'
import type { IndexTradeFilm } from '../api/tradeFilmTypes'
import { Plan } from '../components/indexes/TradeRow'
import { TradeFilmPlayer } from '../components/TradeFilmPlayer'
import { WorkspaceTitle } from '../components/Workspace'
import { indexName, signedRupees } from '../lib/indexes'
import { moneyTone } from '../lib/money'
import { filmedIndexTrade, indexSteps } from '../lib/tradeFilm'
import { TRADE_TYPE_LABELS } from '../lib/tradeTypes'
import { useMemo } from 'react'

/** One ended Nifty or Sensex paper trade, played back (/zerodha/trades/:tradeId, ADR-0206). */
export function IndexTradePage() {
  const { tradeId = '' } = useParams()
  const film = useQuery({
    queryKey: ['indexes', 'film', tradeId],
    queryFn: () => fetchIndexTradeFilm(tradeId),
    staleTime: Infinity,
    retry: (count, error) => !(error instanceof ApiError) && count < 2,
  })
  const t = film.data?.trade
  return (
    <div className="space-y-5">
      <WorkspaceTitle
        area="Zerodha"
        title={t ? `${indexName(t.market)} ${TRADE_TYPE_LABELS[t.type].toLowerCase()}` : 'Trade'}
      >
        <Link to="/zerodha/trades" className="desk-link">
          All trades
        </Link>
      </WorkspaceTitle>
      {film.isPending && <p className="text-slate-400">Loading the trade and its prices…</p>}
      {film.isError && (
        <p role="alert" className="text-rose-300">
          {film.error instanceof Error ? film.error.message : 'Could not load this trade.'}
        </p>
      )}
      {film.data && <Film film={film.data} />}
    </div>
  )
}

/** The player and the plan under it. */
function Film({ film }: { film: IndexTradeFilm }) {
  const trade = useMemo(() => filmedIndexTrade(film.trade), [film])
  const steps = useMemo(() => indexSteps(film.trade), [film])
  const t = film.trade
  return (
    <>
      <section aria-label="Playback" className="surface space-y-4 p-4">
        <p className="text-sm text-slate-400">
          Result after charges:{' '}
          <span className={`text-lg font-semibold tabular-nums ${moneyTone(t.netRupees)}`}>
            {signedRupees(t.netRupees)}
          </span>
        </p>
        {trade && film.candles.length > 0 ? (
          <TradeFilmPlayer film={film} steps={steps} trade={trade} title={indexName(t.market)} />
        ) : (
          <p className="text-sm text-slate-400">
            The prices of this trade are not available now, so it cannot be played back.
          </p>
        )}
      </section>
      <section aria-label="The plan" className="surface p-4">
        <h2 className="card-title px-2">The plan</h2>
        <Plan trade={t} />
      </section>
    </>
  )
}
