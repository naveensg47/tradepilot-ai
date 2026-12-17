"""Summarize ADR-0092 Gradle output on stdin without emitting individual trades."""
import csv
import statistics
import sys
from collections import defaultdict


def ratio(a, b):
    return round(a / b, 5) if b else ""


def summarize(rows, output):
    arms, splits = {}, defaultdict(list)
    for row in rows:
        if not row or row[0] not in {"RESULT", "TRADE"}:
            continue
        key = tuple(row[1:5])
        if row[0] == "RESULT":
            if key in arms:
                raise ValueError("Results must come from one run")
            arms[key] = row
            continue
        if key not in arms:
            raise ValueError("Trade without arm")
        for dimension, value in (
            ("all", "all"), ("direction", "long" if row[5] == "1" else "short"),
            ("family", row[6]), ("regime", row[7]), ("UTC", row[8]),
        ):
            splits[key, dimension, value].append((float(row[11]), float(row[12])))
    if len(arms) != 16:
        raise ValueError("Incomplete comparison")
    out = csv.writer(output, lineterminator="\n")
    out.writerow("market,start,stress,version,dimension,group,signals,censored,entry_fraction,closed,wins,win_fraction,mean_net_R,total_R,profit_factor,drawdown_R,avg_win_R,avg_loss_R,mean_cost_R,mean_over_sd".split(","))
    for key, row in arms.items():
        if len(splits[key, "all", "all"]) != int(row[7]):
            raise ValueError("Truncated trade history")
    for (key, dimension, value), sample in sorted(splits.items()):
        record = arms[key]
        signals, censored = map(int, record[5:7])
        counts = [signals, censored, ratio(len(sample) + censored, signals)] if dimension == "all" else [""] * 3
        r = [t[0] for t in sample]
        wins, losses = [x for x in r if x > 0], [x for x in r if x < 0]
        equity = peak = drawdown = 0
        for x in r:
            equity += x
            peak = max(peak, equity)
            drawdown = max(drawdown, peak - equity)
        if dimension == "all" and (abs(equity - float(record[10])) > .001 or abs(drawdown - float(record[11])) > .001):
            raise ValueError("Replay and report disagree")
        out.writerow([*key, dimension, value, *counts, len(r), len(wins), ratio(len(wins), len(r)),
                      ratio(equity, len(r)), round(equity, 5), ratio(sum(wins), -sum(losses)),
                      round(drawdown, 5), ratio(sum(wins), len(wins)), ratio(sum(losses), len(losses)),
                      ratio(sum(t[1] for t in sample), len(r)),
                      ratio(statistics.mean(r), statistics.stdev(r)) if len(r) > 1 else ""])


if __name__ == "__main__":
    summarize(csv.reader(sys.stdin), sys.stdout)
