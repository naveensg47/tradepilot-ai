"""Section C1. Separate recorded AI responses from engine gates and later plan reviews."""
import csv
import json
from collections import Counter, defaultdict
from pathlib import Path
import subprocess


def records():
    """Only structured fields and fixed phrase tags leave the read-only local database."""
    sql = Path(__file__).with_name('rejection.sql').read_text()
    data = subprocess.run(['psql', '-XqAt', '-v', 'ON_ERROR_STOP=1'], input=sql,
                          check=True, text=True, capture_output=True).stdout
    reads, checks = defaultdict(list), defaultdict(dict)
    for fields in csv.reader(data.splitlines()):
        if len(fields) == 1:
            row = json.loads(fields[0])
            reads[row['symbol']].append(row)
        else:
            symbol, verdict, count = fields
            checks[symbol][verdict] = int(count)
    return reads, checks


def category(r):
    """Positive direction, waiting, missing evidence and explicit declines are disjoint."""
    if r['trade'] is True:
        if r['direction'] not in ('LONG', 'SHORT'):
            return 'unknown verdict'
        if r['outcome'] == 'SIGNAL':
            return 'signal'
        return 'direction blocked' if r['gate'] else 'direction unresolved'
    if r['armed'] or r['proposed']:
        return 'waiting'
    if r['trade'] is False and not r['direction']:
        return 'decline'
    if r['gate'] == 'AI_UNAVAILABLE':
        return 'unavailable'
    return 'unknown verdict' if r['model'] or r['judged'] else 'no recorded AI'


def audit(rows):
    """Present non-exclusive mentions alongside actual recorded downstream reasons."""
    groups, mentions, blocks, engine = Counter(), Counter(), Counter(), Counter()
    risk = Counter()
    for r in rows:
        label = category(r)
        groups[label] += 1
        if label == 'decline':
            mentions.update(r['mentions'] or ['no matched phrase'])
        elif label == 'direction blocked':
            blocks[r['gate']] += 1
        elif label == 'no recorded AI':
            if r['gate'] == 'LOW_REWARD_TO_RISK':
                risk[r.get('risk_detail') or 'other'] += 1
            engine[r['gate'] or r['outcome']] += 1
    return dict(total=len(rows), categories=groups, decline_mentions=mentions,
                downstream=blocks, without_model=engine, risk_detail=risk)


if __name__ == '__main__':
    reads, checks = records()
    for symbol in ('BTCUSD', 'XAUTUSD'):
        print(symbol, json.dumps(audit(reads[symbol])), 'second looks', checks[symbol])
