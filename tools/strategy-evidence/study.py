"""ADR 0188. Offline, historical and private. No branch can change a trading setting."""
from collections import Counter, defaultdict
from math import fsum, isfinite
from pathlib import Path
from statistics import fmean
import json
import os
import random
import subprocess
import sys

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'decision-study'))
from accepted import DAY, START, END, load, side
from direction_study import funding
from matched_entry import by_day


def key(row):
    origin = row['origin']
    strategy = row['fingerprint'] if origin == 'ADOPTED' else row['setup']
    return origin, strategy, row['style']


def exclusion(r, cutoff=END):
    if r['later']:
        return 'later_update'
    if not r['authorized'] or not r['aligned_side'] or not key(r)[1] or r['origin'] == 'UNKNOWN':
        return 'unverified'
    if r['status'] != 'CLOSED':
        return 'not_closed'
    if r['provisional']:
        return 'provisional'
    if any(r[x] is None for x in ('checked','opened','closed','updated')) or not (
            r['checked'] <= r['created'] <= r['opened'] <= r['closed'] <= r['updated'] < cutoff):
        return 'clock'
    if any(r[x] is None or not isfinite(r[x]) or r[x] <= 0
           for x in ('entry','exit','units','risk')) or None in (r['fees'],r['pnl'],r['ledger_r']):
        return 'incomplete'
    if not 0 < r['filled'] <= r['contracts'] or r['over_risk'] or r['aligned_plan'] is False:
        return 'inconsistent'
    if abs(side(r)*(r['exit']-r['entry'])*r['units']-r['fees']-r['pnl']) > .0001:
        return 'unreconciled'
    return None


def outcome(row, rates):
    carry, _, fallback = funding(rates, int(row['opened']), int(row['closed']), row['entry'], side(row))
    carry_r = carry*row['units']/row['risk']
    net = float(row['ledger_r'])-carry_r
    fee = row['fees']/row['risk']
    return dict(row, net=net, fee=fee, carry=carry_r, stress=net-fee, fallback=fallback,
                day=int(row['checked']//DAY))


def history(rows, current):
    usable = (p for p in rows if p['symbol']==current['symbol'] and p['origin'] != 'FIXED'
              and max(p['closed'], p['updated']) < current['checked'])
    return sorted(usable, key=lambda p:(p['closed'],p['sequence_no']), reverse=True)[:60]


def weights(rows):
    if not rows:
        return []
    lines = []
    for r in rows:
        fields = [r['style'] or '-']
        for p in history(rows, r):
            same = int(key(p)==key(r))
            fields.append(f"{p['style'] or '-'}:{p['ledger_r']}:{same}")
        lines.append(','.join(fields))
    modules = HERE.parents[1]/'backend/modules'
    cp = os.pathsep.join(str(modules/m/'build/classes/java/main') for m in ('common','risk'))
    output = subprocess.run(['java','-cp',cp,str(HERE/'StrategyShares.java')],
                            input='\n'.join(lines), capture_output=True, text=True)
    if output.returncode or len(output.stdout.splitlines()) != len(rows):
        raise RuntimeError('Java helper failed. Check JDK 21 and compile the risk module first.')
    return [(float(a), float(b), flag=='true')
            for a,b,flag in (line.split(',') for line in output.stdout.splitlines())]


def without_best_day(rows, effects):
    totals = defaultdict(float)
    for row, effect in zip(rows, effects, strict=True):
        totals[row['day']] += effect
    return fsum(totals.values())-max(totals.values()) if len(totals)>1 else None


def record(rows):
    if not rows:
        return None
    net = [r['net'] for r in rows]
    return dict(days=len({r['day'] for r in rows}), wins=sum(x>0 for x in net),
                gross_R=fsum(r['net']+r['fee']+r['carry'] for r in rows),
                fees_R=fsum(r['fee'] for r in rows), funding_R=fsum(r['carry'] for r in rows),
                fallback_settlements=sum(r['fallback'] for r in rows),
                net_R=fsum(net), mean_R=fmean(net), downside_R=fsum(min(0,x) for x in net),
                double_fee_R=fsum(r['stress'] for r in rows),
                net_without_best_day_R=without_best_day(rows,net))


def compare(rows):
    eligible = [r for r in rows if r['origin'] != 'FIXED']
    shares = weights(eligible)
    differences, stressed, cohorts = [], [], defaultdict(list)
    for r, (base, challenger, _) in zip(eligible, shares, strict=True):
        differences.append((challenger-base)*r['net'])
        stressed.append((challenger-base)*r['stress'])
        cohorts[r['style']].append((r['net'],challenger))
    tests = by_day([r['day'] for r in eligible], differences)
    changed = sum(a!=b for a,b,_ in shares)
    result = dict(eligible=len(eligible), strategy_history=sum(ok for _,_,ok in shares),
                  changed=changed, baseline_R=fsum(a*r['net'] for r,(a,_,_) in zip(eligible,shares)),
                  alternative_R=fsum(b*r['net'] for r,(_,b,_) in zip(eligible,shares)),
                  delta_R=fsum(differences), double_fee_delta_R=fsum(stressed),
                  delta_without_best_day_R=without_best_day(eligible,differences),
                  status='insufficient' if changed<30 or tests['days']<12 else 'descriptive', **tests)
    if not changed:
        result['whole_day_p'] = None
        result['random_tail'] = None
        return result
    rng = random.Random(188)
    hits = 0
    for _ in range(9999):
        total = 0
        for group in cohorts.values():
            values, assigned = zip(*group)
            shuffled = rng.sample(assigned,len(assigned))
            total += fsum(x*w for x,w in zip(values,shuffled))
        hits += total >= result['alternative_R']-1e-10
    result['random_tail'] = (1+hits)/10000
    return result


def report(lines):
    trades, _, rates = load(lines)
    for symbol in ('BTCUSD','XAUTUSD'):
        groups, settled, labels = defaultdict(list), [], {}
        for row in trades[symbol]:
            if not START <= row['created'] < END:
                raise ValueError('Outside the registered interval')
            groups[key(row)].append(row)
        for (origin, strategy, style), group in groups.items():
            counts, errors, included = Counter(), Counter(), []
            for row in group:
                why = exclusion(row)
                if why:
                    errors[why] += 1
                if not row['later']:
                    counts[row['status']] += 1
                if not why:
                    included.append(outcome(row, rates[symbol]))
            settled.extend(included)
            label = labels.setdefault(strategy, f'adoption-{len(labels)+1}') if origin=='ADOPTED' else strategy
            yield dict(symbol=symbol, source=origin, strategy=label, style=style or 'unknown',
                       created=len(group), states=dict(counts), excluded=dict(errors),
                       settled=len(included), results=record(included))
        settled.sort(key=lambda r:(r['checked'],r['sequence_no']))
        yield dict(symbol=symbol, created_total=len(trades[symbol]), settled_total=len(settled),
                   market_record=record(settled), sizing=compare(settled))


if __name__ == '__main__':
    for result in report(sys.stdin):
        print(json.dumps(result,allow_nan=False))
