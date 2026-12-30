"""ADR 0192. One historical confirmation proxy. No trading or provider calls."""
from collections import Counter, defaultdict
from dataclasses import dataclass
import json
import math
from statistics import fmean
import sys

from accepted import START, END, load
from direction_study import DAY, HOUR, funding
from entry_evidence import costs, window
from level_accuracy import day_test
from watch_selection import match_within


@dataclass(frozen=True)
class Idea:
    time: float
    rejected: bool
    side: int
    width: float
    trigger: float
    stop: float
    target: float
    expiry: float

    @property
    def start(self):
        return int(self.time//300+1)*300


@dataclass(frozen=True)
class Result:
    reason: str
    net: float = 0
    stress: float = 0
    entered: bool = False
    gross: float = 0


def select(rows):
    excluded = Counter()
    candidates = []
    for r in rows:
        veto = r['gate']=='ORDER_FLOW_AGAINST'
        signal = r['outcome']=='SIGNAL'
        if veto == signal or (signal and r['gate']):
            excluded['other_or_conflicting'] += 1
            continue
        if (r['claimed'] is None or not START<=r['created']<=r['claimed']<r['expiry']
                or not r['claimed']<=r['decided']<END):
            excluded['clock'] += 1
            continue
        when = r['decided']
        if r['reviewed'] is not None:
            if not r['review_ok'] or r['reviewed']<r['claimed'] or r['waited_ms']<0:
                excluded['review'] += 1
                continue
            when = max(when, r['reviewed']+r['waited_ms']/1000)
        side = {'LONG':1,'SHORT':-1}[r['direction']]
        if (not all(r[k] and 0<r[k]<math.inf for k in ('atr','armed','trigger','stop','target'))
                or not side*r['stop']<side*r['trigger']<side*r['target']):
            excluded['invalid_levels'] += 1
            continue
        candidates.append(Idea(when,veto,side,r['atr']/r['armed'],r['trigger'],
                               r['stop'],r['target'],r['expiry']))
    kept = []
    for idea in sorted(candidates,key=lambda x:x.time):
        if idea.start+HOUR>END:
            excluded['boundary'] += 1
        elif kept and idea.start<kept[-1].start+HOUR:
            excluded['overlap'] += 1
        else:
            kept.append(idea)
    return kept, excluded


def touches(m, bar):
    _, high, low, _ = bar
    return (low<=m.stop, high>=m.target) if m.side==1 else (high>=m.stop, low<=m.target)


def replay(symbol, m, bars, rates, delayed=False):
    offset = 2 if delayed else 0
    entry = m.start+offset*300
    side = m.side
    if entry>=m.expiry:
        return Result('expired')
    if delayed:
        first = bars[0]
        if any(any(touches(m,b)) for b in bars[:2]):
            return Result('prior_boundary')
        if min(side*(first[3]-first[0]),side*(first[3]-m.trigger))<=0:
            return Result('unconfirmed')
    price = bars[offset][0]
    if not side*m.stop<side*price<side*m.target:
        return Result('outside')
    if 3*side*(price-m.trigger)>side*(m.target-m.trigger):
        return Result('chase')
    end, exit_price, reason = m.start+HOUR, bars[-1][3], 'time'
    for i in range(offset,len(bars)):
        stop, target = touches(m,bars[i])
        if stop or target:
            end = m.start+(i+1)*300
            reason = ('both_stop_first' if target else 'stop') if stop else 'target'
            exit_price = side*min(side*m.stop,side*bars[i][0]) if stop else m.target
            break
    values = []
    for factor in (1,2):
        _, fee, loss, _ = costs(symbol,factor)
        buy = price+side*loss
        sell = exit_price-side*loss
        carry, _, fallback = funding(rates,entry,end,buy,side)
        if fallback:
            return None
        values.append(side*(sell-buy)-fee*(buy+sell)-carry)
    return Result(reason,*values,True,side*(exit_price-price))


def beyond_costs(avoided, moves):
    """Skipping any trade saves its costs. Credit the veto only if price also went against it."""
    totals = defaultdict(float)
    for day, gross in moves:
        totals[day] -= gross
    days, p = day_test(totals)
    avoided.update(before_cost_points=math.fsum(totals.values()), before_cost_p=p if days else None)
    if avoided['status']=='fresh_research_only' and p>.05/6:
        avoided['status'] = 'hold'


def contrast(samples):
    totals = defaultdict(float)
    for day, delta, _, _ in samples:
        totals[day] += delta
    days, p = day_test(totals)
    active = sum(active for _,_,_,active in samples)
    base = math.fsum(totals.values())
    stress = math.fsum(x[2] for x in samples)
    trimmed = base-max(totals.values()) if len(totals)>1 else None
    status = 'insufficient'
    if active>=30 and days>=12:
        status = 'fresh_research_only' if min(base,stress,trimmed)>0 and p<=.05/6 else 'hold'
    return dict(n=len(samples), active=active, days=days, p=p if days else None,
                net_points=base, stress_points=stress, without_best_day=trimmed, status=status)


def arm(results):
    return dict(n=len(results), exits=Counter(r.reason for r in results),
                wins=sum(r.net>0 for r in results), losses=sum(r.net<0 for r in results),
                mean=fmean(r.net for r in results) if results else None,
                stress_mean=fmean(r.stress for r in results) if results else None)


def study(symbol, rows, bars, rates):
    ideas, excluded = select(rows)
    pairs = match_within(ideas,DAY,lambda m:m.time,lambda m:m.rejected)
    scored = {}
    for m in ideas:
        path = window(bars,m.start,12)
        if not path:
            excluded['price_gap'] += 1
            continue
        immediate = replay(symbol,m,path,rates)
        delayed = replay(symbol,m,path,rates,True) if m.rejected else Result('control')
        if immediate is None or delayed is None:
            excluded['funding_gap'] += 1
            continue
        scored[m] = immediate, delayed
    vetoes = [(int(m.time//DAY),*scored[m]) for m in scored if m.rejected]
    avoided = contrast([(day,-a.net,-a.stress,a.entered) for day,a,_ in vetoes])
    beyond_costs(avoided, [(day,a.gross) for day,a,_ in vetoes])
    recovery = contrast([(day,b.net,b.stress,b.entered) for day,_,b in vetoes])
    if recovery['status']=='fresh_research_only' and (
            recovery['net_points']<=-avoided['net_points'] or
            recovery['stress_points']<=-avoided['stress_points']):
        recovery['status']='hold'
    matched, controls, rejected = [], [], []
    for v,s in pairs:
        if v in scored and s in scored:
            a,b = scored[v][0],scored[s][0]
            controls.append(b)
            rejected.append(a)
            matched.append((int(v.time//DAY),b.net-a.net,b.stress-a.stress,a.entered and b.entered))
    n = sum(m.rejected for m in ideas)
    return dict(symbol=symbol, fired=len(rows), excluded=excluded, matched_before_prices=len(pairs),
                unmatched_vetoes=n-len(pairs), unmatched_signals=len(ideas)-n-len(pairs),
                immediate_veto=arm([a for _,a,_ in vetoes]), delayed_veto=arm([b for _,_,b in vetoes]),
                immediate_signal=arm([a for m,(a,_) in scored.items() if not m.rejected]),
                matched_veto=arm(rejected), matched_signal=arm(controls),
                flat_minus_veto=avoided, matched_signal_minus_veto=contrast(matched),
                recovery_minus_flat=recovery)


if __name__=='__main__':
    data, bars, rates = load(sys.stdin)
    for market in ('BTCUSD','XAUTUSD'):
        print(json.dumps(study(market,data[market],bars[market],rates[market]),allow_nan=False))
