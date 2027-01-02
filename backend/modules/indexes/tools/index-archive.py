"""Makes the index archive of ADR-0204 from the Nifty spot minutes of Zenodo record 10899828 (CC0).

Usage: python3 -I index-archive.py <folder with NIFTY-<year>.csv.gz> <output folder>

Needs stories.csv (day,what happened) in the output folder; writes the minutes around those days and
every daily candle. Rows are stamped with the end of their minute; the app wants the start.
"""

import csv
import datetime as dt
import gzip
import pathlib
import sys

BEFORE, AFTER = dt.timedelta(days=7), dt.timedelta(days=14)
MINUTE = dt.timedelta(minutes=1)


def rows(folder):
    """All minutes in trading hours, stamped with their start."""
    for file in sorted(folder.glob("NIFTY-20*.csv.gz")):
        with gzip.open(file, "rt") as lines:
            for f in csv.reader(lines):
                clock = f[2] if len(f[2]) >= 5 else "0" + f[2]
                at = dt.datetime.strptime(f[1] + " " + clock[:5], "%Y/%m/%d %H:%M") - MINUTE
                if dt.time(9, 15) <= at.time() < dt.time(15, 30):
                    yield at, [float(x) for x in f[3:7]]


def main(source, out):
    stories = [dt.date.fromisoformat(s.split(",")[0]) for s in (out / "stories.csv").read_text().splitlines()]
    days, minutes = {}, {}
    for at, (o, h, l, c) in rows(source):
        day = days.setdefault(at.date(), [o, h, l, c])
        day[1], day[2], day[3] = max(day[1], h), min(day[2], l), c
        if any(s - BEFORE <= at.date() < s + AFTER for s in stories):
            minutes[at] = (o, h, l, c)
    with open(out / "nifty50-days.csv", "w") as f:
        for day, p in sorted(days.items()):
            f.write(",".join([day.isoformat(), *(f"{x:.2f}" for x in p)]) + "\n")
    text = "".join(f"{at:%Y-%m-%dT%H:%M}," + ",".join(f"{x:.2f}" for x in p) + "\n" for at, p in sorted(minutes.items()))
    # No time stamp inside, so the same input always gives the same file.
    with open(out / "nifty50-minutes.csv.gz", "wb") as f, gzip.GzipFile("", "wb", 9, f, mtime=0) as z:
        z.write(text.encode())
    print(len(days), "days,", len(minutes), "minutes")


if __name__ == "__main__":
    main(pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]))
