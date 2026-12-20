"""Paired price improvement versus selection effects. Research only."""
import csv
import sys
from decimal import Decimal as D, ROUND_CEILING, ROUND_FLOOR
from sweep_timing import net, opportunities


def limit_price(symbol, side, close):
    tick = D('0.01') if symbol == 'XAUTUSD' else D('0.5')
    cost = -net(symbol, side, close, close, 1)
    raw = D(str(close)) - side * D(str(cost))
    rounding = ROUND_FLOOR if side == 1 else ROUND_CEILING
    return (raw/tick).to_integral_value(rounding=rounding)*tick, tick


def filled(side, path, price, through):
    return any(side * (price - D(str(bar[2 if side == 1 else 1]))) >= through
               for bar in path[:3])


def summarize(symbol, rows, stress, ticks):
    kept, missed, alternative = [], [], []
    for side, signal, path in filter(None, rows):
        price, tick = limit_price(symbol, side, signal[3])
        end = path[-1][3]
        base = net(symbol, side, path[0][0], end, stress)
        if price > 0 and filled(side, path, price, ticks*tick):
            kept.append(base)
            alternative.append(net(symbol, side, float(price), end, stress))
        else:
            missed.append(base)
    n = len(kept) + len(missed)

    def avg(values, count):
        return round(sum(values)/count, 6) if count else ''

    # Both contributions use the full denominator, including unfunded misses.
    pricing = sum(alternative) - sum(kept)
    return (len(rows)-n, n, len(kept), sum(x > 0 for x in missed),
            avg(kept + missed, n), avg(alternative, n),
            avg(kept, len(kept)), avg(missed, len(missed)), avg(alternative, len(kept)),
            avg([pricing], n), avg([-sum(missed)], n))


if __name__ == '__main__':
    writer = csv.writer(sys.stdout, lineterminator='\n')
    writer.writerow(('symbol,month,cost,ticks,cut,pairs,fills,missed_wins,baseline,limit,'
                     'base_kept,base_missed,per_fill,pricing,selection').split(','))
    for (symbol, month), rows in opportunities(sys.stdin):
        for stress in (1, 1.5):
            for ticks in (1, 2):
                writer.writerow((symbol, month, stress, ticks,
                                 *summarize(symbol, rows, stress, ticks)))
