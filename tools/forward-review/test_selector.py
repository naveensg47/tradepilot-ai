import sqlite3
import unittest

from review import digest, evaluate, frozen_result, plan, record
from test_review import row

P = plan('BTCUSD', 3000, 7, 'technical', 'selector', 200, 'fixture')


def sample(entry, choice='BREAKOUT'):
    s, o = row(entry)
    s.update(target=200, sweep=1, breakout=1, watch=int(choice == 'WATCH'))
    o.update(breakout=dict(side=1, net=3, stressed=1))
    ranked = [] if choice in ('WATCH', 'PASS') else [
        dict(role=choice, side=1, reason='ELIGIBLE')]
    if choice == 'RECHECK':
        s['ai'] = 0
        o['recheck'] = dict(state='ALIGNED', slots=2, result=dict(side=1, net=1, stressed=-1))
    return s, o, dict(version=1, entry=entry, target=200, regime=s['regime'], choice=choice,
                      side=int(choice != 'PASS'), ranked=ranked,
                      expires=entry + (900 if choice == 'RECHECK' else 0))


def grid():
    return [sample(t) for t in range(P['start'], P['end'], 300)]


class Selector(unittest.TestCase):
    def test_seal_and_score(self):
        db = sqlite3.connect(':memory:')
        self.addCleanup(db.close)
        key = digest(P)
        record(db, key, 'seal', P, 1)
        report = record(db, key, 'score', grid(), P['end'] + 3600)
        self.assertEqual(report['recommendation'], 'OWNER_REVIEW')
        self.assertEqual(report['validation']['metrics']['route/BREAKOUT']['n'], 2004)
        self.assertEqual(report['hourly'][0]['changed'], 167)
        with self.assertRaises(ValueError):
            plan('BTCUSD', 3000, 7, 'ai', 'selector', 200, 'fixture')

    def test_missing_or_gapped_selection_blocks_even_one_slot(self):
        data = grid()
        s, o, pick = sample(3300, 'RECHECK')
        data[1] = (s, o, None)
        self.assertEqual(evaluate(P, data)['recommendation'], 'HOLD')
        o['recheck'] = dict(state='GAP', slots=1, result=None)
        data[1] = (s, o, pick)
        report = evaluate(P, data)
        self.assertEqual(report['recommendation'], 'HOLD')
        self.assertEqual(report['validation']['excluded']['unresolvedSelection'], 1)

    def test_preserves_delays_and_flat_paths(self):
        for choice in ('PASS', 'WATCH'):
            s, o, pick = sample(3000, choice)
            o['watchConfirmed'] = True
            self.assertEqual(frozen_result(P, s, o, pick), dict(side=0, net=0, stressed=0))
        self.assertEqual(frozen_result(P, *sample(3000, 'SWEEP'))['net'], -1)
        s, o, pick = sample(3000, 'RECHECK')
        self.assertEqual(frozen_result(P, s, o, pick)['stressed'], -1)
        o['recheck']['state'] = 'SPENT'
        with self.assertRaises(ValueError):
            frozen_result(P, s, o, pick)
        o['recheck']['result'] = dict(side=0, net=0, stressed=0)
        self.assertEqual(frozen_result(P, s, o, pick)['side'], 0)

    def test_mismatched_pick_rejected(self):
        s, o, pick = sample(3000)
        for change in (dict(entry=3300), dict(version=2), dict(side=-1),
                       dict(target=201), dict(regime='other'), dict(ranked=[])):
            with self.subTest(change=change), self.assertRaises(ValueError):
                frozen_result(P, s, o, dict(pick, **change))
