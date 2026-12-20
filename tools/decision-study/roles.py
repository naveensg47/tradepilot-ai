"""Stream local judgment-pairs role paths. Only print aggregate results."""
import csv
import json
import sys
from collections import Counter
from decimal import Decimal as D


def inside(side, price, stop, target):
    return (price - stop) * side > 0 and (target - price) * side > 0


def advised(row, bars, side, ai, base, fee):
    if not side:
        return 'no_setup', base
    start = 0
    if row['trigger_price']:
        trigger, anchor, stop, target, lifetime = (
            D(row[k]) for k in ('trigger_price', 'price_at_arming', 'stop_price',
                                'target1_price', 'lifetime'))
        if not inside(side, trigger, stop, target) or trigger == anchor:
            return 'invalid_plan', base
        for i, (_, high, low, close) in enumerate(bars[:-1]):
            if (i+1)*300 >= lifetime:
                break
            if not all(inside(side, p, stop, target) for p in (high, low)):
                return 'invalidated', D(0)
            if (close-trigger)*(trigger-anchor) >= 0:
                start = i+1
                break
        if not start:
            return 'unfilled', D(0)
        source = 'armed'
    elif ai == side and row['stop'] and row['target']:
        stop, target = D(row['stop']), D(row['target'])
        source = 'direct'
    else:
        return 'fallback', base

    entry = bars[start][0]
    if not inside(side, entry, stop, target):
        return 'gap', D(0)
    exit_price = bars[-1][-1]
    for opening, high, low, _ in bars[start:]:
        adverse, favorable = (low, high) if side == 1 else (high, low)
        if side*(adverse-stop) <= 0:
            exit_price = opening if side*(opening-stop) < 0 else stop
            break
        if side*(favorable-target) >= 0:
            exit_price = target
            break
    return source, side*(exit_price-entry)-fee


def summary(rows):
    totals, fills, coverage = Counter(), Counter(), Counter()
    key = None
    for r in rows:
        current = r['symbol'], D(r['fee'])
        if key is not None and key != current:
            raise ValueError('One symbol and cost per report')
        key = current
        if not r['bars']:
            coverage['excluded'] += 1
            continue
        bars = json.loads(r['bars'], parse_int=D, parse_float=D)
        if len(bars) != 12:
            raise ValueError('Expected twelve complete bars')
        side, ai, fee = int(r['side'] or 0), int(r['ai']), key[1]
        move = bars[-1][-1]-bars[0][0]
        base = side*move-fee if side else D(0)
        source, alt = advised(r, bars, side, ai, base, fee)
        coverage[source] += 1
        coverage['scored'] += 1
        for policy, taken, value in (
            ('technical', side, base), ('ai', ai, ai*move-fee if ai else D(0)),
            ('veto', side and ai == side, base if ai == side else D(0)),
            ('advisory', source in ('direct','armed','fallback','invalid_plan'), alt)):
            totals[policy] += value
            fills[policy] += int(bool(taken))
    if not coverage['scored']:
        raise ValueError('No complete paths')
    return dict(symbol=key[0], cost=str(key[1]), coverage=dict(coverage), fills=dict(fills),
                mean_points={k: str(round(v/coverage['scored'], 6)) for k,v in totals.items()})


if __name__ == '__main__':
    print(json.dumps(summary(csv.DictReader(sys.stdin)), indent=2))
