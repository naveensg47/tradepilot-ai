"""Read-only, descriptive forward diagnostics. No seal, journal or execution authority."""
import argparse
from collections import Counter, defaultdict
import json
import math
from pathlib import Path
import statistics
import subprocess
import time

from review import metrics, frozen_result


def query(filename, **params):
    command = ['psql', '-XqAtw', '-v', 'ON_ERROR_STOP=1']
    for name, value in params.items():
        command.extend(['-v', f'{name}={value}'])
    sql = Path(__file__).with_name(filename).read_text()
    result = subprocess.run(command, input=sql, text=True, capture_output=True, check=True)
    return [json.loads(line) for line in result.stdout.splitlines()]


def fetch(symbol, start, finish, cutoff):
    return query('availability.sql', symbol=symbol, start=start, finish=finish, cutoff=cutoff)


def recovery(symbol, cutoff):
    return query('recovery.sql', symbol=symbol, cutoff=cutoff)[0]


def comparison(pairs):
    def arm(index):
        return metrics([(pair[index]['net'], pair[index]['stressed']) for pair in pairs])
    return dict(sweep=arm(0), alternative=arm(1),
                changed=sum(a != b for a, b in pairs))


def report(rows, start, finish, target=None, cost=None, stride=300):
    if start % 300 or finish % 300 or finish <= start or stride not in (300, 3600) or (finish-start) % stride:
        raise ValueError('Use increasing five-minute boundaries')
    if target is not None and (not math.isfinite(target) or target <= 0):
        raise ValueError('Positive target required')
    if cost is not None and (not math.isfinite(cost) or cost < 0):
        raise ValueError('Nonnegative round-trip cost required')
    expected = (finish-start)//stride
    coverage = Counter(expected=expected, captured=len(rows), missing=expected-len(rows))
    supply = defaultdict(list)
    paired = defaultdict(list)
    verdicts = Counter()
    prior = start-300
    targets = set()
    frictions = []
    for row in rows:
        t, s, o = row['entry'], row['snapshot'], row['outcome']
        if not prior < t < finish or (t-start) % stride or s['entry'] != t or s['version'] != 1:
            raise ValueError('Invalid or unordered grid')
        prior = t
        ai = s['ai']
        if s['sweep'] not in (-1,0,1) or s['breakout'] not in (-1,0,1):
            raise ValueError('Invalid strategy direction')
        if ai not in (-1, 0, 1, None):
            raise ValueError('Unknown AI direction')
        group = row['source'] if ai is None else 'decline' if ai == 0 else 'directional'
        verdicts[group] += 1
        if not o or o['gap']:
            coverage['unresolved' if not o else 'gap'] += 1
            continue
        coverage['resolved'] += 1
        base = o['technical']
        if base['side'] != s['sweep']:
            raise ValueError('Benchmark direction mismatch')
        if ai is not None:
            if not o.get('ai') or o['ai']['side'] != ai:
                raise ValueError('AI outcome mismatch')
            for key in ('judged', group):
                paired[key].append((base, o['ai']))
        else:
            # Reference outcome only. Never invent an AI result for an absent judgment.
            paired['missing/'+group].append((base, None))
        pick = row['selection']
        selected = frozen_result({'target': s['target']}, s, o, pick)
        if selected is None:
            coverage['unranked' if not pick else 'incompletePick'] += 1
        else:
            paired['frozenSelector'].append((base, selected))
        if row['bars'] != 12:
            coverage['incompletePath'] += 1
            continue
        price, high, low = (row[k] for k in ('open','high','low'))
        wanted = s['target'] if target is None else target
        friction = s['friction'] if cost is None else cost
        if not (0 < low <= price <= high and wanted > 0 and friction >= 0 and
                all(map(math.isfinite, (price, high, low, wanted, friction)))):
            raise ValueError('Invalid opportunity inputs')
        targets.add(wanted)
        frictions.append(friction)
        for role, side in [('eitherDirectionCeiling', None), ('sweep', s['sweep']),
                           ('breakout', s['breakout']), ('directionalAI', ai)]:
            if role != 'eitherDirectionCeiling' and not side:
                continue
            move = max(high-price, price-low) if side is None else (
                high-price if side == 1 else price-low)
            estimate = s['up' if side == 1 else 'down'] if side else None
            supply[role].append((move, wanted, friction))
            if side:
                bucket = ('unrated' if estimate is None else
                          'enough' if estimate >= wanted+friction else 'shortfall')
                supply[role+'/'+bucket].append((move, wanted, friction))
    def summarize(samples):
        return dict(n=len(samples), gross=sum(m >= w for m, w, c in samples),
                    net=sum(m >= w+c for m, w, c in samples),
                    stressed=sum(m >= w+1.5*c for m, w, c in samples),
                    medianAfterCost=statistics.median(m-c for m, w, c in samples))
    return dict(start=start, endExclusive=finish, coverage=coverage, verdicts=verdicts,
                targets=sorted(targets),
                medianCost=statistics.median(frictions) if frictions else None,
                movement={k: summarize(v) for k,v in supply.items()},
                comparisons={k: comparison(v) for k,v in paired.items() if not k.startswith('missing/')},
                absentBenchmark={k: metrics([(a['net'],a['stressed']) for a,_ in v])
                                 for k,v in paired.items() if k.startswith('missing/')})


def evaluate(symbol, cutoff, hours, target=None, cost=None):
    if not 1 <= hours <= 720 or cutoff > time.time() or cutoff % 300:
        raise ValueError('Use a past five-minute cutoff and 1 to 720 hours per period')
    finish = cutoff-3600
    split = finish-hours*3600
    start = split-3600-hours*3600
    rows = fetch(symbol, start, finish, cutoff)
    windows = {}
    for name, left, right in [('earlier',start,split-3600),('later',split,finish)]:
        period = [r for r in rows if left <= r['entry'] < right]
        windows[name] = report(period,left,right,target,cost)
        hourly = [r for r in period if (r['entry']-left)%3600 == 0]
        windows[name]['hourly'] = report(hourly,left,right,target,cost,3600)
    # These are shortfalls against ADR 0106 sample minima, never a release verdict.
    flags = []
    for name, period in windows.items():
        for cadence, data in [('all',period), ('hourly',period['hourly'])]:
            for issue in ['missing','unresolved','gap','unranked','incompletePick','incompletePath']:
                if data['coverage'][issue]:
                    flags.append([name,cadence,issue,data['coverage'][issue]])
            for role in ('judged','frozenSelector'):
                comparison = data['comparisons'].get(role)
                n = comparison['sweep']['n'] if comparison else 0
                changed = comparison['changed'] if comparison else 0
                if n < 100 or changed < 30:
                    flags.append([name,cadence,role,dict(pairsNeeded=max(0,100-n),
                                                         changesNeeded=max(0,30-changed))])
    if hours < 7*24:
        flags.append(['windowHoursNeeded',7*24-hours])
    return dict(symbol=symbol, cutoff=cutoff, windows=windows, shortfalls=flags,
                movementOverrides=dict(target=target, cost=cost), status='HOLD')


if __name__ == '__main__':
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument('symbol', choices=['BTCUSD','XAUTUSD'])
    cli.add_argument('--cutoff', type=int, default=int(time.time())//300*300)
    cli.add_argument('--hours', type=int, default=12)
    cli.add_argument('--target', type=float)
    cli.add_argument('--cost', type=float)
    args = cli.parse_args()
    result = evaluate(**vars(args))
    result['provider24h'] = recovery(args.symbol, args.cutoff)
    print(json.dumps(result, indent=2, allow_nan=False))
