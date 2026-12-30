"""B5 — one registered, rolling, instrument-local quality percentile."""
import math
from collections import deque

from countertrend import run
from direction_study import HOUR, DAY, costs


def trend(t, bars):
    """Daily direction as it was at the decision, independent of later trend changes."""
    midnight = t // DAY * DAY
    mean = math.fsum(bars[midnight - i*DAY - 300][3] for i in range(50)) / 50
    close = bars[t-300][3]
    if close == mean:
        raise KeyError('no trend')
    return 1 if close > mean else -1


def efficiency(symbol, t, bars):
    """Directional displacement after expected round-trip friction per point travelled."""
    closes = [bars[t-i*HOUR-300][3] for i in range(6, -1, -1)]
    distance = math.fsum(abs(b-a) for a, b in zip(closes, closes[1:]))
    if not distance:
        raise KeyError('flat path')
    _, taker, loss, _ = costs(symbol, 1)
    friction = 2 * (loss + closes[-1] * taker)
    return (trend(t, bars) * (closes[-1] - closes[0]) - friction) / distance


def ranking(symbol):
    """One bounded cache per instrument and history. A gap invalidates the full reference."""
    cache = {}
    order = deque()

    def value(t, bars):
        if t not in cache:
            cache[t] = efficiency(symbol, t, bars)
            order.append(t)
            if len(order) > 169:
                del cache[order.popleft()]
        return cache[t]

    def percentile(t, bars):
        previous = [value(t-i*HOUR, bars) for i in range(168, 0, -1)]
        current = value(t, bars)
        return (sum(x < current for x in previous) + previous.count(current)/2) / 168

    return percentile


def make_rule(symbol):
    """Use a single fixed threshold for the entire study."""
    percentile = ranking(symbol)

    def upper_quartile(t, bars, side):
        return percentile(t, bars) >= .75, (None,)
    return upper_quartile


if __name__ == '__main__':
    run(make_rule)
