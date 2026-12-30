"""B4 — compare a registered volatility target with 200 points at identical BTC entries."""
from direction_study import HOUR, costs, funding, run


def volatility(t, bars, side):
    """Last fourteen hourly true ranges from five-minute candles, before the decision."""
    ranges = []
    for end in range(t, t - 14 * HOUR, -HOUR):
        start = end - HOUR
        previous = bars[start - 300][3]
        hour = [bars[k] for k in range(start, end, 300)]
        high = max(b[1] for b in hour)
        low = min(b[2] for b in hour)
        ranges.append(max(previous, high) - min(previous, low))
    atr = sum(ranges) / 14
    if atr <= 0:
        raise ValueError('zero hourly range')
    return 2 * atr > 200, ((atr, 200), (atr, 2 * atr))


def bracket(symbol, rates, t, path, side, arm):
    """Distances measured from the executable entry. Pessimistic same-candle ordering."""
    atr, distance = arm
    maker, taker, loss, tick = costs(symbol, 1)
    fill = path[0][0] + side * loss
    target, stop = fill + side * distance, fill - side * atr
    exit_price, rate = path[-1][3] - side * loss, taker
    for i, (op, high, low, _) in enumerate(path, 1):
        best, worst = (high, low) if side == 1 else (low, high)
        if side * (worst - stop) <= 0:
            exit_price = (op if side * (op - stop) < 0 else stop) - side * (loss + .05 * atr)
            break
        if side * (best - target) >= tick:
            exit_price, rate = target, maker
            break
    paid, n, fallback = funding(rates, t + 300, t + (i + 1) * 300, fill, side)
    fees = taker * fill + rate * exit_price
    return side * (exit_price - fill) - fees - paid, fees, paid, n, fallback


if __name__ == '__main__':
    run(volatility, ['BTCUSD'], bracket)
