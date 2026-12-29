"""Private, offline evaluation. Input is the JSON-lines output of entry_evidence.sql."""
import json
import statistics as stats
import sys
from datetime import datetime, timezone, timedelta
import math
import random
import argparse
from collections import defaultdict


def load(lines):
    """Keep market rows and account facts in memory, never print identifiers."""
    bars, ideas = defaultdict(dict), defaultdict(list)
    plans = defaultdict(list)
    asof = json.loads(next(lines))['asof']
    for line in lines:
        row = json.loads(line)
        if isinstance(row, list):
            market, timestamp, *prices = row
            if timestamp in bars[market]:
                raise ValueError("duplicate candle")
            op, high, low, close = prices
            if timestamp % 300 or not (0 < low <= min(op, close) <= max(op, close) <= high):
                raise ValueError("invalid candle")
            bars[market][int(timestamp)] = prices
        elif 'watch' in row:
            plans[row['symbol']].append(row)
        else:
            ideas[row['symbol']].append(row)
    return asof, bars, ideas, plans


def direction(row):
    return {'LONG': 1, 'SHORT': -1}[row['direction']]


def timing(row):
    """Separate model wall time from decision-to-fill time and signed target consumption."""
    if row['acceptance'] != 'immediate' or row['opened'] is None or row['fill'] is None or row['reference'] is None:
        return None
    d = direction(row)
    width = d * (row['target'] - row['reference'])
    delay = row['opened'] - row['decided']
    if width <= 0 or delay < 0:
        return None
    move = d * (row['fill'] - row['reference'])
    return (delay, move, 100 * move / width)


def elapsed(row):
    """Direct candle close to fill, including model and pipeline work. No inferred plan close."""
    size = {'5m': 300, '15m': 900, '1h': 3600}.get(row['tf'])
    if row['acceptance'] != 'immediate' or row['plan'] or not size or row['candle'] % size or row['opened'] is None:
        return None
    close = row['candle'] + size
    if not close <= row['decided'] <= row['opened']:
        return None
    return row['opened'] - close


def decision_time(r):
    """Elapsed from direct close or plan trigger through the final decision, before any order."""
    size = {'5m': 300, '15m': 900, '1h': 3600}.get(r['tf'])
    if r['plan']:
        origin = r['triggered']
    elif size and r['candle'] % size == 0:
        origin = r['candle'] + size
    else:
        return None
    return r['decided'] - origin if origin is not None and origin <= r['decided'] else None


def second_move(r):
    """Signed points and fraction consumed during the last model check."""
    if None in (r['look_entry'], r['price_after'], r['look_target']):
        return None
    d = direction(r)
    distance = d * (r['look_target'] - r['look_entry'])
    points = d * (r['price_after'] - r['look_entry'])
    return (points, 100 * points / distance) if distance > 0 else None


def summary(values):
    valid = [x for x in values if x is not None]
    return len(valid), round(stats.median(valid), 3) if valid else None


def latency(rows, details=False):
    """Never use reconciler observation times to estimate latency."""
    for plan in (False, True):
        group = [r for r in rows if r['plan'] == plan]
        if not group:
            continue
        filled = [r for r in group if r['opened'] is not None]
        immediate = [r for r in filled if r['acceptance'] == 'immediate']
        resting = sum(r['acceptance'] == 'resting' for r in filled)
        print('plan' if plan else 'direct', len(group), 'decision seconds', summary(map(decision_time, group)),
              'model wait ms', summary(r['waited_ms' if plan else 'ms'] for r in group))
        if plan:
            moves = [v for r in group if (v := second_move(r))]
            print('final check points / %', summary(m[0] for m in moves), summary(m[1] for m in moves))
        print('filled at acceptance / later / unknown', len(immediate), resting,
              len(filled)-resting-len(immediate), 'expired unfilled / rejected / pending',
              [sum(r['opened'] is None and r['order_status'] == status for r in group)
               for status in ('EXPIRED', 'REJECTED', 'WAITING_FOR_ENTRY')])
        paired = [v for r in immediate if (v := timing(r))]
        print('acceptance only: direct close seconds', summary(map(elapsed, immediate)),
              'paired count / median post-decision seconds, points, %', len(paired),
              [round(stats.median(col), 3) for col in zip(*paired)])
        if details:
            for r in immediate:
                print('immediate IST', datetime.fromtimestamp(r['opened'], IST).isoformat(),
                      decision_time(r), elapsed(r), timing(r))


