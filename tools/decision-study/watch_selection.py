"""ADR 0190. Aggregate historical timing diagnostic, no application or provider calls."""
from collections import Counter, defaultdict
from dataclasses import dataclass
import json
import math
from statistics import fmean

from accepted import START, END
from direction_study import DAY, HOUR, funding, history
from entry_evidence import costs, window
from matched_entry import by_day
from opportunity_rank import trend
from rejection import records


@dataclass(frozen=True)
class Moment:
    close: int
    plan: bool
    side: int
    width: float

    @property
    def entry(self):
        return self.close + 300


def select(symbol, rows, bars):
    tick = costs(symbol, 1)[3]
    chosen, seen, excluded = [], set(), Counter()
    for r in sorted(rows, key=lambda x: x['decided']):
        t = r['boundary']
        if (r['symbol'] != symbol or r['timeframe'] != '5m' or not r['model']
                or not r['judged'] or t % 300 or not START <= t <= r['decided'] < t+300
                or t+300+HOUR > END):
            excluded['outside_scope'] += 1
            continue
        t = int(t)
        if t in seen:
            excluded['repeat'] += 1
            continue
        seen.add(t)
        if r['trade'] is not False:
            excluded['not_explicit_false'] += 1
            continue
        if not r['proposed'] and (r['armed'] or r['direction']):
            excluded['ambiguous'] += 1
            continue
        prior = window(bars, t-HOUR, 12)
        try:
            side = trend(t, bars)
        except KeyError:
            excluded['trend_unavailable'] += 1
            continue
        if not prior or not r['price'] or not abs(prior[-1][3]-r['price']) <= tick + 1e-9:
            excluded['price_context'] += 1
            continue
        width = (max(b[1] for b in prior)-min(b[2] for b in prior))/prior[-1][3]
        if width <= 0:
            excluded['flat'] += 1
            continue
        if chosen and t < chosen[-1].close+HOUR:
            excluded['overlap'] += 1
            continue
        chosen.append(Moment(t, r['proposed'], side, width))
    return chosen, excluded


def match(chosen):
    return match_within(chosen, 8*HOUR, lambda m: m.close, lambda m: m.plan)


def match_within(chosen, period, clock, treated):
    """Nearest factor-two width matches within a period and side, before scoring."""
    pools = defaultdict(list)
    for m in chosen:
        pools[clock(m)//period, m.side].append(m)
    pairs, used = [], set()
    for group in pools.values():
        edges = []
        for p in group:
            for d in group:
                if treated(p) and not treated(d) and max(p.width,d.width) <= 2*min(p.width,d.width):
                    distance = math.log(max(p.width,d.width)/min(p.width,d.width))
                    edges.append((distance, abs(clock(p)-clock(d)), clock(p), clock(d), p, d))
        for *_, p, d in sorted(edges):
            if p not in used and d not in used:
                pairs.append((p,d))
                used.update((p,d))
    return pairs


def net(symbol, m, path, rates, factor):
    _, taker, loss, _ = costs(symbol, factor)
    fill = path[0][0]+m.side*loss
    exit_price = path[-1][3]-m.side*loss
    carry, _, fallback = funding(rates, m.entry, m.entry+HOUR, fill, m.side)
    if fallback:
        return None
    return m.side*(exit_price-fill)-taker*(fill+exit_price)-carry


def summarize(days, scores):
    if not scores:
        return dict(status='insufficient', informative_days=0)
    plan, decline, stressed, control = map(fmean, zip(*scores))
    delta = [p-d for p,d,_,_ in scores]
    paired = by_day(days, delta)
    totals = defaultdict(float)
    for day, effect in zip(days, delta, strict=True):
        totals[day] += effect
    remaining = math.fsum(delta)-max(totals.values()) if len(totals)>1 else None
    state = 'insufficient'
    if len(scores)>=30 and paired['days']>=12:
        state = 'hold'
        if (plan>max(0,decline) and stressed>max(0,control) and remaining>0
                and paired['whole_day_p']<=.025):
            state = 'fresh_research_only'
    return dict(status=state, informative_days=paired['days'], whole_day_p=paired['whole_day_p'],
                plan_mean=plan, decline_mean=decline, incremental_mean=fmean(delta),
                stress_plan_mean=stressed, stress_decline_mean=control,
                stress_incremental_mean=stressed-control, total_without_best_day=remaining)


def study(symbol, rows, bars, rates):
    chosen, excluded = select(symbol, rows, bars)
    pairs = match(chosen)
    plans = sum(m.plan for m in chosen)
    scores, days, dropped = [], [], Counter()
    for p,d in pairs:
        paths = [window(bars, m.entry, 12) for m in (p,d)]
        if not all(paths):
            dropped['price_gap'] += 1
            continue
        score = [net(symbol,m,path,rates,factor) for factor in (1,2)
                 for m,path in zip((p,d),paths)]
        if None in score:
            dropped['missing_funding'] += 1
            continue
        scores.append(score)
        days.append(p.close//DAY)
    return dict(market=symbol, reads=len(rows), excluded=dict(excluded),
                unmatched_plans=plans-len(pairs), unmatched_declines=len(chosen)-plans-len(pairs),
                matched=len(pairs), dropped=dict(dropped), scored=len(scores), **summarize(days,scores))


if __name__ == '__main__':
    data, _ = records()
    for market in ('BTCUSD','XAUTUSD'):
        print(json.dumps(study(market, data[market], *history(market, START, END)), allow_nan=False))
