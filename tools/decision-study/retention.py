"""ADR 0182. Paired private TESTNET comparisons. No execution dependencies."""
import argparse
from collections import Counter, defaultdict
import math
import random
from statistics import fmean
import sys
import time

from accepted import START, END, DAY, exclusion, load, net, side
from direction_study import funding, utc
from entry_evidence import costs
from level_accuracy import day_test

FIRST, LAST, LOCK = map(utc, ('2027-01-04', '2027-05-03', '2027-05-10'))


def path(r, bars, rates, rule):
    """Return baseline, candidate, exit age and every exit by age, or a missing reason."""
    d, fill = side(r), r['fill']
    if not r['managed'] or r['partial_size'] is None or (
            (r['partial_event'] or r['partial_size']) and not r['partial_at']):
        return 'unknown management'
    if not fill or fill <= 0 or not r['target'] or d*(r['target']-fill) <= 0:
        return 'missing shift' if not fill else 'invalid target'
    start = math.ceil(r['opened']/300)*300
    end = min(t for t in (r['closed'], r['target_at'], r['partial_at']) if t is not None)
    if end < r['opened']:
        return 'invalid management clock'

    def carry(at):
        return funding(rates, int(r['opened']), int(at), fill, d)[0]

    base = net(r)-carry(r['closed'])
    _, fee, slip, _ = costs(r['symbol'], 1)
    moves, options = [], {}
    peak = age = None
    for t in range(start, math.ceil(end)-300, 300):
        if t not in bars:
            return 'gap'
        _, hi, lo, close = bars[t]
        if d*((hi if d == 1 else lo)-r['target']) >= 0:
            break
        move = d*(close-fill)
        moves.append(move)
        if rule == 'F4':
            trigger = peak is not None and move <= peak/2
            if move >= d*(r['target']-fill)/2:
                peak = max(peak or 0, move)
        else:
            trigger = len(moves) >= 3 and moves[-3] > moves[-2] > move and move < 0
        if len(moves) < (2 if rule == 'F4' else 3):
            continue
        if t+300 not in bars:
            return 'gap'
        op = bars[t+300][0]
        if d*(op-r['target']) >= 0:
            break
        price = op-d*slip
        options[len(moves)] = d*(price-fill)-fee*(fill+price)-carry(t+300)
        if trigger and age is None:
            age = len(moves)
    return base, options.get(age, base), age, options


def compare(pairs, missing, final):
    effects = defaultdict(float)
    # Exit effects of every trade still open at an age. Known then, so no look-ahead.
    alive = defaultdict(list)
    for _, (base, _, _, options) in pairs:
        for age, value in options.items():
            alive[age].append(value-base)
    controls = []
    worst = 0
    helped = harmed = flipped = 0
    for day, (base, alt, age, _) in pairs:
        effects[day] += alt-base
        worst = max(worst, abs(base), abs(alt), abs(alt-base))
        if age is not None:
            controls.append(alive[age])
            helped += base < 0 and alt > base
            harmed += base > 0 and alt < base
            flipped += base > 0 and alt < 0
    penalty = worst*len(missing)
    informative, _ = day_test(effects)
    for day in missing:
        effects[day] -= worst
    _, p = day_test(effects)
    delta = math.fsum(effects.values())
    baseline = math.fsum(pair[0] for _, pair in pairs)
    rng = random.Random(182)
    hits = sum(math.fsum(rng.choice(c) for c in controls) >= delta-1e-9
               for _ in range(9999)) if controls else 9999
    timing = (hits+1)/10000
    ok = (len(controls) >= 30 and informative >= 12 and
          20*len(missing) <= len(pairs)+len(missing) and
          delta > 0 and max(p, timing) <= .0125)
    verdict = 'HOLD' if not ok else 'REVIEW' if baseline+delta > 0 else 'LESS LOSS'
    return dict(known=len(pairs), unknown=len(missing), changed=len(controls),
                losses_reduced=helped, winners_cut=harmed, winners_lost=flipped,
                baseline=round(baseline, 3), raw_delta=round(delta+penalty, 3),
                penalty=round(penalty, 3), random_delta=round(sum(map(fmean, controls)), 3),
                days=informative, day_p=p, timing_p=timing,
                verdict=verdict if final else 'descriptive')


def report(lines, final=False):
    if final and time.time() < LOCK:
        raise SystemExit('HOLD until 10 May 2027 UTC')
    start, until, cutoff = (FIRST, LAST, LOCK) if final else (START, END, END)
    rows, bars, rates = load(lines)
    for market in ('BTCUSD', 'XAUTUSD'):
        for rule in ('F4', 'F5'):
            pairs, missing = [], []
            excluded, reasons, routes = Counter(), Counter(), Counter()
            for r in rows[market]:
                if not start <= r['opened'] < until:
                    raise ValueError('wrong study window')
                why = exclusion(r, start, cutoff)
                if why in ('strategy or retry', 'unverified AI', 'unlinked or not allowed'):
                    excluded[why] += 1
                    continue
                day = int((r['decided'] or r['opened'])//DAY)
                result = why or path(r, bars[market], rates[market], rule)
                if isinstance(result, str):
                    missing.append(day)
                    reasons[result] += 1
                else:
                    pairs.append((day, result))
                    if result[2] is not None:
                        routes['plan' if r['plan'] else 'direct'] += 1
            print(market, rule, compare(pairs, missing, final),
                  'excluded', dict(excluded), 'unknown', dict(reasons), 'changed', dict(routes))


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--final', action='store_true')
    report(sys.stdin, parser.parse_args().final)
