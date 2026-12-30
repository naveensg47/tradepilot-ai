"""M. Local, insert-only maintenance of closed Delta research candles."""
import argparse
from collections import defaultdict
from decimal import Decimal
import json
import subprocess
import time
from urllib.parse import urlencode
from urllib.request import urlopen

from audit import WARM, MARKETS, HOUR, carry, coverage, iso

SOURCE = 'delta:api.india.delta.exchange'
SERIES = {(prefix+s, frame): step for s in MARKETS for prefix, frame, step in
          [('', '5m', 300), ('', '1h', HOUR), ('FUNDING:', '1h', HOUR)]}


def sql(statement):
    return subprocess.run(['psql','-XqAt','-v','ON_ERROR_STOP=1'], input=statement,
                          capture_output=True, text=True, check=True).stdout.splitlines()


def snapshot():
    rows = sql(f"""
    BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
    SET LOCAL statement_timeout='30s';
    SELECT floor(extract(epoch FROM current_timestamp))::bigint;
    SELECT symbol,timeframe,extract(epoch FROM open_time),source='{SOURCE}'
    FROM public.research_candle WHERE open_time>=to_timestamp({WARM})
      AND open_time<current_timestamp AND timeframe IN ('5m','1h')
      AND symbol IN ('BTCUSD','XAUTUSD','FUNDING:BTCUSD','FUNDING:XAUTUSD');
    ROLLBACK;
    """)
    now = min(int(rows[0]), int(time.time()))
    present, foreign = defaultdict(set), defaultdict(set)
    for line in rows[1:]:
        symbol, frame, raw, ours = line.split('|')
        key = symbol, frame
        if key not in SERIES:
            continue
        stamp = Decimal(raw)
        if stamp % SERIES[key]:
            raise ValueError('Off-grid research timestamp')
        (present if ours == 't' else foreign)[key].add(int(stamp))
    return now, present, foreign


def fetch(key, start, stop):
    symbol, frame = key
    query = urlencode(dict(resolution=frame, symbol=symbol, start=start, end=stop))
    for attempt in range(3):
        try:
            with urlopen('https://api.india.delta.exchange/v2/history/candles?'+query,
                         timeout=20) as response:
                data = json.load(response, parse_float=Decimal)
            break
        except OSError:
            if attempt == 2:
                raise
            time.sleep(2**attempt)
    if data.get('success') is not True or not isinstance(data.get('result'), list):
        raise ValueError('Invalid public history response')
    return data['result']


def collect(key, missing, get=fetch):
    step = SERIES[key]
    values = {}
    while missing:
        start = min(missing)
        stop = min(start+1999*step, max(missing)+step)
        for item in get(key, start, stop):
            t = item['time']
            if type(t) is not int or t % step:
                raise ValueError('Invalid candle timestamp')
            if not start <= t < stop or t not in missing:
                continue
            v = item.get('volume')
            row = tuple(Decimal(str(x)) for x in (item['open'],item['high'],item['low'],
                                                  item['close'], 0 if v is None else v))
            op, hi, lo, close, volume = row
            if (not all(x.is_finite() for x in row) or volume < 0 or
                    not lo <= op <= hi or not lo <= close <= hi or
                    (not key[0].startswith('FUNDING:') and lo <= 0)):
                raise ValueError('Invalid candle values')
            if values.setdefault(t, row) != row:
                raise ValueError('Conflicting source duplicates')
        missing = {t for t in missing if t >= stop}
        if missing:
            time.sleep(.3)
    return values


def recover(key, missing, get):
    # Some history pages omit bars near their edges. Retry only residual gaps
    # with wider context. The original closed-slot allowlist still controls writes.
    rows = collect(key, missing, get)
    residual = missing - rows.keys()
    if residual:
        step = SERIES[key]
        def overlap(series, start, stop):
            # Bound expanded pages to the public API limit.
            pad = min(24, (1999-(stop-start)//step)//2)
            return get(series, start-pad*step, min(stop+pad*step, int(time.time())//step*step))
        rows.update(collect(key, residual, overlap))
    return rows


def insert(batch):
    lines = []
    for (symbol, frame), rows in batch.items():
        for t, values in rows.items():
            lines.append('|'.join(map(str, (symbol, frame, t, *values))))
    if not lines:
        return 0
    # COPY carries validated numeric data and allowlisted labels, never SQL text.
    result = sql(f"""BEGIN;
    SET LOCAL lock_timeout='3s';
    SET LOCAL statement_timeout='45s';
    CREATE TEMP TABLE staged (symbol text, frame text, stamp bigint, op numeric,
      hi numeric, lo numeric, closing numeric, vol numeric) ON COMMIT DROP;
    COPY staged FROM STDIN WITH (DELIMITER '|');
{chr(10).join(lines)}
\\.
    WITH added AS (
      INSERT INTO public.research_candle
        (symbol,timeframe,open_time,open,high,low,close,volume,source)
      SELECT symbol,frame,to_timestamp(stamp),op,hi,lo,closing,vol,'{SOURCE}'
      FROM staged
      WHERE to_timestamp(stamp)+CASE WHEN frame='5m' THEN interval '5 minutes'
                                     ELSE interval '1 hour' END <= current_timestamp
      ON CONFLICT (symbol,timeframe,open_time) DO NOTHING RETURNING 1
    ) SELECT count(*) FROM added;
    COMMIT;""")
    return int(result[0])


def run(apply=False, get=fetch, machine=False):
    inserted = 0
    missing_counts = {}
    now, present, foreign = snapshot()
    batch = {}
    if apply:
        for key, step in SERIES.items():
            missing = set(range(WARM, now//step*step, step))-present[key]-foreign[key]
            batch[key] = recover(key, missing, get)
        inserted = insert(batch)
        if not machine:
            print('Inserted', inserted)
        _, present, foreign = snapshot()
    if not machine:
        print('Checked at', iso(now))
    complete = True
    for key, step in SERIES.items():
        end = now//step*step
        slots = {t for t in present[key] if t < end}
        stats = coverage(slots, WARM, end, step)
        stats['latest_open'] = iso(max(slots)) if slots else None
        stats['foreign_slots'] = sum(t < end for t in foreign[key])
        if key[0].startswith('FUNDING:'):
            stats.update(carry(slots, WARM, end))
        missing_counts[' '.join(key)] = stats['missing']
        if not machine:
            print(*key, json.dumps(stats))
        if stats['missing']:
            complete = False
    if machine:
        print(json.dumps(dict(checked=now, inserted=inserted, missing=missing_counts)))
    return complete


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apply', action='store_true', help='fetch public gaps and insert missing rows')
    parser.add_argument('--json', action='store_true', help='emit aggregate status for monitoring')
    args = parser.parse_args()
    if not run(args.apply, machine=args.json):
        raise SystemExit(2)
