"""Private TESTNET lifecycle measurements. No order, account, prompt or event details printed."""
from collections import Counter, defaultdict
from math import ceil, isfinite
from pathlib import Path
from statistics import fmean, median
import json
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'decision-study'))
from accepted import load, net, side
from direction_study import funding
from exit_paths import mark


def quote(event):
    """Local observation time only. No assumption that a resting order just filled."""
    if not event:
        return None
    times = [event.get(k) for k in ('exchange', 'received', 'observed')]
    bid, ask = event.get('bid'), event.get('ask')
    if any(x is None or not isfinite(x) for x in [*times, bid, ask]):
        return None
    if not (0 < bid <= ask and times[0] <= times[1] <= times[2] <= times[0]+5):
        return None
    return bid, ask


def decompose(book, direction, price):
    """Positive means adverse. Shortfall from midpoint = half spread + residual."""
    bid, ask = book
    half = (ask-bid)/2
    residual = direction*(price-(ask if direction > 0 else bid))
    return half, residual, half+residual


def summarize(rows, bars, rates):
    counts, values = Counter(), defaultdict(list)

    def duration(name, a, b):
        if None in (a, b):
            counts[name+'_missing'] += 1
        elif b < a:
            counts['clock_inversions'] += 1
        else:
            values[name].append(b-a)

    def costs(name, book, d, price):
        if book is None:
            counts[name+'_missing_quote'] += 1
            return
        for key, value in zip(('half_spread', 'beyond_touch', 'from_mid'), decompose(book, d, price)):
            values[name+'_'+key].append(value)

    for r in rows:
        counts['created'] += 1
        if r['later']:
            counts['updated_after_cutoff'] += 1
            continue
        d = side(r)
        events = r['events']
        kinds = Counter(e['kind'] for e in events)

        def unique(kind):
            return next(e for e in events if e['kind'] == kind) if kinds[kind] == 1 else None

        sent = unique('SENT')
        first = next((e for e in events if e['kind'] in ('IMMEDIATE', 'FILLED')), None)
        exit_order = unique('EXIT_SENT')
        status = r['status']
        counts[status] += 1
        if not r['authorized']:
            counts['unverified_approval'] += 1
        for field, expected in [('aligned_side', True), ('aligned_plan', True), ('over_risk', False)]:
            if r[field] is None:
                counts[field+'_unknown'] += 1
            elif r[field] != expected:
                counts[field+'_disagreement'] += 1
        if sent:
            if r['expires'] is not None and sent['at'] > r['expires']:
                counts['sent_after_expiry'] += 1
            accepted = unique('ACCEPTED') or unique('IMMEDIATE')
            if accepted:
                duration('send_to_accept_seen_s', sent['at'], accepted['at'])
            counts['sent'] += 1
            duration('decision_to_send_s', r['decided'], sent['at'])
        elif status == 'REJECTED' and not kinds['SENT']:
            counts['rejected_before_send'] += 1
        else:
            counts['missing_or_duplicate_send'] += 1
        for key, event in [('send', sent), ('first_fill_seen', first),
                           ('exit_request', exit_order), ('closed_seen', unique('CLOSED'))]:
            if event:
                book = quote(event)
                if book:
                    values[key+'_spread'].append(book[1]-book[0])
                else:
                    counts[key+'_quote_unavailable'] += 1
        if kinds['MISMATCH']:
            counts['recorded_mismatch'] += 1
        if kinds['RESULT_CORRECTED']:
            counts['corrected'] += 1
        if status in ('EXPIRED', 'CANCELLED') and not r['filled']:
            counts['ended_unfilled'] += 1
            end = unique(status)
            if sent and end:
                duration('send_to_unfilled_end_s', sent['at'], end['at'])
        if not r['filled']:
            if first or r['opened'] or status in ('OPEN','CLOSED'):
                counts['inconsistent_fill'] += 1
            continue
        if not r['entry'] or not r['units'] or r['units'] < 0 or not 0 < r['filled'] <= r['contracts']:
            counts['inconsistent_fill'] += 1
            continue
        counts['filled'] += 1
        if r['filled'] < r['contracts']:
            counts['less_than_requested'] += 1
        if first and sent:
            duration('send_to_first_fill_seen_s', sent['at'], first['at'])
            if first['kind'] == 'IMMEDIATE':
                counts['immediate_seen'] += 1
            elif unique('ACCEPTED'):
                duration('accepted_to_first_fill_seen_s', unique('ACCEPTED')['at'], first['at'])
            if first['at']-sent['at'] > 60:
                counts['first_seen_over_60s'] += 1
            if r['expires'] is not None and first['at'] > r['expires']:
                counts['first_seen_after_expiry'] += 1
                duration('first_seen_past_expiry_s', r['expires'], first['at'])
        else:
            counts['missing_entry_events'] += 1
        if r['opened'] is not None:
            duration('created_to_open_s', r['created'], r['opened'])
        values['recorded_entry_vs_plan'].append(d*(r['entry']-r['planned']))
        # Reconciliation may substitute the plan if Delta supplies no average fill.
        if first and (first['kind']=='IMMEDIATE' or r['entry'] != r['planned']):
            ref = quote(sent)
            if ref and sent['observed'] > first['at']:
                counts['entry_reference_too_late'] += 1
            else:
                costs('entry', ref, d, r['entry'])
        else:
            counts['entry_price_unconfirmed'] += 1
        if status != 'CLOSED':
            continue
        if not r['closed'] or not r['opened'] or r['closed'] < r['opened'] or kinds['CLOSED'] != 1:
            counts['closure_unverified'] += 1
            continue
        duration('holding_s', r['opened'], r['closed'])
        if r['provisional'] or None in (r['fees'], r['pnl'], r['exit']):
            counts['provisional_or_incomplete'] += 1
            continue
        gross = d*(r['exit']-r['entry'])*r['units']
        if abs(gross-r['fees']-r['pnl']) > .0001:
            counts['unreconciled'] += 1
            continue
        counts['reconciled'] += 1
        values['round_trip_fee_points'].append(r['fees']/r['units'])
        if not r['managed'] or r['partial_size'] is None or r['partial_size'] or kinds['REDUCED']:
            counts['partial_or_unknown_management'] += 1
            continue
        if (exit_order and not kinds['EXIT_OTHER'] and r['managed_exit']
                and r['opened'] <= exit_order['at'] < r['closed']):
            ref = quote(exit_order)
            if ref and exit_order['observed'] > r['closed']:
                counts['exit_reference_too_late'] += 1
            else:
                costs('managed_exit', ref, -d, r['exit'])
        else:
            counts['no_single_managed_exit'] += 1
        # Reuse E3 on unreduced positions only. A target touch by itself is not a reduction.
        peak = mark(dict(r, partial_event=False), bars, rates)
        if isinstance(peak, str):
            counts['peak_excluded_'+peak.replace(' ', '_')] += 1
        elif peak > 0:
            paid, _, fallback = funding(rates, int(r['opened']), int(r['closed']), r['fill'], d)
            result = net(r)-paid
            counts['positive_peak'] += 1
            counts['finished_nonpositive'] += int(result <= 0)
            counts['funding_fallback_settlements'] += fallback
            values['best_positive_close'].append(peak)
            values['retained_positive_points'].append(max(0, min(result, peak)))
            values['surrendered_points'].append(max(0, peak-max(0, result)))
            values['retained_pct'].append(100*max(0, min(result, peak))/peak)
            if result > peak:
                counts['closed_above_peak'] += 1
        else:
            counts['no_positive_close'] += 1
    return dict(counts=dict(counts), measurements={
        name: dict(n=len(v), mean=round(fmean(v),6), median=round(median(v),6),
                   p90=round(sorted(v)[ceil(.9*len(v))-1],6))
        for name, v in values.items()})


if __name__ == '__main__':
    trades, candles, rates = load(sys.stdin)
    for market in ('BTCUSD','XAUTUSD'):
        print(json.dumps(dict(market=market, **summarize(trades[market], candles[market], rates[market])),
                         allow_nan=False, sort_keys=True))
