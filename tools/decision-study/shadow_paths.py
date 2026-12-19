"""Aggregate ADR 0097 output on a common complete-case cohort."""
from collections import defaultdict
import csv
from statistics import mean
import sys


def summarize(lines):
    groups = defaultdict(list)
    for line in lines:
        if not line.startswith("SHADOW,"):
            continue
        _, symbol, month, cost, arm, reason, original, one, two, eligible, early, late = line.strip().split(",")
        if eligible not in ("true", "false"):
            raise ValueError("Bad eligibility")
        for label in ("ALL", reason):
            groups[symbol, month, cost, arm, label].append(
                (original, one, two, eligible == "true", early, late))
    if not groups:
        raise ValueError("No shadow observations")
    for key, rows in sorted(groups.items()):
        paired = [r for r in rows if "cut" not in r]
        values = []
        for original, one, two, eligible, early, late in paired:
            # An unavailable entry has zero exposure. No exit-only arm may lose the entry.
            delayed = 0 if one == "miss" else float(one)
            values.append((float(original), delayed, 0 if two == "miss" else float(two),
                           delayed if eligible else 0, float(early), float(late)))
        means = [round(mean(v), 7) for v in zip(*values)] if values else [""] * 6
        yield (*key, len(rows), len(rows)-len(paired), len(paired),
               sum(r[1] == "miss" for r in paired), sum(r[2] == "miss" for r in paired),
               sum(r[3] for r in paired), sum(r[3] and r[1] != "miss" for r in paired), *means)


if __name__ == "__main__":
    writer = csv.writer(sys.stdout, lineterminator="\n")
    writer.writerow("symbol,start,cost,arm,original_exit,total,cut,paired,miss1,miss2,eligible,retries,originalR,lag1R,lag2R,recoveryR,exit6R,exit18R".split(","))
    writer.writerows(summarize(sys.stdin))
