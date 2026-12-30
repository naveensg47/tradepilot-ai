"""D4 and D6: check actual recorded calls without making model requests."""
import csv
import json
import math
from collections import Counter, defaultdict
from pathlib import Path
import random
import subprocess
import tempfile

from direction_study import DAY, HOUR, utc
from entry_evidence import costs

ROOT = Path(__file__).resolve().parents[2]
START, END = utc('2026-12-11'), utc('2026-12-30')
WINDOW = 36 * HOUR


def query(sql):
    """A local read-only snapshot. Caller supplies constant SQL only."""
    command = 'BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY; SET LOCAL TIME ZONE \'UTC\'; ' + sql + ' ROLLBACK;'
    raw = subprocess.run(['psql','-XqAt','-v','ON_ERROR_STOP=1'], input=command, text=True,
                         capture_output=True, check=True).stdout
    return list(csv.reader(raw.splitlines()))


def evidence(symbol):
    """Only structured call fields leave SQL. No rationale, account or trade identifiers."""
    assert symbol in ('BTCUSD','XAUTUSD')
    rows = query(f"""
      COPY (SELECT 'C',extract(epoch FROM decided_at),j->>'level',j->>'expect',j->>'target'
        FROM analysis_run a CROSS JOIN LATERAL jsonb_array_elements(
        CASE WHEN jsonb_typeof(ai_judgement->'levelCalls')='array'
        THEN ai_judgement->'levelCalls' ELSE '[]'::jsonb END) WITH ORDINALITY e(j,n)
        WHERE symbol='{symbol}' AND decided_at>=to_timestamp({START})
        AND decided_at<to_timestamp({END}) ORDER BY decided_at,id,n) TO STDOUT WITH CSV;
      COPY (SELECT 'B',extract(epoch FROM open_time)::bigint,open,high,low,close FROM candle
        WHERE symbol='{symbol}' AND timeframe='5m' AND open_time>=to_timestamp({START})
        AND open_time<to_timestamp({END}) ORDER BY open_time) TO STDOUT WITH CSV;
    """)
    bars, calls = {}, []
    for tag, stamp, *data in rows:
        if tag == 'B':
            t = int(stamp)
            if t % 300 or t in bars:
                raise ValueError('invalid candle grid')
            bars[t] = tuple(map(float, data))
        else:
            calls.append((stamp, float(data[0]), data[1], float(data[2])))
    return bars, calls


def native_score(symbol, calls, bars):
    """Compile the six pure production types and dependencies without starting the app."""
    source = ROOT / 'backend/modules'
    roots = [source / m / 'src/main/java' for m in ('signal','analysis','common')]
    lines = [('C', *c) for c in calls] + [('B', t, *bars[t]) for t in sorted(bars)]
    with tempfile.TemporaryDirectory() as classes:
        subprocess.run(['javac','-proc:none','-sourcepath',':'.join(map(str, roots)),
                        '-d',classes,str(Path(__file__).with_name('LevelAudit.java'))],check=True)
        output = subprocess.run(['java','-cp',classes,'LevelAudit',symbol],
                                input=''.join(','.join(map(str, row))+'\n' for row in lines),
                                capture_output=True, text=True, check=True).stdout
    return [(calls[int(i)], result, int(end)) for i, result, end in csv.reader(output.splitlines())]


def strict(call, bars, end, tick):
    """For a directional win, verify the crossing path. A same-bar-only poke is ambiguous."""
    stamp, level, kind, target = call
    if kind == 'BREAK':
        return 'correct' if abs(target-level) >= tick else 'ambiguous'
    first = math.ceil(float(stamp)/300)*300
    for t in range(first, end, 300):
        _, high, low, _ = bars[t]
        through = high-level if target < level else level-low
        if through >= tick-1e-8:
            if kind == 'TURN_BACK':
                return 'incorrect' if t+300 < end else 'ambiguous'
            return 'correct' if t+300 < end else 'ambiguous'
    return 'correct' if kind == 'TURN_BACK' else 'incorrect'


def day_test(effects):
    """One sign per decision day. Enumerate small samples, otherwise use seeded draws."""
    vals = [v for v in effects.values() if abs(v) > 1e-10]
    total = math.fsum(vals)
    if len(vals) <= 12:
        draws = 1 << len(vals)
        hits = sum(math.fsum(v if mask & (1<<i) else -v for i,v in enumerate(vals))
                   >= total-1e-9 for mask in range(draws))
        return len(vals), hits/draws
    rng = random.Random(180)
    hits = sum(math.fsum(v if rng.getrandbits(1) else -v for v in vals) >= total-1e-9
               for _ in range(9999))
    return len(vals), (1+hits)/10000


def summarize(scored, bars, tick):
    """Keep ambiguous calls in the resolved denominator with zero strict credit."""
    types, effects, results = defaultdict(Counter), defaultdict(int), Counter()
    for call, result, end in scored:
        results[result] += 1
        if result not in ('RIGHT','WRONG'):
            continue
        counts = types[call[2]]
        counts[result] += 1
        label = strict(call,bars,end,tick) if result == 'RIGHT' else 'incorrect'
        counts[label] += 1
        effects[int(float(call[0]))//DAY] += 1 if label == 'correct' else -1
    n = results['RIGHT'] + results['WRONG']
    k = sum(c['correct'] for c in types.values())
    days, p = day_test(effects)
    lower = None
    if n:
        z = 2.326347874
        lower = (k+z*z/2-z*math.sqrt(k*(n-k)/n+z*z/4))/(n+z*z)
    return dict(results=results, by_call=types, resolved=n, strict_correct=k,
                lower99=lower, days=days, day_p=p,
                screen=bool(n>=30 and days>=8 and lower>.5 and p<=.0125))


def report(symbol):
    bars, calls = evidence(symbol)
    mature = [c for c in calls if float(c[0])+WINDOW <= END]
    valid = [c for c in mature if all(t in bars for t in range(
        math.ceil(float(c[0])/300)*300, math.ceil(float(c[0])+WINDOW), 300))]
    scored = native_score(symbol, valid, bars)
    return dict(raw=len(calls), immature=len(calls)-len(mature), gaps=len(mature)-len(valid),
                repeats_or_replaced=len(valid)-len(scored),
                **summarize(scored,bars,costs(symbol,1)[3]))


if __name__ == '__main__':
    for market in ('BTCUSD','XAUTUSD'):
        print(market,json.dumps(report(market)))
