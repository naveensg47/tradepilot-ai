"""Read local application logs on stdin. Emit only aggregate judge-attempt metadata."""
from collections import Counter, defaultdict
import json
import math
import re
import sys

EVENT = re.compile(
    r"AI_READ_V1 id=([0-9a-f-]{36}) symbol=([A-Z0-9_-]{1,32}) frame=([0-9]+[mhd]) "
    r"candle=(-?\d{1,15}) route=(OWN|SETUP) strong=([A-Z_]{1,32}) strong_ms=(\d{1,15}) "
    r"standard=([A-Z_]{1,32}) standard_ms=(\d{1,15}) outcome=([A-Z_]{1,32}) elapsed_ms=(\d{1,15})$"
)


def timing(rows, candles):
    # Keep all calls on a repeated candle together. Log order need not be call order.
    costs = {}
    for candle, strong, sm, usual, um, result, elapsed in rows:
        path = "fallback" if strong != "NONE" and usual != "NONE" else "single"
        key = ("repeated" if candles[candle] > 1 else "unique") + "_" + path
        bucket = costs.setdefault(key, Counter())
        bucket.update(decisions=1, judged=int(result == "JUDGED"), elapsed_ms=elapsed,
                      adapter_ms=sm + um, elapsed_outside_adapters_ms=max(0, elapsed-sm-um),
                      inconsistent_clocks=int(sm + um > elapsed))
    return costs


def summary(lines):
    seen = set()
    groups = defaultdict(list)
    invalid = duplicates = 0
    for line in lines:
        if "AI_READ_V1 " not in line:
            continue
        match = EVENT.search(line.rstrip())
        if not match:
            invalid += 1
            continue
        uid, symbol, frame, candle, route, strong, sm, usual, um, result, elapsed = match.groups()
        if uid in seen:
            duplicates += 1
            continue
        seen.add(uid)
        groups[symbol, frame, route].append(
            (int(candle), strong, int(sm), usual, int(um), result, int(elapsed))
        )
    records = []
    for (symbol, frame, route), rows in sorted(groups.items()):
        attempts = [r for r in rows if r[1] != "NONE" or r[3] != "NONE"]
        candles = Counter(r[0] for r in attempts)
        fallback = [r for r in attempts if r[1] != "NONE" and r[3] != "NONE"]
        latencies = sorted(r[6] for r in attempts)
        records.append(dict(
            symbol=symbol, frame=frame, route=route, decisions=len(rows),
            without_attempt=len(rows)-len(attempts),
            adapter_attempts=len(attempts)+len(fallback),
            fallbacks=len(fallback), fallback_judged=sum(r[5] == "JUDGED" for r in fallback),
            extra_same_candle_decisions=sum(n-1 for n in candles.values()),
            strong_ms=sum(r[2] for r in rows), standard_ms=sum(r[4] for r in rows),
            p95_elapsed_ms=latencies[math.ceil(.95*len(latencies))-1] if latencies else None,
            timing=timing(attempts, candles),
            outcomes=dict(Counter(r[5] for r in rows)),
        ))
    return dict(malformed=invalid, duplicate_log_lines=duplicates, groups=records)


if __name__ == "__main__":
    print(json.dumps(summary(sys.stdin), indent=2, sort_keys=True))
