"""ADR 0178. Fixed historical measurements and date-locked prospective validation."""
import argparse
import json
import time

from direction_study import (DAY, DEV, END, HOUR, SPLIT, compare, history,
                             observations, outcome, utc)

FIRST, LAST = utc('2027-01-04'), utc('2027-05-03')
# Registered before the window opened: share of hours that may lack inputs in the final run.
MAX_MISSING = .01


def sweep(t, bars, side):
    """An extreme in the trend direction fails to hold at the hourly close."""
    start = t - HOUR
    prior = [bars[k] for k in range(start - DAY, start, 300)]
    hour = [bars[k] for k in range(start, t, 300)]
    high = max(b[1] for b in prior)
    low = min(b[2] for b in prior)
    crossed = (max(b[1] for b in hour) > high if side == 1
               else min(b[2] for b in hour) < low)
    return crossed and low < hour[-1][3] < high, (-1,)


def against(symbol, rates, t, path, side, multiplier):
    """Reverse the direction for every entry, including random controls."""
    return outcome(symbol, rates, t, path, side * multiplier)


def bounds(period, symbol, now):
    """Do not query any prospective outcomes before the entire interval has elapsed."""
    if period == 'development':
        return DEV[symbol], SPLIT
    if period == 'replay':
        return SPLIT, END
    if period != 'final' or now < LAST:
        raise ValueError('HOLD until 2027-05-03 UTC')
    return FIRST, LAST


def evaluate(period, symbol, make_rule, simulator, now):
    """Report an exploratory estimate only for historical runs."""
    start, end = bounds(period, symbol, now)
    bars, rates = history(symbol, start, end)
    if period == 'final' and not (start in bars and end - 300 in bars):
        raise ValueError('HOLD incomplete final prices')
    rule = make_rule(symbol)
    rows, exclusions = observations(symbol, start, end, bars, rates, rule, simulator)
    if period == 'final' and exclusions.get('gap', 0) > MAX_MISSING * (end - start) / HOUR:
        raise ValueError('HOLD too many missing inputs for final interval')
    result = compare(rows)
    passed = result.pop('lead') and max(result['week_p'], result['random_p']) <= .05 / 9
    result.update(eligible=sum(map(len, rows.values())), excluded=exclusions,
                  symbol=symbol, period=period, rule=rule.__name__,
                  verdict=('EXPLORATORY' if period != 'final' else
                           'RESEARCH ONLY' if passed else 'HOLD'))
    return result


def run(make_rule, simulator=outcome):
    """Collect both markets before releasing any result."""
    parser = argparse.ArgumentParser()
    parser.add_argument('period', choices=['development', 'replay', 'final'])
    args = parser.parse_args()
    try:
        results = [evaluate(args.period, s, make_rule, simulator, time.time()) for s in DEV]
    except ValueError as error:
        raise SystemExit(str(error)) from error
    print(json.dumps(results))


if __name__ == '__main__':
    run(lambda symbol: sweep, against)
