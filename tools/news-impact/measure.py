"""Measures how far bitcoin and gold moved after each past US release (ADR-0167).

Reads releases.csv (when each release came out) and one-minute prices from Binance's public
archive, and writes the two files the app ships with:

    news-impact.csv         one row per release and market
    news-impact-normal.csv  the same measurement on ordinary days, per kind and market

Run: python3 measure.py <download folder>      (needs numpy; about 130 MB of prices)
"""

import csv
import datetime as dt
import io
import pathlib
import sys
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from zoneinfo import ZoneInfo

import numpy as np

HERE = pathlib.Path(__file__).parent
OUT = HERE / "../../backend/modules/context/src/main/resources/news-impact"
ARCHIVE = "https://s3-ap-northeast-1.amazonaws.com/data.binance.vision/data/spot"
NEW_YORK = ZoneInfo("America/New_York")
# PAXG is a token backed by one ounce of gold. It has minute prices for all three years.
MARKETS = {"BTCUSD": "BTCUSDT", "XAUTUSD": "PAXGUSDT"}
# The big three: a smaller release at the same minute says nothing about itself.
BIG = ("CPI", "JOBS", "FOMC")
# Good Friday: gold is closed although some US numbers still come out.
GOLD_CLOSED = {"2024-03-29", "2025-04-18", "2026-04-03"}
US_HOLIDAYS = set(
    """2024-01-01 2024-01-15 2024-02-19 2024-05-27 2024-06-19 2024-07-04 2024-09-02 2024-11-28
    2024-12-25 2025-01-01 2025-01-20 2025-02-17 2025-05-26 2025-06-19 2025-07-04 2025-09-01
    2025-11-27 2025-12-25 2026-01-01 2026-01-19 2026-02-16 2026-05-25 2026-06-19 2026-07-03
    2026-09-07 2026-11-26 2026-12-25""".split()
)


def files(symbol, first, last):
    """Archive names: whole months, then single days for the month still running."""
    month = dt.date(first.year, first.month, 1)
    while (month.year, month.month) < (last.year, last.month):
        yield f"{ARCHIVE}/monthly/klines/{symbol}/1m/{symbol}-1m-{month:%Y-%m}.zip"
        month = (month + dt.timedelta(32)).replace(day=1)
    while month <= last:
        yield f"{ARCHIVE}/daily/klines/{symbol}/1m/{symbol}-1m-{month}.zip"
        month += dt.timedelta(1)


def download(folder, url):
    """Fetches one archive file unless it is there already."""
    path = folder / url.rsplit("/", 1)[1]
    if not path.exists():
        with urllib.request.urlopen(url, timeout=60) as answer:
            path.write_bytes(answer.read())
    return path


def load(folder, symbol, first, last):
    """Returns (start second, closing price per minute); a minute without trades keeps the last."""
    with ThreadPoolExecutor(6) as pool:
        paths = list(pool.map(lambda u: download(folder, u), files(symbol, first, last)))
    times, closes = [], []
    for path in paths:
        with zipfile.ZipFile(path) as z:
            for row in csv.reader(io.TextIOWrapper(z.open(z.namelist()[0]), "ascii")):
                if row[0].isdigit():
                    # Milliseconds until the end of 2024, microseconds after.
                    times.append(int(row[0]) // (1_000_000 if len(row[0]) > 13 else 1000))
                    closes.append(float(row[4]))
    start = min(times)
    at = (np.array(times) - start) // 60
    filled = np.full(at.max() + 1, np.nan)
    filled[at] = closes
    seen = np.maximum.accumulate(np.where(np.isnan(filled), 0, np.arange(len(filled))))
    return start, filled[seen]


def measure(prices, moment):
    """Percent moves from the last price before the release, or None without prices.

    Returns the furthest distance either way within 15 and 60 minutes, then where the price stood
    after 1 and 4 hours.
    """
    start, close = prices
    i = (moment - start) // 60
    if i < 1 or i + 240 > len(close):
        return None
    path = (close[i : i + 240] / close[i - 1] - 1) * 100
    return np.abs(path[:15]).max(), np.abs(path[:60]).max(), path[59], path[239]


def ordinary(prices, clock, taken):
    """The typical 15 and 60 minute move at a time of day on working days without a release."""
    moves = []
    day = min(taken).astimezone(NEW_YORK).date()
    end = max(taken).astimezone(NEW_YORK).date()
    while day <= end:
        moment = dt.datetime.combine(day, clock, NEW_YORK)
        near = any(abs((moment - t).total_seconds()) <= 3600 for t in taken)
        if day.weekday() < 5 and day.isoformat() not in US_HOLIDAYS and not near:
            m = measure(prices, int(moment.timestamp()))
            if m:
                moves.append(m[:2])
        day += dt.timedelta(1)
    return np.median(np.array(moves), axis=0)


def counted(rows):
    """Drops a release that came out in the same minute as a bigger one.

    Weekly jobless claims, the smallest and most frequent, only count when they came out alone.
    """
    at = {}
    for moment, kind in rows:
        at.setdefault(moment, set()).add(kind)
    for moment, kind in rows:
        others = at[moment] - {kind}
        if kind in BIG or not (others & set(BIG) or (kind == "CLAIMS" and others)):
            yield moment, kind


def main():
    """Downloads, measures and writes both files."""
    folder = pathlib.Path(sys.argv[1])
    folder.mkdir(parents=True, exist_ok=True)
    with open(HERE / "releases.csv") as f:
        rows = [(dt.datetime.fromisoformat(r["time"]), r["kind"]) for r in csv.DictReader(f)]
    first = min(rows)[0].date() - dt.timedelta(1)
    last = max(rows)[0].date() + dt.timedelta(1)
    prices = {m: load(folder, s, first, last) for m, s in MARKETS.items()}
    OUT.mkdir(parents=True, exist_ok=True)
    kinds = sorted({k for _, k in rows})
    taken = {t for t, _ in rows}
    with open(OUT / "news-impact.csv", "w") as f:
        f.write("kind,time,symbol,max15,max60,end60,end240\n")
        for moment, kind in counted(rows):
            for market, p in prices.items():
                closed = moment.astimezone(NEW_YORK).date().isoformat() in GOLD_CLOSED
                m = measure(p, int(moment.timestamp()))
                if m and not (market == "XAUTUSD" and closed):
                    numbers = ",".join(f"{x:.3f}" for x in m)
                    f.write(f"{kind},{moment:%Y-%m-%dT%H:%M:%SZ},{market},{numbers}\n")
    with open(OUT / "news-impact-normal.csv", "w") as f:
        f.write("kind,symbol,max15,max60\n")
        cache = {}
        for kind in kinds:
            clocks = [t.astimezone(NEW_YORK).time() for t, k in rows if k == kind]
            clock = max(set(clocks), key=clocks.count)
            for market, p in prices.items():
                if (market, clock) not in cache:
                    cache[market, clock] = ordinary(p, clock, taken)
                a, b = cache[market, clock]
                f.write(f"{kind},{market},{a:.3f},{b:.3f}\n")


if __name__ == "__main__":
    main()
