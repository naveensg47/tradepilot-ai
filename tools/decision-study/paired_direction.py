"""Local-only historical direction comparison, ADR 0184."""
from collections import Counter
import random
from statistics import fmean
import sys

from accepted import exclusion, load, side
from matched_entry import by_day, prepare, proxy_day


def pair(row, bars, rates):
    prepared = prepare(row, bars, rates)
    if isinstance(prepared, str):
        return prepared
    start, replay = prepared
    ai = replay(start)
    opposite = replay(start, -side(row))
    if ai is None or opposite is None:
        return 'missing path or cutoff'
    return ai, opposite


def summarize(pairs, days):
    if not pairs:
        return {'status': 'no paired entries'}
    nets = [(a[3], b[3]) for a, b in pairs]
    ai, opposite = map(fmean, zip(*nets))
    rng = random.Random(184)
    draws = sorted(fmean(rng.choice(options) for options in nets) for _ in range(9999))
    return dict(entries=len(pairs), ai=ai, random=(ai+opposite)/2, opposite=opposite,
                ai_minus_random=(ai-opposite)/2, ai_minus_opposite=ai-opposite,
                random_range=(draws[249], draws[9749]),
                random_at_least_ai=(1+sum(v >= ai for v in draws))/10000,
                **by_day(days, ((a-b)/2 for a, b in nets)),
                fallback_settlements=sum(a[4]+b[4] for a, b in pairs))


def report(lines):
    rows, bars, rates = load(lines)
    for market in ('BTCUSD', 'XAUTUSD'):
        pairs, days, excluded = [], [], Counter()
        for row in rows[market]:
            result = exclusion(row) or pair(row, bars[market], rates[market])
            if isinstance(result, str):
                excluded[result] += 1
            else:
                pairs.append(result)
                days.append(proxy_day(row))
        print(market, dict(excluded), summarize(pairs, days))


if __name__ == '__main__':
    report(sys.stdin)
