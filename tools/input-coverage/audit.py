"""Section L. Inspect research timestamps only, never observed values or outcomes."""
from collections import defaultdict
from datetime import datetime, timezone
from decimal import Decimal
import json
from pathlib import Path
import subprocess
import sys

TOOLS = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(TOOLS / 'strategy-evidence'))
sys.path.insert(0, str(TOOLS / 'decision-study'))
from countertrend import FIRST, LAST, MAX_MISSING, sweep
from direction_study import DAY, HOUR, funding, observations
from opportunity_rank import make_rule
from forward import START, CUTOFF

WARM = FIRST - 58 * DAY
MARKETS = ('BTCUSD', 'XAUTUSD')


def snapshot():
    # Same source and warm-up as direction_study.history. Stop at completed slots.
    sql = f"""
    BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
    SET LOCAL statement_timeout = '30s';
    SELECT floor(extract(epoch FROM current_timestamp))::bigint;
    SELECT symbol,extract(epoch FROM open_time)
    FROM research_candle
    WHERE source='delta:api.india.delta.exchange' AND (
      (symbol IN ('BTCUSD','XAUTUSD') AND timeframe='5m'
       AND open_time >= to_timestamp({WARM}) AND open_time < to_timestamp({LAST})
       AND open_time + interval '5 minutes' <= current_timestamp)
      OR (symbol IN ('FUNDING:BTCUSD','FUNDING:XAUTUSD') AND timeframe='1h'
       AND open_time >= to_timestamp({WARM}) AND open_time < to_timestamp({CUTOFF})
       AND open_time + interval '1 hour' <= current_timestamp));
    ROLLBACK;
    """
    return subprocess.run(['psql','-XqAt','-v','ON_ERROR_STOP=1'], input=sql,
                          capture_output=True, check=True, text=True).stdout.splitlines()


def iso(t):
    return datetime.fromtimestamp(t, timezone.utc).isoformat()


def coverage(stamps, start, end, step):
    expected = range(start, end, step)
    first = None
    missing = longest = run = 0
    for t in expected:
        if t in stamps:
            run = 0
            continue
        if first is None:
            first = iso(t)
        missing += 1
        run += 1
        longest = max(longest, run)
    return dict(expected=len(expected), missing=missing, first_missing=first, longest_gap_slots=longest)


def carry(rates, start, end):
    if end <= start:
        return dict(settlements=0, uncovered=0)
    # Dummy rates. Only presence in the registered lookback matters.
    _, n, missing = funding({t:0 for t in rates}, start, end, 1, 1)
    return dict(settlements=n, uncovered=missing)


def dependencies(symbol, stamps, finish):
    # Strictly increasing synthetic OHLC prevents ties and flat paths. Reuse the
    # actual access patterns, including B5's rolling history. Never simulate P&L.
    bars = {t:(t,)*4 for t in stamps}
    gaps = {}
    for name, rule in [('B2', sweep), ('B5', make_rule(symbol))]:
        def accesses(t, data, side):
            rule(t, data, side)
            return False, ()
        _, omitted = observations(symbol, FIRST, finish, bars, {}, accesses)
        gaps[name] = omitted.get('gap', 0)
    return gaps


def market(symbol, stamps, rates, now):
    finish = min(LAST, now // HOUR * HOUR)
    gaps = dependencies(symbol, stamps, finish)
    # Best-case timestamp availability with no repairs to elapsed slots.
    next_slot = max(WARM, now // 300 * 300)
    projected = dependencies(symbol, stamps.union(range(next_slot, LAST, 300)), LAST)
    limit = int(MAX_MISSING * ((LAST-FIRST)//HOUR))
    edges = [iso(t) for t in (FIRST, LAST-300) if t+300 <= now and t not in stamps]
    k_end = min(now // HOUR * HOUR, CUTOFF)
    return dict(
        symbol=symbol,
        B=dict(locked=now < LAST, completed_hours=max(0,(finish-FIRST)//HOUR),
               bars=coverage(stamps, WARM, min(now//300*300, LAST), 300),
               missing_boundaries=edges, hours_missing_inputs=gaps, full_window_gap_limit=limit,
               projected_missing_hours=projected,
               repair_needed=[k for k,v in projected.items() if v>limit or edges],
               funding=carry(rates, FIRST, finish)),
        K=dict(locked=now < CUTOFF, funding=carry(rates, START, k_end),
               hourly=coverage(rates, START-DAY, k_end, HOUR)))


def report(lines):
    now = int(lines[0])
    records = defaultdict(set)
    for row in lines[1:]:
        name, raw = row.split('|')
        is_rate = name.startswith('FUNDING:')
        step = HOUR if is_rate else 300
        t = Decimal(raw)
        if (name.removeprefix('FUNDING:') not in MARKETS or not t.is_finite() or
                t % step or not WARM <= t < (CUTOFF if is_rate else LAST) or
                t+step > now or t in records[name]):
            raise ValueError('Invalid, incomplete or duplicate timestamp')
        records[name].add(int(t))
    return dict(database_utc=iso(now), markets=[
        market(s, records[s], records['FUNDING:'+s], now) for s in MARKETS])


if __name__ == '__main__':
    print(json.dumps(report(snapshot()), indent=2))
