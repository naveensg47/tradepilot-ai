"""ADR 0177. Offline only. Query exactly one registered interval per invocation."""
import argparse
import csv
import math
import random
import statistics
import subprocess
from collections import Counter, defaultdict
from datetime import datetime, timezone

from entry_evidence import costs

HOUR = 3600
DAY = 24 * HOUR
DRAWS = 9999


def utc(day):
    return int(datetime.fromisoformat(day).replace(tzinfo=timezone.utc).timestamp())


DEV = {'BTCUSD': utc('2025-03-01'), 'XAUTUSD': utc('2026-06-10')}
SPLIT, END = utc('2026-11-01'), utc('2026-12-27')


def history(symbol, start, end):
    """Use the local research store. Bound both prices and funding at the database."""
    assert symbol in DEV
    sql = f"""
    BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
    COPY (
      SELECT timeframe, extract(epoch from open_time)::bigint, open, high, low, close
      FROM research_candle
      WHERE source='delta:api.india.delta.exchange'
        AND ((symbol='{symbol}' AND timeframe='5m')
        OR (symbol='FUNDING:{symbol}' AND timeframe='1h'))
        AND open_time>=to_timestamp({start - 51 * DAY}) AND open_time<to_timestamp({end})
      ORDER BY open_time,timeframe
    ) TO STDOUT WITH CSV;
    ROLLBACK;
    """
    raw = subprocess.run(['psql', '-XqAt', '-v', 'ON_ERROR_STOP=1'], input=sql,
                         check=True, capture_output=True, text=True).stdout
    bars, rates = {}, {}
    for frame, stamp, *values in csv.reader(raw.splitlines()):
        t = int(stamp)
        if frame == '1h':
            rate = float(values[-1]) / 100
            if t in rates or not math.isfinite(rate) or t % HOUR:
                raise ValueError('invalid funding')
            rates[t] = rate
        else:
            op, hi, lo, close = map(float, values)
            if (t in bars or t % 300 or not 0 < lo <= min(op, close)
                    <= max(op, close) <= hi < math.inf):
                raise ValueError('invalid candle')
            bars[t] = op, hi, lo, close
    if not bars:
        raise ValueError('no research data')
    return bars, rates


def funding(rates, start, end, fill, side):
    """Settlement at the exit boundary counts. Use only completed hourly rates."""
    paid = fallback = settlements = 0
    interval = 8 * HOUR
    for at in range((start // interval + 1) * interval, end + 1, interval):
        settlements += 1
        rate = next((rates[at - age * HOUR] for age in range(1, 17)
                     if at - age * HOUR in rates), None)
        fallback += rate is None
        paid += fill * (.0001 if rate is None else side * rate)
    return paid, settlements, fallback


def outcome(symbol, rates, t, path, side):
    """Market entry and time exit. Return net points, fees, funding and coverage."""
    maker, taker, loss, tick = costs(symbol, 1)
    fill = path[0][0] + side * loss
    exit_price, rate, end = path[-1][3] - side * loss, taker, t + HOUR
    paid, n, fallback = funding(rates, t + 300, end, fill, side)
    fees = taker * fill + rate * exit_price
    return side * (exit_price - fill) - fees - paid, fees, paid, n, fallback


def alignment(t, bars, side):
    """Only completed, UTC-aligned four-hour closes and hourly closes enter B1."""
    boundary = t // (4 * HOUR) * 4 * HOUR
    slow = [bars[boundary - i * 4 * HOUR - 300][3] for i in range(20)]
    fast = [bars[t - i * HOUR - 300][3] for i in range(20)]
    return all(side * (x[0] - math.fsum(x) / len(x)) > 0 for x in (fast, slow)), (None,)


def observations(symbol, start, end, bars, rates, rule, simulator=outcome):
    """One non-overlapping holding window per hour. Controls have the same data requirements."""
    rows, excluded = defaultdict(list), Counter()
    for t in range(start, end, HOUR):
        midnight = t // DAY * DAY
        try:
            daily = [bars[midnight - i * DAY - 300][3] for i in range(50)]
            diff = bars[t - 300][3] - math.fsum(daily) / 50
            if not diff:
                excluded['tie'] += 1
                continue
            side = 1 if diff > 0 else -1
            selected, arms = rule(t, bars, side)
            path = [bars[k] for k in range(t + 300, t + HOUR, 300)]
        except KeyError:
            excluded['gap'] += 1
            continue
        outcomes = [simulator(symbol, rates, t, path, side, arm) if arm is not None else
                    outcome(symbol, rates, t, path, side) for arm in arms]
        week = (t // DAY + 3) // 7
        rows[week, side].append((selected, outcomes))
    return rows, dict(excluded)


def compare(rows):
    """Draw the same number of hours without replacement in each week and trend side."""
    pools, week_effects, chosen = [], defaultdict(float), []
    rng = random.Random(177)
    expected = []
    for (week, side), group in sorted(rows.items()):
        picks = [arms for select, arms in group if select]
        if not picks:
            continue
        chosen.extend(picks)
        n = len(picks)
        for j in range(len(picks[0])):
            if len(expected) <= j:
                expected.append(0.)
            expected[j] += n * statistics.fmean(x[j][0] for _, x in group)
        values = [arms[-1][0] - (arms[0][0] if len(arms) > 1 else 0) for _, arms in group]
        mean = statistics.fmean(values)
        if n < len(group) and min(values) < max(values):
            week_effects[week] += math.fsum(v - mean for v, (keep, _) in zip(values, group) if keep)
            pools.append(([v - mean for v in values], n))
    if not chosen:
        return {'selected': 0, 'lead': False}
    n = len(chosen)
    observed = math.fsum(week_effects.values())
    random_tail = week_tail = 1
    flips = random.Random(177)
    for _ in range(DRAWS):
        shuffled = math.fsum(v for values, k in pools for v in rng.sample(values, k))
        random_tail += shuffled >= observed - 1e-9
        signed = math.fsum(x if flips.getrandbits(1) else -x for x in week_effects.values())
        week_tail += signed >= observed - 1e-9
    p, q = random_tail / (DRAWS + 1), week_tail / (DRAWS + 1)
    metrics = []
    for j, total in enumerate(expected):
        arm = [x[j] for x in chosen]
        metrics.append(dict(net=statistics.fmean(x[0] for x in arm), random_net=total / n,
                            fees=statistics.fmean(x[1] for x in arm),
                            funding=statistics.fmean(x[2] for x in arm),
                            settlements=sum(x[3] for x in arm), fallback=sum(x[4] for x in arm)))
    return dict(selected=n, weeks=len(week_effects), arms=metrics, excess=observed / n,
                random_p=p, week_p=q, lead=max(p, q) <= .01 and len(week_effects) >= 8
                and observed > 0 and metrics[-1]['net'] > 0)


def run(rule, markets, simulator=outcome):
    """Development never downloads the final interval. Print aggregate counts and means only."""
    parser = argparse.ArgumentParser()
    parser.add_argument('period', choices=['development', 'final'])
    args = parser.parse_args()
    for symbol in markets:
        start, end = (DEV[symbol], SPLIT) if args.period == 'development' else (SPLIT, END)
        bars, rates = history(symbol, start, end)
        rows, exclusions = observations(symbol, start, end, bars, rates, rule, simulator)
        print(rule.__name__, symbol, args.period, 'eligible', sum(map(len, rows.values())),
              'excluded', exclusions, compare(rows), flush=True)


if __name__ == '__main__':
    run(alignment, DEV)
