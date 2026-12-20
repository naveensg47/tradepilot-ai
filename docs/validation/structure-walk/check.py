"""Reconstruct ADR 0104 choices using only preceding monthly arms."""
import csv
from pathlib import Path

with Path(__file__).with_name('results.csv').open() as f:
    data = list(csv.DictReader(f))
assert len(data) == 136
for symbol in ['BTCUSD', 'XAUTUSD']:
    monthly = []
    totals = {}
    for m in range(5, 13):
        rows = [r for r in data if r['symbol'] == symbol and r['month'] == f'2026-{m:02d}']
        assert len(rows) == (7 if m < 7 else 9)
        arms = {r['name']: r for r in rows if r['role'] == 'ARM'}
        assert len(arms) == 7
        for name, row in arms.items():
            assert int(row['signals']) >= int(row['eligible']) >= max(int(row[k]) for k in ['trades','stressTrades'])
            if name.endswith('_WINDOW'):
                assert row['signals'] == arms[name[:-7]]['signals']
        if m >= 7:
            a, b = monthly[-2:]
            for mode in ('SELECTED','CHALLENGER'):
                ranking = []
                for name in a.keys() - {'BENCHMARK'}:
                    history = [a[name], b[name]]
                    if sum(int(r['stressTrades']) for r in history) < 30:
                        continue
                    scores = [float(r['stressR']) for r in history]
                    if mode == 'CHALLENGER' or min(scores) > 0:
                        ranking.append((-sum(scores), name))
                pick = min(ranking)[1] if ranking else 'FLAT'
                row, = [r for r in rows if r['role'] == mode]
                assert pick == row['name']
                for k in list(row)[4:]:
                    assert float(row[k]) == (0 if pick == 'FLAT' else float(arms[pick][k]))
            for r in rows:
                label = r['name'] if r['role'] == 'ARM' else r['role']
                total = totals.setdefault(label, [0]*6)
                for i,key in enumerate(('signals','eligible','trades','netR','stressTrades','stressR')):
                    total[i] += float(r[key])
        monthly.append(arms)
    for name, result in totals.items():
        print(symbol,name,*(round(x, 3) for x in result))
