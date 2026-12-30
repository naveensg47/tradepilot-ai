"""B6: reconstruct offline preparation beside a recorded AI verdict, with no model calls."""
import argparse
import csv
import json
import subprocess
from collections import Counter
from datetime import datetime, timezone

from bitcoin_target import volatility
from countertrend import sweep
from direction_study import HOUR, SPLIT, END, DEV, alignment, history
from gold_pullback import pullback
from opportunity_rank import ranking, trend


def decisions():
    """Read only scheduled model rows on the historical replay interval, without user data."""
    sql = f"""
    BEGIN READ ONLY;
    COPY (
      WITH calls AS (
        SELECT a.id, symbol, timeframe, candle_open_time AS opened, decided_at,
               CASE timeframe WHEN '5m' THEN 300 WHEN '15m' THEN 900 WHEN '1h' THEN 3600 END seconds,
               CASE WHEN ai_judgement->>'trade'='false' THEN 'declined'
                    WHEN ai_judgement->>'trade'='true'
                     AND ai_judgement->>'direction' IN ('LONG','SHORT')
                    THEN ai_judgement->>'direction' ELSE 'unknown' END verdict
        FROM analysis_run a
        WHERE symbol IN ('BTCUSD','XAUTUSD') AND ai_model IS NOT NULL
        AND decided_at >= to_timestamp({SPLIT}) AND decided_at < to_timestamp({END})
        AND NOT EXISTS (SELECT FROM ready_trade r WHERE r.fired_decision_id=a.id)
      )
      SELECT symbol,timeframe,extract(epoch FROM opened)::bigint+seconds,verdict
      FROM calls WHERE mod(extract(epoch FROM opened),seconds)=0
        AND extract(epoch FROM opened)+seconds BETWEEN {SPLIT} AND extract(epoch FROM decided_at)
      ORDER BY opened, id
    ) TO STDOUT WITH CSV;
    ROLLBACK;
    """
    raw = subprocess.run(['psql','-XqAt','-v','ON_ERROR_STOP=1'], input=sql,
                         check=True, capture_output=True, text=True).stdout
    return list(csv.reader(raw.splitlines()))


def prepare(symbol, t, bars, rank):
    """Only completed hourly information. No verdict, future path or account is an input."""
    side = trend(t, bars)
    fields = dict(trend='LONG' if side == 1 else 'SHORT', aligned=alignment(t, bars, side)[0],
                  failed_extreme=sweep(t, bars, side)[0], percentile=rank(t, bars))
    fields['upper_quartile'] = fields['percentile'] >= .75
    if symbol == 'BTCUSD':
        fields['twice_range_above_200'] = volatility(t, bars, side)[0]
    elif symbol == 'XAUTUSD':
        fields['gold_reclaim'] = pullback(t, bars, side)[0]
    else:
        raise ValueError('unsupported market')
    return fields


def snapshot(symbol, rows, bars):
    """Build once per decision hour. Join the recorded response only after preparation."""
    rank = ranking(symbol)
    cache = {}
    for market, frame, timestamp, verdict in rows:
        close = int(timestamp)
        if market != symbol or not SPLIT <= close < END:
            continue
        t = close // HOUR * HOUR
        if t not in cache:
            try:
                cache[t] = prepare(symbol, t, bars, rank)
            except KeyError:
                cache[t] = None
        yield dict(market=symbol, frame=frame, close=datetime.fromtimestamp(close, timezone.utc).isoformat(),
                   feature_hour=t, context=cache[t], recorded=verdict, mode='offline')


def summarize(items):
    """Measure context availability and agreement only. Repeated hours are not independent."""
    counts, hours = Counter(), set()
    for item in items:
        counts['calls'] += 1
        context = item['context']
        if context is None:
            counts['missing'] += 1
            continue
        counts['covered'] += 1
        hours.add(item['feature_hour'])
        verdict = item['recorded']
        key = ('along' if verdict == context['trend'] else 'against') if verdict in ('LONG','SHORT') else verdict
        counts[key] += 1
        for field, value in context.items():
            if value is True:
                counts[field, key] += 1
    return {'distinct_hours': len(hours), **{
        '/'.join(k) if isinstance(k, tuple) else k: v for k, v in counts.items()}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--details', action='store_true', help='private per-decision JSON')
    args = parser.parse_args()
    rows = decisions()
    for market in DEV:
        bars, _ = history(market, SPLIT, END)
        items = list(snapshot(market, rows, bars))
        if args.details:
            for item in items:
                print(json.dumps(item))
        else:
            print(market, json.dumps(summarize(items), sort_keys=True))


if __name__ == '__main__':
    main()
