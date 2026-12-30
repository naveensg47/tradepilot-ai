"""Private historical entry timing comparison under ADR 0183."""
from collections import Counter, defaultdict
import math
import random
from statistics import fmean
import sys

from accepted import DAY, END, exclusion, load, side
from exit_paths import components, costs, window
from level_accuracy import day_test


def prepare(row, bars, rates):
    """Freeze signal distances before choosing a replay time or direction."""
    start = math.ceil(row['opened']/300)*300
    size = {'5m': 1, '15m': 3, '1h': 12}.get(row['hold_frame'])
    if not size:
        return 'unknown holding frame'
    count = size*24
    symbol, d = row['symbol'], side(row)
    if any(not row[k] or row[k] <= 0 for k in ('entry', 'stop', 'target')):
        return 'missing levels'
    risk = d*(row['entry']-row['stop'])
    reward = d*(row['target']-row['entry'])
    if min(risk, reward) <= 0:
        return 'invalid levels'
    slip = costs(symbol, 1)[2]

    def replay(t, direction=d):
        end = t+count*300
        if end > END:
            return None
        history = window(bars, t-4500, 15+count)
        if not history:
            return None
        atr = fmean(max(x[3], y[1])-min(x[3], y[2])
                    for x, y in zip(history[:14], history[1:15]))
        fill = bars[t][0]+direction*slip
        gross, fees, carry, _, fallback = components(
            symbol, bars, rates, t, end, direction, atr,
            fill-direction*risk, fill+direction*reward)
        return gross, fees, carry, gross-fees-carry, fallback

    return start, replay


def match(row, bars, rates):
    prepared = prepare(row, bars, rates)
    if isinstance(prepared, str):
        return prepared
    start, replay = prepared
    day = start//DAY*DAY
    candidates = {t: value for t in range(day, day+DAY, 300)
                  if (value := replay(t)) is not None}
    if start not in candidates:
        return 'missing path or cutoff'
    if len(candidates) < 2:
        return 'no alternative time'
    return candidates[start], list(candidates.values())


def by_day(days, effects):
    """Trades of one day share its price move, so test whole days, not single trades."""
    totals = defaultdict(float)
    for day, effect in zip(days, effects):
        totals[day] += effect
    informative, p = day_test(totals)
    return dict(days=informative, whole_day_p=p)


def proxy_day(row):
    return math.ceil(row['opened']/300)*300//DAY


def summarize(pairs, days):
    if not pairs:
        return {'status': 'no matched entries'}
    observations, pools = zip(*pairs)
    rng = random.Random(182)
    draws = sorted(fmean(rng.choice(pool)[3] for pool in pools) for _ in range(9999))
    actual = list(map(fmean, zip(*observations)))
    control = list(map(fmean, zip(*(list(map(fmean, zip(*pool))) for pool in pools))))
    fields = ('gross_after_slippage', 'fees', 'funding', 'net', 'fallback_settlements')
    return dict(matched=len(pairs), observed=dict(zip(fields, actual)),
                random=dict(zip(fields, control)), difference=actual[3]-control[3],
                random_range=(draws[249], draws[9749]),
                random_at_least_observed=(1+sum(v >= actual[3] for v in draws))/10000,
                **by_day(days, (own[3]-fmean(x[3] for x in pool) for own, pool in pairs)))


def report(lines):
    rows, bars, rates = load(lines)
    for market in ('BTCUSD', 'XAUTUSD'):
        pairs, days, excluded = [], [], Counter()
        for row in rows[market]:
            result = exclusion(row) or match(row, bars[market], rates[market])
            if isinstance(result, str):
                excluded[result] += 1
            else:
                pairs.append(result)
                days.append(proxy_day(row))
        print(market, dict(excluded), summarize(pairs, days))


if __name__ == '__main__':
    report(sys.stdin)
