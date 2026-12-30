"""ADR 0189. One private assessment after the settlement buffer."""
from collections import Counter
import json
import os
from pathlib import Path
import subprocess
import time
from uuid import UUID

from study import HERE, compare, exclusion, load, outcome
from direction_study import utc

START = utc('2027-01-01')
END = utc('2027-07-01')
CUTOFF = utc('2027-07-08')
# Share of records that may lack a usable result or funding rate before a market is held.
MAX_MISSING = .05
RECEIPT = Path.home() / '.tradepilot' / 'adr-0189.json'


def snapshot():
    UUID(os.environ['TRADEPILOT_TRADING_EXCHANGE_OWNER_ID'])
    args = ['psql', '-XqAt', '-v', 'ON_ERROR_STOP=1', '-v', 'j_strategy=1',
            '-v', 'k_forward=1', '-v', f'start={START}', '-v', f'creation_end={END}',
            '-v', f'cutoff={CUTOFF}', '-f', str(HERE.parent/'execution-evidence/lifecycle.sql')]
    return subprocess.run(args, check=True, capture_output=True, text=True).stdout.splitlines()


def holds(stats, missing, fallback):
    """Name every unmet limit. One estimated exit in six months must not void the study."""
    reasons = []
    if missing > MAX_MISSING * (stats['eligible'] + missing):
        reasons.append('excluded_closed')
    if fallback > MAX_MISSING * stats['eligible']:
        reasons.append('missing_funding')
    for field, minimum in [('eligible', 150), ('changed', 30), ('days', 12)]:
        if stats[field] < minimum:
            reasons.append(field)
    for field in ('delta_R', 'double_fee_delta_R', 'delta_without_best_day_R'):
        if stats[field] is None or not stats[field] > 0:
            reasons.append(field)
    for field in ('whole_day_p', 'random_tail'):
        if stats[field] is None or not 0 <= stats[field] <= .025:
            reasons.append(field)
    return reasons


def market(rows, rates):
    counts, eligible, missing = Counter(), [], 0
    for row in rows:
        if not START <= row['created'] < END:
            raise ValueError('Creation outside registered window')
        if row['origin'] == 'FIXED':
            counts['fixed'] += 1
            continue
        reason = exclusion(row, CUTOFF)
        if not reason and row['checked'] < START:
            reason = 'early_check'
        if reason:
            counts[reason] += 1
            missing += int(row['status'] == 'CLOSED')
        else:
            eligible.append(outcome(row, rates))
    eligible.sort(key=lambda r: (r['checked'], r['sequence_no']))
    stats = compare(eligible)
    fallback = sum(r['fallback'] for r in eligible)
    reasons = holds(stats, missing, fallback)
    return dict(created=len(rows), excluded=dict(counts), excluded_closed=missing,
                fallback_settlements=fallback, sizing=stats, holds=reasons,
                verdict='HOLD' if reasons else 'INDEPENDENT_REVIEW')


def evaluate(lines):
    trades, _, rates = load(lines)
    return {symbol: market(trades[symbol], rates[symbol]) for symbol in ('BTCUSD', 'XAUTUSD')}


def run():
    if time.time() < CUTOFF:
        return 'HOLD until 2027-07-08 UTC'
    RECEIPT.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    if RECEIPT.exists():
        return 'Already assessed. Consult the private receipt.'
    # Serialize concurrent invocations and publish only a complete file.
    pending = RECEIPT.with_suffix('.pending')
    with pending.open('x') as lock:
        os.fchmod(lock.fileno(), 0o600)
        try:
            if RECEIPT.exists():
                return 'Already assessed. Consult the private receipt.'
            result = evaluate(snapshot())
            json.dump(dict(adr='0189', evaluated_at=int(time.time()), markets=result),
                      lock, allow_nan=False, indent=2)
            lock.flush()
            os.fsync(lock.fileno())
            os.link(pending, RECEIPT)
        finally:
            pending.unlink()
    return 'Private receipt saved in ~/.tradepilot/adr-0189.json'


if __name__ == '__main__':
    print(run())
