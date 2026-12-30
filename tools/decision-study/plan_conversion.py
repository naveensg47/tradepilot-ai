"""ADR 0191. Private aggregate diagnostics for original AI waiting plans."""
from collections import Counter, defaultdict
import json
import math
from statistics import median
import sys

from accepted import START, END
from entry_evidence import costs

MARKETS = ('BTCUSD','XAUTUSD')


def path(r, bars, start, end, after_stop=False):
    """Only full minutes. Stop and trigger in the same candle have unknown order."""
    slots = range(math.ceil(start/60)*60, math.floor(end/60)*60, 60)
    if end > END:
        return 'censored', None, None
    if not slots:
        return 'no_full_minute', None, None
    if any(t not in bars for t in slots):
        return 'missing', None, None
    sign = 1 if r['direction']=='LONG' else -1
    safe = sign*(r['armed']-r['stop']) > 0
    closest = math.inf
    for t in slots:
        low, high = bars[t]
        gap = r['trigger']-high if r['trigger']>=r['armed'] else low-r['trigger']
        closest = min(closest,gap)
        stop = safe and not after_stop and (low<=r['stop'] if sign==1 else high>=r['stop'])
        if stop and gap<=0:
            return 'ambiguous', None, None
        if stop:
            return 'stop_first', None, None
        if gap<=0:
            return 'touch', t+60, None
    return 'no_touch', None, closest


def execution(r, groups, metrics):
    review = groups['review']
    if not r['verdict']:
        review['not_recorded'] += 1
    elif not r['review_ok'] or r['reviewed'] < r['closed'] or r['waited_ms'] < 0:
        review['invalid'] += 1
    else:
        review[r['verdict']] += 1
        metrics['review_seconds'].append(r['waited_ms']/1000)
    if r['shared'] or not r['decision_ok'] or r['decided'] < r['closed']:
        return 'unverified_decision'
    metrics['claim_to_decision_seconds'].append(r['decided']-r['closed'])
    if r['outcome'] != 'SIGNAL':
        groups['rejection'][r['gate'] or 'unknown'] += 1
        return 'rejected'
    groups['conversion']['signal'] += 1
    if r['checked'] is None:
        return 'no_owner_check'
    if r['checked'] < r['decided']:
        return 'bad_check_clock'
    if r['mode'] != 'EXCHANGE':
        return 'non_exchange'
    if not r['allowed']:
        groups['owner_veto'][r['veto'] or 'unknown'] += 1
        return 'veto'
    groups['conversion']['allowed'] += 1
    if r['ordered'] is None:
        return 'no_testnet_order'
    if not r['trade_ok'] or r['ordered'] < r['checked']:
        return 'invalid_order'
    groups['conversion']['order'] += 1
    if r['later']:
        return 'later_update'
    if not r['filled'] and r['opened'] is None:
        return 'no_fill'
    if (not r['filled'] or not 0 < r['filled'] <= r['contracts'] or r['opened'] is None
            or not r['ordered'] <= r['opened'] < END):
        return 'invalid_fill'
    groups['conversion']['fill'] += 1
    metrics['order_to_open_seconds'].append(r['opened']-r['ordered'])
    fill = r['fill']
    if not fill or not math.isfinite(fill) or fill<=0:
        return 'fill_without_price'
    sign = 1 if r['direction']=='LONG' else -1
    _, taker, loss, _ = costs(r['symbol'],1)
    exit_price = r['target']-sign*loss
    room = sign*(exit_price-fill)-taker*(fill+exit_price)
    metrics['adverse_fill_points'].append(sign*(fill-r['trigger']))
    metrics['net_target_room_points'].append(room)
    return 'positive_room' if room>0 else 'nonpositive_room'


def summarize(symbol, reads, plans, bars):
    groups, metrics = defaultdict(Counter), defaultdict(list)
    for r in plans:
        if r['copies']!=1 or not START<=r['created']<END:
            raise ValueError('Invalid plan linkage or window')
        if r['retry'] or not r['verified']:
            groups['excluded']['retry' if r['retry'] else 'source'] += 1
            continue
        counts = groups['conversion']
        counts['armed'] += 1
        closed, expiry = r['closed'], r['expiry']
        if closed is None or closed>=END:
            groups['state']['censored'] += 1
            continue
        if (closed<r['created'] or expiry<=r['created']
                or (r['status']=='FIRED' and closed>=expiry)
                or (r['detail']=='timeout' and closed<expiry)):
            groups['state']['bad_clock'] += 1
            continue
        state = r['status']
        if state in ('EXPIRED','REPLACED'):
            state += '_'+r['detail']
        groups['state'][state] += 1
        if r['atr']>0:
            metrics[state+'_distance_atr'].append(abs(r['trigger']-r['armed'])/r['atr'])
        if state=='FIRED':
            counts['fired'] += 1
            groups['fired_exit'][execution(r,groups,metrics)] += 1
            event, at, _ = path(r,bars,r['created'],min(expiry,closed))
            groups['before_claim'][event] += 1
            if at is not None:
                metrics['bar_end_to_claim_seconds'].append(closed-at)
        elif state=='EXPIRED_timeout':
            event, _, gap = path(r,bars,r['created'],expiry)
            groups['before_timeout'][event] += 1
            if gap is not None and r['atr']>0:
                metrics['remaining_atr'].append(gap/r['atr'])
            first = math.ceil(expiry/60)*60
            later = path(r,bars,first,first+900)[0]
            groups['after_timeout'][later] += 1
            groups['timeout_transition'][event+' to '+later] += 1
        elif state=='STOPPED_OUT_FIRST':
            groups['after_stop'][path(r,bars,closed,expiry,True)[0]] += 1
    return dict(symbol=symbol, reads=reads, plan_rows=len(plans), groups=groups,
                metrics={k:dict(n=len(v),median=median(v)) for k,v in metrics.items()})


def report(lines):
    plans, bars, reads = defaultdict(list), defaultdict(dict), {}
    for line in lines:
        row = json.loads(line)
        if isinstance(row,list):
            symbol,t,lo,hi = row
            if (t in bars[symbol] or t%60 or not START<=t<END
                    or not 0<lo<=hi<math.inf):
                raise ValueError('Invalid minute history')
            bars[symbol][t] = lo,hi
        elif 'proposing_reads' in row:
            reads[row['symbol']] = {k:row[k] for k in ('proposing_reads','armed_reads')}
        else:
            plans[row['symbol']].append(row)
    for s in MARKETS:
        yield summarize(s,reads.get(s,dict(proposing_reads=0,armed_reads=0)),plans[s],bars[s])


if __name__ == '__main__':
    for result in report(sys.stdin):
        print(json.dumps(result,allow_nan=False))