# ForwardModel profiles under ADR 0067. Tick doubles as market slippage.
PROFILES = {'BTCUSD': (.0002, .0005, .5, 1), 'XAUTUSD': (.0001, .0001, .01, .1)}


def costs(symbol, factor):
    """Taxed maker and taker rates, market loss and penetration required for a limit."""
    maker, taker, tick, spread = PROFILES[symbol]
    return maker * 1.18 * factor, taker * 1.18 * factor, (tick + spread / 2) * factor, tick


def window(bars, start, count):
    """Never bridge a missing candle."""
    keys = range(start, start + count * 300, 300)
    return [bars[k] for k in keys] if all(k in bars for k in keys) else None


def context(row, bars):
    """Only use complete candles available at the decision. Keep unknown history explicit."""
    end = int(row['decided'] // 300) * 300
    past = window(bars, end - 15 * 300, 15)
    if not past:
        return None
    atr = stats.mean(max(b[1], a[3]) - min(b[2], a[3]) for a, b in zip(past, past[1:]))
    if atr <= 0:
        return None
    # Last fifty completed UTC daily closes, excluding the current partial day.
    midnight = end // 86400 * 86400
    closes = [bars.get(midnight - 300 - i * 86400) for i in range(50)]
    trend = 'unknown'
    if all(closes):
        trend = 'with' if direction(row) * (past[-1][3] - stats.mean(c[3] for c in closes)) > 0 else 'against'
    return atr, trend


def net(row, start, path, atr, factor=1):
    """One unit, unchanged first target and stop. Stops win ties and gap through at the open."""
    d = direction(row)
    maker, taker, loss, tick = costs(row['symbol'], factor)
    target, stop = row['target'], row['stop']
    price = path[0][0]
    if not d * (target - price) > 0 or not d * (price - stop) > 0:
        return None
    fill = price + d * loss
    exit_price, rate = path[-1][3] - d * loss, taker
    for i, (op, high, low, _) in enumerate(path, 1):
        best, worst = (high, low) if d > 0 else (low, high)
        if d * (worst - stop) <= 0:
            exit_price = (op if d * (op - stop) < 0 else stop) - d * (loss + .05 * atr * factor)
            break
        if d * (best - target) >= tick:
            exit_price, rate = target, maker
            break
    settlements = (start + i * 300) // 28800 - start // 28800
    return d * (exit_price - fill) - taker * fill - rate * exit_price - settlements * .0001 * factor * fill


def group(row):
    """A score veto combined with other rules is never a score-only rejection."""
    if row['allowed']:
        return 'allowed'
    if row['low']:
        return 'score only' if row['vetoes'] == 1 else 'score plus other'
    return 'other blocks'


def payoff(row, atr, factor=1.5):
    """At decision time compare one stressed target payoff with one stressed stop loss."""
    d = direction(row)
    maker, taker, loss, tick = costs(row['symbol'], factor)
    entry = row['entry'] + d * loss
    target = row['target']
    stop = row['stop'] - d * (loss + .05 * factor * atr)
    win = d * (target - entry) - taker * entry - maker * target
    risk = d * (entry - stop) + taker * (entry + stop)
    return win, risk


def affordable(row, atr):
    """Avoid counting a positive target alone as a profitable strategy."""
    win, risk = payoff(row, atr)
    return win >= risk > 0


def later(row, path, kind):
    """Return the next executable bar after confirmation or a completed pullback and reclaim."""
    d, level = direction(row), path[0][0]
    for i, (_, high, low, close) in enumerate(path[:3]):
        best, worst = (high, low) if d > 0 else (low, high)
        if d * (best - row['target']) >= 0 or d * (worst - row['stop']) <= 0:
            return None
        if d * (close - level) > 0 and (kind == 'confirm' or d * (worst - level) < 0):
            return i + 1
    return None


def style(row):
    return row['style'] or ('legacy ' + row['hold_frame'])


def horizon(row):
    """24 holding bars from signal close, as in TrackedSignal. Only whole five-minute bars."""
    sizes = {'5m': 300, '15m': 900, '1h': 3600}
    start = (int(row['decided'] // 300) + 1) * 300
    end = row['candle'] + sizes[row['tf']] + 24 * sizes[row['hold_frame']]
    return start, int((end - start) // 300)


def study(rows, bars, asof):
    """Separate historical score regimes at the ADR-0169 merge, a proxy for rollout."""
    groups = defaultdict(list)
    for r in rows:
        era = 'pre-309' if r['decided'] < SCORE_CHANGE else 'post-309'
        groups[style(r), era].append(r)
    for key, sample in sorted(groups.items()):
        print('style / score era', key)
        cohort(sample, bars, asof)


def cohort(rows, bars, asof):
    """Compare policies using identical decision sets and end times, including abstentions."""
    gates, timing_pairs, costs_by_group = defaultdict(list), defaultdict(list), defaultdict(list)
    excluded = defaultdict(int)
    stressed_wins = []
    for row in rows:
        start, count = horizon(row)
        ctx = context(row, bars)
        path = window(bars, start, count)
        if not ctx or not path or start + count * 300 > asof:
            excluded['missing or immature'] += 1
            continue
        atr, trend = ctx
        base = net(row, start, path, atr)
        if base is None:
            excluded['outside stop or target'] += 1
            continue
        stress = net(row, start, path, atr, 1.5)
        gates[group(row)].append((base, stress))
        for name, keep in [('covers costs', payoff(row, atr, 1)[0] > 0),
                           ('covers stressed loss', affordable(row, atr))]:
            costs_by_group[group(row), name, keep].append((base, stress))
        if row['allowed']:
            stressed_wins.append(payoff(row, atr)[0])
            for kind in ('confirm', 'pullback'):
                i = later(row, path, kind)
                alt = None if i is None else net(row, start + i * 300, path[i:], atr)
                adverse = net(row, start + i * 300, path[i:], atr, 1.5) if alt is not None else 0
                timing_pairs[trend, kind].append((base, alt or 0, int(alt is not None), stress, adverse))
    print('A5 excluded', dict(excluded))
    print('A4 allowed targets with nonpositive net payoff / total',
          sum(w <= 0 for w in stressed_wins), len(stressed_wins))
    for label, groups in [('A5', gates), ('A4', costs_by_group), ('A3', timing_pairs)]:
        for key, pairs in sorted(groups.items()):
            print(label, key, len(pairs), [round(stats.mean(c), 3) for c in zip(*pairs)])


SCORE_CHANGE = datetime.fromisoformat("2026-12-28T10:03:27+05:30").timestamp()
IST = timezone(timedelta(hours=5, minutes=30))
# First complete India day after registration. Do not roll this forward between runs.
START = datetime(2026, 12, 31, tzinfo=IST).timestamp()


END = START + 60 * 86400
EVALUATE = END + 7 * 86400
UNKNOWN = object()
POLICIES = ('plain cost', 'stressed risk', 'prepared plans')


def prepared(plan, bars, asof):
    """An existing trigger is approaching within half its frozen ATR. Never enter on this alert."""
    if plan['created'] >= asof:
        return None
    if not plan['atr'] or plan['atr'] <= 0:
        return UNKNOWN
    until = min(asof, plan['ended'] or asof, plan['expiry'])
    previous = None
    first = math.ceil(plan['created'] / 300) * 300
    for ts in range(first, int(until), 300):
        if ts + 300 >= until:
            break
        if ts not in bars:
            return UNKNOWN
        op, high, low, close = bars[ts]
        if low <= plan['trigger'] <= high:
            break
        distance = abs(close - plan['trigger'])
        if previous is not None and distance < previous and distance <= .5 * plan['atr']:
            return ts + 300
        previous = distance
    return None


def alerts(plans, bars, asof, since=0):
    """Include expired and cancelled plans to avoid conditioning alerts on a future fill."""
    alerts_by_id = {}
    unknown = 0
    finished = fired = warned = hits = 0
    leads = []
    for p in plans:
        alert = prepared(p, bars, asof)
        alerts_by_id[p['watch']] = alert
        if p['ended'] is None or not since <= p['ended'] < asof:
            continue
        if alert is UNKNOWN:
            unknown += 1
            continue
        finished += 1
        fired += p['fired']
        warned += alert is not None
        if p['fired'] and alert is not None:
            hits += 1
            leads.append((p['ended'] - alert) / 60)
    print('A1 ended / fired / alerts / fired after alert / median lead minutes',
          finished, fired, warned, hits, round(stats.median(leads), 2) if leads else None)
    print('A1 unknown preparation', unknown)
    return alerts_by_id


def shuffle_probability(records, observed):
    """One-sided random-skip comparison preserving the number skipped in each style."""
    groups = defaultdict(list)
    skipped = defaultdict(int)
    for day, pnl, keep, kind in records:
        groups[kind].append(pnl)
        skipped[kind] += int(not keep)
    rng = random.Random(176)
    draws = 9999
    exceed = 0
    for _ in range(draws):
        gain = -math.fsum(x for k, values in groups.items()
                          for x in rng.sample(values, skipped[k]))
        exceed += gain >= observed - 1e-9
        # Stop only when even zero further exceedances cannot qualify. No estimated p on failure.
        if (1 + exceed) / (draws + 1) > .05 / (len(POLICIES) * len(PROFILES)):
            return None
    return (1 + exceed) / (draws + 1)


def day_probability(records, penalty):
    """One-sided check that keeps each day whole, so trades that win and lose together count once.

    A day scores how far its kept trades beat, and its skipped trades trailed, their style average.
    Without skill a day is as likely to help as to hurt, so signs are flipped by whole day. The
    penalty for unknown results lowers the observed total only.
    """
    pnl, kept = defaultdict(list), defaultdict(list)
    for _, x, keep, kind in records:
        pnl[kind].append(x)
        kept[kind].append(int(keep))
    average = {k: stats.mean(v) for k, v in pnl.items()}
    share = {k: stats.mean(v) for k, v in kept.items()}
    scores = defaultdict(float)
    for day, x, keep, kind in records:
        scores[day] += (keep - share[kind]) * (x - average[kind])
    observed = math.fsum(scores.values()) - penalty
    rng = random.Random(320)
    draws = 9999
    exceed = 0
    for _ in range(draws):
        bits = rng.getrandbits(len(scores))
        total = math.fsum(v if bits >> i & 1 else -v for i, v in enumerate(scores.values()))
        exceed += total >= observed - 1e-9
        # Same early stop as shuffle_probability: passing is already impossible.
        if (1 + exceed) / (draws + 1) > .05 / (len(POLICIES) * len(PROFILES)):
            return None
    return (1 + exceed) / (draws + 1)


def verdict(records, missing_days, asof):
    """One fixed comparison. Charge each unknown the largest absolute observed outcome."""
    if asof < EVALUATE:
        return 'HOLD until 2027-03-08 IST'
    if len(missing_days) > .05 * (len(records) + len(missing_days)):
        return 'HOLD too many missing outcomes or inputs'
    active = {r[0] for r in records}
    # Only days the filter changed. Unchanged days would hold back any filter that skips rarely.
    days = defaultdict(float)
    for day, pnl, keep, _ in records:
        if not keep:
            days[day] -= pnl
    kept = sum(keep for _, _, keep, _ in records)
    if kept < 30:
        return 'HOLD too few kept trades to judge'
    if len(records) - kept < 10:
        return 'HOLD too few skipped trades to judge'
    if len(active) < 20:
        return 'HOLD too few active days'
    penalty = max(abs(r[1]) for r in records)
    for day in missing_days:
        days[day] -= penalty
    baseline = math.fsum(r[1] for r in records)
    improvement = math.fsum(days.values())
    if improvement <= 0 or baseline + improvement <= 0 or stats.median(days.values()) <= 0:
        return 'HOLD insufficient net or daily improvement'
    p = shuffle_probability(records, improvement)
    if p is None:
        return 'HOLD random skips competitive'
    whole = day_probability(records, penalty * len(missing_days))
    if whole is None:
        return 'HOLD no steady gain across whole days'
    return f'REVIEW ONLY (p={p:.4f}, whole days p={whole:.4f})'


def forward(rows, bars, alerts_by_id, asof):
    """Keep incomplete cases local to the policies that actually depend on them."""
    cutoff = min(EVALUATE, datetime.fromtimestamp(asof, IST).replace(
        hour=0, minute=0, second=0, microsecond=0).timestamp())
    pair, missing, pending = defaultdict(list), defaultdict(list), defaultdict(int)
    alternatives = defaultdict(list)
    for r in rows:
        if (not START <= r['decided'] < min(cutoff, END) or not r['allowed']
                or r['opened'] is None or r['opened'] >= cutoff):
            continue
        day = int((r['decided'] - START) // 86400)
        ctx = context(r, bars)
        tests = {'plain cost': payoff(r, 0, 1)[0] > 0,
                 'stressed risk': affordable(r, ctx[0]) if ctx else UNKNOWN}
        if r['plan']:
            alert = alerts_by_id.get(r['plan_id'], UNKNOWN)
            tests['prepared plans'] = (UNKNOWN if alert is UNKNOWN else
                                       alert is not None and alert < r['decided'])
        unfinished = not r['closed'] or r['closed'] >= cutoff
        invalid = (unfinished or r['actual'] is None or
                   not r['decided'] <= r['opened'] <= r['closed'])
        for policy, keep in tests.items():
            if unfinished and asof < EVALUATE:
                pending[policy] += 1
            elif invalid or keep is UNKNOWN:
                missing[policy].append(day)
            else:
                pair[policy].append((day, r['actual'], keep, style(r)))
        if invalid or not ctx:
            continue
        start, count = horizon(r)
        path = window(bars, start, count)
        if not path or start + 300 * count > cutoff:
            continue
        base = net(r, start, path, ctx[0])
        if base is None:
            continue
        for kind in ('confirm', 'pullback'):
            i = later(r, path, kind)
            normal = adverse = 0
            if i is not None:
                normal = net(r, start + i * 300, path[i:], ctx[0]) or 0
                adverse = net(r, start + i * 300, path[i:], ctx[0], 1.5) or 0
            alternatives[style(r), kind, ctx[1]].append((r['actual'], base, normal, adverse))
    for policy in POLICIES:
        records = pair[policy]
        print('A6', policy, 'complete / kept / pending / unknown', len(records),
              sum(r[2] for r in records), pending[policy], len(missing[policy]),
              verdict(records, missing[policy], asof))
        if asof >= EVALUATE and records:
            print('known actual / retained / penalty points',
                  round(sum(r[1] for r in records), 3),
                  round(sum(r[1] for r in records if r[2]), 3),
                  round(len(missing[policy]) * max(abs(r[1]) for r in records), 3))
    for label, values in sorted(alternatives.items()):
        print('A6 timing', label, 'paired count / actual / simulated immediate / later / stressed later',
              len(values), [round(stats.mean(v), 3) for v in zip(*values)], 'SIMULATION ONLY')
    return pair


def report(lines, details=False):
    """Keep retrospective results frozen at registration and prospective results separate."""
    now, prices, signals, plans = load(lines)
    for symbol in PROFILES:
        rows, bars = signals[symbol], prices[symbol]
        print(symbol)
        past = [r for r in rows if r['decided'] < START and (not r['opened'] or r['opened'] < START)]
        latency(past, details)
        study(past, bars, min(START, now))
        ready = alerts(plans[symbol], bars, min(START, now))
        cutoff = datetime.fromtimestamp(now, IST).replace(hour=0, minute=0, second=0, microsecond=0).timestamp()
        cutoff = min(cutoff, END)
        if cutoff > START:
            print('Future gate diagnostics including unfilled ideas, venue unknown for skips')
            future = [r for r in rows if START <= r['decided'] < cutoff]
            study(future, bars, cutoff)
            print('New testnet fills only')
            ready = alerts(plans[symbol], bars, cutoff, START)
            fills = [r for r in future if r['opened'] is not None and r['opened'] < cutoff]
            latency(fills, details)
            study(fills, bars, cutoff)
        forward(rows, bars, ready, now)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--details', action='store_true', help='private per-fill timing, never publish')
    report(sys.stdin, parser.parse_args().details)
