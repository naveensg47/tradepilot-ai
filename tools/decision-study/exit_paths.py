"""E3 and E4. Read the same private ledger snapshot as accepted.py."""
from collections import Counter
import math
from statistics import fmean, median
import sys

from accepted import DAY, END, START, net, report, side
from direction_study import funding
from entry_evidence import costs, horizon, window
from opportunity_rank import trend


def avg(seq):
    return round(fmean(seq), 4) if seq else None


def mark(r, bars, rates):
    """Best complete close strictly before exit, with modeled liquidation friction."""
    if not r['managed'] or r['partial_size'] is None:
        return 'unknown partial status'
    if r['partial_event'] or (r['partial_size'] or 0) > 0:
        return 'partial'
    if r['fill'] is None:
        return 'missing shift'
    start = math.ceil(r['opened']/300)*300
    times = range(start, math.ceil(r['closed']/300)*300-300, 300)
    if not times:
        return 'no full close'
    if any(t not in bars for t in times):
        return 'gap'
    d, fill = side(r), r['fill']
    _, taker, loss, _ = costs(r['symbol'], 1)
    # Actual entry already includes its fill friction. No entry-only fee split is stored.
    best = -math.inf
    for t in times:
        exit_price = bars[t][3]-d*loss
        paid, _, _ = funding(rates, int(r['opened']), t+300, fill, d)
        value = d*(exit_price-fill)-taker*(fill+exit_price)-paid
        best = max(best,value)
    return best


def retention(rows, bars, rates):
    """A prior positive mark is an observation, never a proposed exit at the best price."""
    missing, gains = Counter(), []
    for r in rows:
        peak = mark(r,bars,rates)
        if isinstance(peak,str):
            missing[peak] += 1
        elif peak > 0:
            gains.append((peak,net(r)))
    hits = [r for r in rows if r['target_hit']]
    return dict(total=len(rows), target_hit=len(hits),
                target_nonpositive=sum(r['pnl']<=0 for r in hits),
                target_after_fee=avg([net(r) for r in hits]),
                managed=sum(r['managed'] for r in rows), excluded=missing,
                observed=len(rows)-sum(missing.values()),positive_mark=len(gains),
                finished_nonpositive=sum(final<=0 for peak,final in gains),
                below_peak=sum(final<peak for peak,final in gains),
                median_peak_minus_actual=round(median(x-y for x,y in gains),4) if gains else None)


def simulate(symbol, bars, rates, start, end, d, atr, stop=None, target=None):
    gross, fees, paid, reason, fallback = components(
        symbol, bars, rates, start, end, d, atr, stop, target)
    return gross-fees-paid, reason, fallback


def components(symbol, bars, rates, start, end, d, atr, stop=None, target=None):
    """Same entry and deadline for all arms. Gaps use worse open. A stop wins a tie."""
    maker, taker, loss, tick = costs(symbol,1)
    fill = bars[start][0]+d*loss
    exit_price, exit_at, rate, reason = bars[end-300][3]-d*loss, end, taker, 'time'
    if stop is not None:
        for t in range(start,end,300):
            op, high, low, _ = bars[t]
            best,worst = (high,low) if d>0 else (low,high)
            if d*(worst-stop) <= 0:
                exit_price = (op if d*(op-stop)<0 else stop)-d*(loss+.05*atr)
                exit_at,reason = t+300,'stop'
                break
            if target is not None and d*(best-target)>=tick:
                exit_price,exit_at,rate,reason = target,t+300,maker,'target'
                break
    paid, _, fallback = funding(rates,start,exit_at,fill,d)
    fees = taker*fill+rate*exit_price
    return d*(exit_price-fill), fees, paid, reason, fallback


def paired(r, bars, rates):
    """Compare the original signal levels on a fully observed common post-fill path."""
    if r['fill'] is None:
        return 'missing shift'
    if r['frame'] not in ('5m','15m','1h') or r['hold_frame'] not in ('5m','15m','1h'):
        return 'unknown timeframe'
    anchor,n = horizon(dict(r,tf=r['frame']))
    end = anchor+n*300
    start = math.ceil(r['opened']/300)*300
    if start >= r['closed']:
        return 'closed before replay open'
    if start>=end or end>END:
        return 'deadline or cutoff'
    past = window(bars,start-4500,15)
    if not past or not window(bars,start,(end-start)//300):
        return 'gap'
    atr = fmean(max(a[3],b[1])-min(a[3],b[2]) for a,b in zip(past,past[1:]))
    symbol,d,stop,target = r['symbol'],side(r),r['stop'],r['target']
    opening = bars[start][0]
    if not stop or not target or atr<=0 or d*(opening-stop)<=0 or d*(target-opening)<=0:
        return 'invalid at next open'
    args = (symbol,bars,rates,start,end,d,atr)
    return (start,end,simulate(*args),simulate(*args,stop),simulate(*args,stop,target))


def reference(r, bars, rates, start, end):
    """Exact mean over eligible random starts, without selecting a profitable draw."""
    span = end-start
    week = ((start//DAY+3)//7*7-3)*DAY
    try:
        match = trend(start,bars)
    except KeyError:
        return None
    pool = []
    for t in range(max(START,week),min(week+7*DAY,END-span+1),300):
        try:
            if trend(t,bars)!=match or not window(bars,t,span//300):
                continue
        except KeyError:
            continue
        pool.append(simulate(r['symbol'],bars,rates,t,t+span,side(r),0)[0])
    return fmean(pool) if len(pool)>1 else None


def management(rows, bars, rates):
    """Show within-trade changes and reason counts without selecting a parameter."""
    missing, matched, comparisons = Counter(), [], []
    for r in rows:
        arms = paired(r,bars,rates)
        if isinstance(arms,str):
            missing[arms] += 1
            continue
        start,end,clock,stop,bracket = arms
        matched.append((r,clock,stop,bracket))
        random_mean = reference(r,bars,rates,start,end)
        if random_mean is not None:
            comparisons.append((clock[0],random_mean))
    styles = {}
    for style in sorted(set(r['style'] for r,*_ in matched)):
        sample = [(c,s,b) for r,c,s,b in matched if r['style']==style]
        styles[style] = dict(n=len(sample),time=avg([c[0] for c,s,b in sample]),
                             stop=avg([s[0] for c,s,b in sample]),
                             bracket=avg([b[0] for c,s,b in sample]))
    return dict(total=len(rows),excluded=missing,n=len(matched),
                days=len({int(r['opened']//DAY) for r,*_ in matched}),
                styles=styles,
                immediate=sum(r['immediate'] for r,*_ in matched),
                actual=avg([net(r) for r,*_ in matched]),
                time=avg([c[0] for _,c,s,b in matched]),
                stop=avg([s[0] for _,c,s,b in matched]),
                bracket=avg([b[0] for _,c,s,b in matched]),
                stop_effect=avg([s[0]-c[0] for _,c,s,b in matched]),
                target_effect=avg([b[0]-s[0] for _,c,s,b in matched]),
                stop_helped=sum(s[0]>c[0] for _,c,s,b in matched),
                stop_hurt=sum(s[0]<c[0] for _,c,s,b in matched),
                bracket_exits=Counter(b[1] for _,c,s,b in matched),
                fallback=sum(c[2]+s[2]+b[2] for _,c,s,b in matched),
                controls=len(comparisons),matched_time=avg([c for c,x in comparisons]),
                random_time=avg([x for c,x in comparisons]))


def analyze(rows, bars, rates):
    return dict(retention=retention(rows,bars,rates),management=management(rows,bars,rates))


if __name__ == '__main__':
    report(sys.stdin,analyze)
