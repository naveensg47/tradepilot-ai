"""E1, E2 and E5. Private owner-level diagnostics; never print account or trade identifiers."""
from collections import Counter, defaultdict
from statistics import fmean, median
import json
import math
import sys

from direction_study import DAY, utc

START, END = utc('2026-12-11'), utc('2026-12-30')


def load(lines):
    """Reject duplicate joins and bad prices rather than silently double-counting fills."""
    rows, bars, rates = defaultdict(list), defaultdict(dict), defaultdict(dict)
    for line in lines:
        r = json.loads(line)
        if isinstance(r, dict):
            if r['copies'] != 1:
                raise ValueError('ambiguous trade linkage')
            rows[r['symbol']].append(r)
            continue
        market, ts, *values = r
        if market.startswith('FUNDING:'):
            book = rates[market.split(':')[1]]
            if ts in book or ts % 3600 or not math.isfinite(values[0]):
                raise ValueError('invalid funding')
            book[ts] = values[0]
        else:
            op, hi, lo, close = values
            if ts in bars[market] or ts % 300 or not 0 < lo <= min(op,close) <= max(op,close) <= hi < math.inf:
                raise ValueError('invalid price history')
            bars[market][ts] = values
    return rows, bars, rates


def exclusion(r, start=START, end=END):
    """Positive provenance, entry clock and non-null net amount are mandatory."""
    if r['strategy'] or r['retry']:
        return 'strategy or retry'
    if not r['matched'] or not r['allowed']:
        return 'unlinked or not allowed'
    if not (r['plan_origin'] if r['plan'] else r['affirmative']):
        return 'unverified AI'
    if r['status'] != 'CLOSED' or not r['closed'] or r['closed'] >= end:
        return 'unfinished at cutoff'
    if (not r['units'] or r['units'] <= 0 or r['pnl'] is None or
            not start <= r['opened'] < r['closed'] or None in (r['decided'], r['created']) or not r['decided'] <= r['created'] <= r['opened']):
        return 'incomplete accounting or clock'
    return None


def side(r):
    return {'LONG':1,'SHORT':-1}[r['direction']]


def net(r):
    return r['pnl']/r['units']


def mechanism(r):
    """Reconcile the ledger before describing loss mechanics. Never deduct commission twice."""
    if None in (r['venue_entry'], r['venue_exit'], r['fees']):
        return 'unknown components'
    gross = side(r)*(r['venue_exit']-r['venue_entry'])*r['units']
    if abs(gross-r['fees']-r['pnl']) > .0001:
        return 'unreconciled'
    if r['pnl'] >= 0:
        return 'nonnegative'
    return 'gross loss' if gross < 0 else 'fees consumed gross'


def alignment(r):
    """Read original decision structure only, never structure inferred after the fill."""
    observed = [r['local_side'], r['higher_side']]
    if not all(observed):
        return 'unknown'
    if any(x not in ('UP','DOWN') for x in observed):
        return 'non-directional'
    if observed[0] != observed[1]:
        return 'mixed'
    return 'aligned' if (observed[0]=='UP') == (side(r)>0) else 'opposed'


def invalidation(r, bars):
    """Use the stop known at arming and only complete candles before order creation."""
    if not r['thesis_stop'] or r['thesis'] is None or r['thesis'] > r['created']:
        return 'unknown'
    start = math.ceil(r['thesis']/300)*300
    times = range(start, int(r['created']//300)*300, 300)
    if not times:
        return 'no full bar'
    if any(t not in bars for t in times):
        return 'unknown'
    if any(side(r)*(bars[t][3]-r['thesis_stop']) <= 0 for t in times):
        return 'crossed'
    return 'intact'


def at_fill(r):
    if r['fill'] is None or not r['stop']:
        return 'unknown'
    return 'beyond stop' if side(r)*(r['fill']-r['stop']) <= 0 else 'inside'


def stats(rows):
    """Wilson interval is descriptive because several fills may share one market day."""
    n = len(rows)
    if not n:
        return dict(n=0)
    wins = sum(r['pnl']>0 for r in rows)
    z = 1.96
    radius = z*math.sqrt(wins*(n-wins)/n+z*z/4)
    interval = [round((wins + z*z/2 + sign*radius)/(n+z*z),3) for sign in (-1,1)]
    profits = [net(r) for r in rows if r['pnl']>0]
    losses = [net(r) for r in rows if r['pnl']<0]
    return dict(n=n,avg_win=round(fmean(profits),3) if profits else None,
                avg_loss=round(fmean(losses),3) if losses else None,days=len({int(r['opened']//DAY) for r in rows}),wins=wins,
                losses=sum(r['pnl']<0 for r in rows),win95=interval,
                mean=round(fmean(map(net,rows)),3),median=round(median(map(net,rows)),3))


def groups(rows, key):
    grouped = defaultdict(list)
    for r in rows:
        grouped[key(r)].append(r)
    return {k:stats(v) for k,v in grouped.items()}


def describe(rows,bars):
    losses = [r for r in rows if r['pnl']<0]
    return dict(summary=stats(rows),setups=groups(rows,lambda r:r['setup'] or 'unknown'),loss_exits=Counter(r['reason'] or 'unknown' for r in losses),
                accounting=Counter(map(mechanism,rows)),structure=groups(rows,alignment),
                pre_order=groups(rows,lambda r:invalidation(r,bars)),fill=groups(rows,at_fill),
                conviction=groups(rows,lambda r:str(r['conviction']) if r['conviction'] in range(1,6) else 'unknown'))


def report(lines, analysis):
    data, prices, rates = load(lines)
    for market in ('BTCUSD','XAUTUSD'):
        raw = data[market]
        removed = Counter(exclusion(r) for r in raw)
        print(market,'filled',len(raw),'eligible',removed.pop(None,0),'excluded',dict(removed))
        for plan in (False,True):
            rows = [r for r in raw if not exclusion(r) and r['plan']==plan]
            print(market,'plan' if plan else 'direct',json.dumps(analysis(rows, prices[market], rates[market])))


if __name__ == '__main__':
    report(sys.stdin,lambda rows,bars,rates:describe(rows,bars))
