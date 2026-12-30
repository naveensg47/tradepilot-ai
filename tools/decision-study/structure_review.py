"""C2. One registered missed-entry diagnostic using recorded, not reconstructed, structure."""
from collections import defaultdict, Counter
import json
import math

from direction_study import DAY, HOUR, compare, history, outcome, utc
from opportunity_rank import trend
from rejection import category, records

START, END = utc('2026-12-11'), utc('2026-12-30')


def structure(row):
    """Distinguish a directional agreement from a disagreement or an incomplete read."""
    local, higher = row['local_structure'], row['higher_structure']
    if not local or not higher:
        return 'unknown'
    if local not in ('UP','DOWN') or higher not in ('UP','DOWN'):
        return 'non-directional'
    if local != higher:
        return 'opposed'
    return local


def first_reads(rows):
    """Choose once before seeing response or alignment. Never substitute another read."""
    first = {}
    for row in sorted(rows, key=lambda r: r['decided']):
        close = row['boundary']
        if (row['model'] and row['seconds'] == 300 and close % 300 == 0
                and START <= close <= row['decided'] < min(END, close+300)
                and row['gate'] != 'LATE_CLOSE'):
            first.setdefault(int(close // HOUR)*HOUR, row)
    return first


def replay(symbol, rows, bars, rates):
    """Return complete price paths and disclose every exclusion before comparing outcomes."""
    exclusions = Counter()
    paths = []
    for hour, row in first_reads(rows).items():
        state = structure(row)
        if state not in ('UP','DOWN'):
            exclusions[state] += 1
            continue
        start = (int(row['decided']//300)+1)*300
        end = hour + HOUR
        if start >= end:
            exclusions['no entry left'] += 1
            continue
        try:
            close = int(row['boundary'])
            if row['price'] is None or not math.isclose(
                    row['price'], bars[close-300][3], rel_tol=0, abs_tol=1e-8):
                exclusions['close mismatch'] += 1
                continue
            daily = trend(close, bars)
            path = [bars[k] for k in range(start, end, 300)]
        except KeyError:
            exclusions['missing history or trend'] += 1
            continue
        side = 1 if state == 'UP' else -1
        # B1 charges funding through t+1h. Delay entry within that hour; there is
        # no eight-hour settlement strictly between the two entry timestamps.
        result = outcome(symbol, rates, hour, path, side)
        week = (hour // DAY + 3)//7
        paths.append((row, (week, (side, daily)), path, result))
    return paths, exclusions


def review(symbol, rows, bars, rates):
    """Use B1's exact expectation and matched draws, never its promotion flag."""
    paths, exclusions = replay(symbol, rows, bars, rates)
    groups = defaultdict(list)
    for row, key, path, result in paths:
        groups[key].append((category(row) == 'decline', [result]))
    stats = compare(groups)
    stats.pop('lead')
    stats['eligible'] = len(paths)
    stats['excluded'] = exclusions
    stats['decline_structure_all_frames'] = Counter(
        structure(r) for r in rows if category(r) == 'decline')
    # Compare explicit refusals only among reads with a known immediate or waiting answer.
    answers = defaultdict(Counter)
    for r in rows:
        label = category(r)
        if label in ('decline', 'waiting', 'direction blocked', 'direction unresolved', 'signal'):
            answers[structure(r)][label] += 1
    stats['answers_all_frames'] = answers
    stats['selected_without_alternatives'] = sum(
        len(g) for g in groups.values() if all(selected for selected, _ in g))
    return stats


if __name__ == '__main__':
    reads, _ = records()
    for market in ('BTCUSD','XAUTUSD'):
        print(market, json.dumps(review(market, reads[market], *history(market, START, END))))
