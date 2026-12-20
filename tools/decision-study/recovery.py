"""Aggregate explicit AI declines from judgment-pairs.sql role_paths. No execution."""
import csv
import json
import sys
from decimal import Decimal as D


def reclaim(side, bars, fee):
    fee = D(fee)
    if side not in (-1, 1) or len(bars) != 12 or not fee.is_finite() or fee < 0:
        raise ValueError('Invalid path or cost')
    origin = bars[0][0]
    # Require separate adverse and reclaim closes. Never fill at a decision close.
    adverse = False
    for i, (_, _, _, close) in enumerate(bars[:4]):
        move = side * (close - origin)
        if adverse and move > 0:
            return i + 1, side * (bars[-1][3] - bars[i+1][0]) - fee
        adverse |= move < 0
    return None, D(0)


def review(rows):
    key = None
    excluded = paired = fills = winners = 0
    immediate = retained = recovered = D(0)
    for row in rows:
        current = row['symbol'], D(row['fee'])
        if key and key != current:
            raise ValueError('Mixed symbol or fee')
        key = current
        if not row['side'] or row['ai'] != '0':
            continue
        if not row['bars']:
            excluded += 1
            continue
        path = json.loads(row['bars'], parse_float=D, parse_int=D)
        side = int(row['side'])
        index, net = reclaim(side, path, key[1])
        base = side * (path[-1][3] - path[0][0]) - key[1]
        paired += 1
        immediate += base
        if index is not None:
            fills += 1
            winners += net > 0
            retained += base
            recovered += net
    if not key:
        raise ValueError('No source reads')
    def mean(value, n):
        return round(value / n, 6) if n else None
    return dict(symbol=key[0], fee=key[1], excluded=excluded, pairs=paired,
                fills=fills, wins=winners, immediate=mean(immediate, paired),
                recovery=mean(recovered, paired), recovered_fills=mean(recovered, fills),
                immediate_same_fills=mean(retained, fills))


if __name__ == '__main__':
    print(json.dumps(review(csv.DictReader(sys.stdin)), default=str))
