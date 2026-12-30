"""F1–F3. Historical, descriptive testnet diagnostics. Never emit individual trades."""
import math
import sys
from collections import Counter, defaultdict
from statistics import median

from accepted import invalidation, net, report, side, stats
from entry_evidence import payoff, window


def prior(bars, timestamp, count):
    """Only fully closed five-minute candles."""
    return window(bars, int(timestamp//300)*300 - count*300, count)


def atr_at(bars, timestamp):
    candles = prior(bars, timestamp, 15)
    if not candles:
        return None
    return sum(max(a[3], b[1])-min(a[3], b[2]) for a,b in zip(candles,candles[1:]))/14


def swing(bars, timestamp, d):
    """Latest confirmed local low for a long, high for a short."""
    candles = prior(bars, timestamp, 24)
    if not candles:
        return None
    values = [b[2 if d>0 else 1] for b in candles]
    for i in range(21,1,-1):
        if all(d*(values[i]-values[j]) < 0 for j in (i-2,i-1,i+1,i+2)):
            return values[i]
    return None


def geometry(r, bars):
    """Features use original signal geometry and decision-time candles only."""
    d = side(r)
    atr = atr_at(bars, r['decided'])
    if not atr or not all(r[k] for k in ('entry','stop','target')):
        return 'unknown', 'unknown', None
    distance = d*(r['entry']-r['stop'])
    if distance<=0 or d*(r['target']-r['entry'])<=0:
        return 'unknown','invalid',None
    win, loss = payoff(r,atr,1)
    level = swing(bars,r['decided'],d)
    placement = 'unknown'
    if level is not None:
        if d*(r['entry']-level)<=0:
            placement = 'swing already crossed'
        else:
            placement = 'beyond swing' if d*(level-r['stop'])>0 else 'at or inside swing'
    return ('flag' if loss>win else 'clear'), placement, distance/atr


def stale(r, bars):
    """Freeze the swing at arming. No bar that crosses either time boundary is eligible."""
    if r['thesis'] is None or r['thesis']>r['created']:
        return 'unknown'
    level = swing(bars,r['thesis'],side(r))
    if level is None:
        return 'unknown'
    return invalidation(dict(r, thesis_stop=level), bars)


def stop_path(r, bars):
    """Original signal stop in real-market coordinates; boundary wicks alone are inconclusive."""
    if not r['stop']:
        return 'unknown'
    start = int(r['opened']//300)*300
    end = math.ceil(r['closed']/300)*300
    times = range(start,end,300)
    if not times or any(t not in bars for t in times):
        return 'unknown'
    result = 'no observed touch'
    d = side(r)
    for t in times:
        if d*(bars[t][2 if d>0 else 1]-r['stop'])<=0:
            if r['opened']<=t and t+300<=r['closed']:
                return 'full bar touch'
            result = 'boundary only'
    return result


def describe(rows,bars,rates):
    groups, multiples, ages = defaultdict(list), defaultdict(list), []
    for r in rows:
        flag, placement, width = geometry(r,bars)
        if r['symbol']=='BTCUSD':
            groups['F1 '+flag].append(r)
        groups['F2 '+placement].append(r)
        if width is not None:
            multiples['loss' if net(r)<0 else 'nonloss'].append(width)
        if r['plan']:
            groups['F3 swing '+stale(r,bars)].append(r)
            groups['F3 stop '+invalidation(r,bars)].append(r)
            if r['thesis'] is not None and r['thesis']<=r['created']:
                ages.append((r['created']-r['thesis'])/60)
    result = {}
    for key, sample in groups.items():
        data = stats(sample)
        result[key] = {k:data[k] for k in ('n','days','losses','mean')}
        if key.startswith('F1'):
            result[key]['large_losses'] = sum(net(r)<=-200 for r in sample)
    return dict(groups=result, stop_atr={k:[len(v),round(median(v),3)] for k,v in multiples.items()},
                stop_exits=Counter(stop_path(r,bars) for r in rows if r['reason']=='STOP_LOSS'),
                median_age_minutes=round(median(ages),2) if ages else None)


if __name__ == '__main__':
    report(sys.stdin,describe)
