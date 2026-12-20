"""Reconcile ADR 0101 cohort counts and print the comparison table."""
import csv
from pathlib import Path

def rows(file):
    with Path(__file__).with_name(file).open() as f:
        return list(csv.DictReader(f))

def key(row):
    return tuple(row[field] for field in ('symbol','start','cost','family'))

groups = {}
for row in rows('results.csv'):
    group = groups.setdefault(key(row), {})
    assert row['cohort'] not in group
    group[row['cohort']] = row
    if int(row['closed']):
        assert abs(float(row['grossR']) - float(row['costR']) - float(row['netR'])) < 2e-7
assert len(groups) == 36
for k, group in groups.items():
    dims = ['STABLE TRANSITION UNKNOWN','ROOM SHORTFALL','TOKYO LONDON NEW_YORK OTHER']
    if k[-1] == 'SWEEP_RECLAIM':
        dims.append('STRONG WEAK')
    if k[-1] == 'TREND_PULLBACK':
        dims.append('MOMENTUM SLOW')
    for dim in dims:
        for field in ('closed','wins','unavailable','censored'):
            assert sum(int(group[g][field]) for g in dim.split() if g in group) == int(group['ALL'][field])
print('candidate control comparable positive better both_with_30')
for candidate, control in [('STRONG','WEAK'),('MOMENTUM','SLOW'),('TRANSITION','STABLE'),('ROOM','SHORTFALL'),
                           ('LONDON','ALL'),('NEW_YORK','ALL'),('TOKYO','ALL'),('OTHER','ALL')]:
    pairs = [(float(g[candidate]['netR']),float(g[control]['netR']),int(g[candidate]['closed']))
             for g in groups.values() if all(g.get(x,{}).get('netR') for x in (candidate,control))]
    print(candidate,control,len(pairs),sum(a>0 for a,b,n in pairs),sum(a>b for a,b,n in pairs),
          sum(a>max(b,0) and n>=30 for a,b,n in pairs))
holds = rows('breakouts.csv')
assert len(holds) == len({key(h) for h in holds}) == 12
for h in holds:
    assert int(h['pairs']) == int(h['delayed']) + int(h['skipped'])
    assert int(groups[key(h)]['ALL']['closed']) == sum(int(h[k]) for k in ('pairs','missing','censored'))
a = [(float(h['delayedPerPairR']),float(h['originalR']),int(h['delayed'])) for h in holds]
print('HOLD BASE',len(a),sum(x>0 for x,y,n in a),sum(x>y for x,y,n in a),sum(x>max(0,y) and n>=30 for x,y,n in a))
for h in holds:
    reconstructed = (int(h['delayed'])*float(h['originalRetainedR']) +
                     int(h['skipped'])*float(h['originalSkippedR'])) / int(h['pairs'])
    assert abs(reconstructed - float(h['originalR'])) < 2e-7
print('delay better on retained',sum(float(h['delayedPerFillR']) > float(h['originalRetainedR']) for h in holds))
print('skipped negative',sum(float(h['originalSkippedR']) < 0 for h in holds))
