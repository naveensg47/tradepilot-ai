"""D1 + D5. Account for every original level rejection before aggregating D2."""
import json
import math
import random
from collections import Counter, defaultdict
from statistics import fmean

from direction_study import DAY, HOUR, costs, funding, history
from level_accuracy import START, END, day_test, query
from opportunity_rank import trend
from rejection import category, records


def candles(symbol):
    """Use the application's closed five-minute candles and archived funding rates."""
    assert symbol in ('BTCUSD', 'XAUTUSD')
    rows = query(f"""COPY (SELECT extract(epoch FROM open_time)::bigint,open,high,low,close
        FROM candle WHERE symbol='{symbol}' AND timeframe='5m'
        AND open_time>=to_timestamp({START-51*DAY}) AND open_time<to_timestamp({END})
        ORDER BY open_time) TO STDOUT WITH CSV;""")
    bars = {}
    for stamp, *prices in rows:
        t = int(stamp)
        op, hi, lo, close = map(float,prices)
        if t % 300 or t in bars or not 0 < lo <= min(op,close) <= max(op,close) <= hi < math.inf:
            raise ValueError('bad candle')
        bars[t] = op,hi,lo,close
    return bars, history(symbol, START, END)[1]


def kind(row, side, level):
    """No nearest-price guess when the actual setup target has no unique chart label."""
    levels = row['levels_above' if side == 1 else 'levels_below'] or []
    matches = {item['kind'] for item in levels if item.get('kind') and item.get('price') == level}
    return next(iter(matches)) if len(matches) == 1 else 'ambiguous' if matches else 'unknown'


def pnl(symbol, bars, rates, start, end, side):
    """Charge only settlements after the actual simulated open through the last close."""
    _, taker, loss, _ = costs(symbol, 1)
    fill = bars[start][0] + side*loss
    exit_price = bars[end-300][3] - side*loss
    paid, count, fallback = funding(rates, start, end, fill, side)
    fees = taker*(fill+exit_price)
    return side*(exit_price-fill)-fees-paid, fees, paid, count, fallback


def evaluate(row, bars, rates):
    """A close beyond the barrier must precede the continuation fill by one bar index."""
    side = {'LONG':1, 'SHORT':-1}.get(row['setup_direction'])
    level = row['setup_target']
    if not side or not level or not row['price'] or side*(level-row['price']) <= 0 or level <= 0:
        return 'missing or invalid setup'
    close, decided = int(row['boundary']), row['decided']
    start = (int(decided//300)+1)*300
    end = start+HOUR
    if decided < close or end > END:
        return 'timing or cutoff'
    if close-300 not in bars or abs(bars[close-300][3]-row['price']) > 1e-8:
        return 'unverified close'
    if any(t not in bars for t in range(start,end,300)):
        return 'incomplete path'
    if side*(level-bars[start][0]) <= 0:
        return 'already through'
    symbol = row['symbol']
    path = range(start,end,300)
    touch = any(side*(bars[t][1 if side == 1 else 2]-level) >= 0 for t in path)
    entry = next((t+300 for t in path if side*(bars[t][3]-level)>0), None)
    after = pnl(symbol,bars,rates,entry,end,side) if entry and entry < end else None
    return dict(side=side, kind=kind(row,side,level), decision=decided, end=end,
                touched=touch, entry=entry, after=after, immediate=pnl(symbol,bars,rates,start,end,side))


def metrics(rows):
    """Report counts and the full denominator, including zero for no continuation."""
    after = [r['after'] for r in rows if r['after']]
    def mean(values):
        return round(fmean(values),4) if values else None
    return dict(n=len(rows), reached=sum(r['touched'] for r in rows),
                broke=sum(r['entry'] is not None for r in rows), entered=len(after),
                positive=sum(x[0]>0 for x in after),
                immediate=mean([r['immediate'][0] for r in rows]),
                continuation=mean([x[0] for x in after]),
                per_opportunity=mean([r['after'][0] if r['after'] else 0 for r in rows]),
                fees=mean([x[1] for x in after]), funding=mean([x[2] for x in after]),
                settlements=sum(x[3] for x in after), fallback=sum(x[4] for x in after))


def controls(symbol, bars, rates, rows):
    """Match week, side, trend and remaining duration. Keep zero abstentions fixed."""
    cache, effects, pools = {}, defaultdict(float), []
    total = 0
    for row in rows:
        if not row['after']:
            continue
        entry = row['entry']
        span = row['end']-entry
        side = row['side']
        week = ((entry//DAY+3)//7*7-3)*DAY
        try:
            direction = trend(entry,bars)
        except KeyError:
            return dict(screen=False, reason='unknown entry trend')
        key = week, side, span, direction
        if key not in cache:
            samples = []
            for t in range(max(START,week), min(week+7*DAY,END-span+1), 300):
                if any(k not in bars for k in range(t,t+span,300)):
                    continue
                try:
                    if trend(t,bars) == direction:
                        samples.append(pnl(symbol,bars,rates,t,t+span,side)[0])
                except KeyError:
                    continue
            cache[key] = samples
        if len(cache[key]) < 2:
            return dict(screen=False, reason='no random alternatives')
        pools.append(cache[key])
        value = row['after'][0]
        total += value
        effects[int(row['decision']//DAY)] += value-fmean(cache[key])
    if not pools:
        return dict(screen=False,reason='no continuation')
    days, day_p = day_test(effects)
    rng = random.Random(180)
    random_p = (1+sum(math.fsum(rng.choice(p) for p in pools)>=total-1e-9
                      for _ in range(9999)))/10000
    expected = math.fsum(fmean(p) for p in pools)
    return dict(random_per_opportunity=expected/len(rows), days=days, day_p=day_p,
                random_p=random_p,screen=(len(pools)>=30 and days>=8 and
                total>max(0,expected) and max(day_p,random_p)<=.0125))


def report(symbol, rows, bars, rates):
    """Preserve C1's denominator. D2 is descriptive on all usable rows."""
    excluded, kinds, hours, all_rows = Counter(), defaultdict(list), {}, []
    for row in sorted(rows,key=lambda x:x['decided']):
        if category(row) != 'no recorded AI' or row['risk_detail'] != 'nearby level':
            continue
        result = evaluate(row,bars,rates)
        if isinstance(result,str):
            excluded[result] += 1
            continue
        all_rows.append(result)
        kinds[result['kind']].append(result)
        hours.setdefault(int(row['decided']//HOUR),result)
    first = list(hours.values())
    count = len(all_rows)+sum(excluded.values())
    if count != {'BTCUSD':291,'XAUTUSD':234}[symbol]:
        raise ValueError('C1 cohort count changed. Check the snapshot before interpreting.')
    return dict(raw=count, excluded=excluded, all=metrics(all_rows), first=metrics(first),
                controls=controls(symbol,bars,rates,first),
                breakdown={k:metrics(v) for k,v in sorted(kinds.items())})


if __name__ == '__main__':
    reads, _ = records()
    for market in ('BTCUSD','XAUTUSD'):
        print(market, json.dumps(report(market,reads[market],*candles(market))))
