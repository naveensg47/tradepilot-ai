"""Offline five-minute sweep study. Input is the headerless ADR 0101 candle file."""
import csv
import math
import sys
from collections import defaultdict
from datetime import datetime, timezone


def entries(side, signal, path):
    # Pullback limit at signal body midpoint, good for three bars.
    level = (signal[0] + signal[3]) / 2
    limit = None
    for opening, high, low, _ in path[:3]:
        if (low <= level if side > 0 else high >= level):
            limit = min(opening, level) if side > 0 else max(opening, level)
            break
    confirmed = side * (path[0][3] - signal[3]) > 0
    return path[0][0], limit, path[1][0] if confirmed else None


def net(symbol, side, price, end, stress):
    if price is None:
        return 0
    gold = symbol == 'XAUTUSD'
    # Two taker fills with tax, one tick slip per leg, spread and one hour funding proxy.
    costs = ((price + end) * (.0001 if gold else .0005) * 1.18
             + (.12 if gold else 2) + price * .0001 / 8)
    return side * (end - price) - stress * costs


def opportunities(lines):
    markets = defaultdict(dict)
    for symbol, ts, *values in csv.reader(lines):
        t = int(ts)
        o, h, l, c = map(float, values[:4])
        if (symbol not in ('BTCUSD', 'XAUTUSD') or t % 300 or t in markets[symbol]
                or not all(map(math.isfinite, [o, h, l, c]))
                or not 0 < l <= min(o, c) <= max(o, c) <= h):
            raise ValueError('Invalid or duplicate candle')
        markets[symbol][t] = o, h, l, c
    groups = defaultdict(list)
    for symbol, bars in markets.items():
        for t in sorted(bars):
            prior = [bars.get(t-i*300) for i in range(1, 21)]
            if None in prior:
                continue
            o, h, l, c = bars[t]
            floor = min(b[2] for b in prior)
            ceiling = max(b[1] for b in prior)
            side = 1 if l < floor < c and c > o else -1 if h > ceiling > c and c < o else 0
            if not side:
                continue
            key = symbol, datetime.fromtimestamp(t, timezone.utc).strftime('%Y-%m')
            path = [bars.get(t+i*300) for i in range(1, 13)]
            groups[key].append(None if None in path else
                               (side, bars[t], path))
    if not groups:
        raise ValueError('No signals')
    return sorted(groups.items())


def replay(lines):
    for (symbol, month), rows in opportunities(lines):
        complete = [(side, entries(side, signal, path), path[-1][3])
                    for side, signal, path in filter(None, rows)]
        for stress in (1, 1.5):
            for i, name in enumerate(('immediate', 'pullback', 'confirmation')):
                filled = [r for r in complete if r[1][i] is not None]
                def avg(rs, j):
                    return round(sum(net(symbol, s, p[j], end, stress)
                                     for s, p, end in rs)/len(rs), 5) if rs else ''
                yield (symbol, month, stress, name, len(rows)-len(complete), len(complete),
                       len(filled), avg(complete, i), avg(filled, i), avg(filled, 0))


if __name__ == '__main__':
    writer = csv.writer(sys.stdout, lineterminator='\n')
    writer.writerow('symbol,month,cost,entry,cut,paired,fills,net_per_pair,net_per_fill,immediate_same_fills'.split(','))
    writer.writerows(replay(sys.stdin))
