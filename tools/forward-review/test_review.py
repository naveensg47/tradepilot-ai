import sqlite3
import unittest
from review import digest, evaluate, plan, record, window

P = plan('BTCUSD', 3000, 7, 'technical', 'ai', 200, 'fixture')
END = P['end'] + 3600
KEY = digest(P)


def row(entry, gain=2):
    return ({'version': 1, 'entry': entry, 'regime': 'trend', 'ai': 1,
             'up': 201, 'friction': 1},
            {'gap': False, 'technical': dict(side=1, net=-1, stressed=-2),
             'ai': dict(side=1, net=gain, stressed=gain-1)})


def grid():
    return [row(i) for i in range(P['start'], P['end'], 300)]


class Review(unittest.TestCase):
    def setUp(self):
        self.db = sqlite3.connect(':memory:')
        self.addCleanup(self.db.close)
        self.save('seal', P, 1)

    def save(self, action, value, ts=END):
        with self.db:
            return record(self.db, KEY, action, value, ts)

    def test_review(self):
        result = self.save('score', grid())
        self.assertEqual(result['recommendation'], 'OWNER_REVIEW')
        self.assertEqual(result['validation']['rows'], 2004)
        self.save('accept', 'owner decision')
        self.save('rollback', 'owner reversal')
        with self.assertRaises(ValueError):
            self.save('accept', 'repeat')

    def test_drift(self):
        data = grid()
        data[-1] = row(P['end']-300, 1)
        result = self.save('score', data)
        self.assertIn('ai/trend', result['decliningMean'])
        self.assertEqual(result['recommendation'], 'HOLD')
        with self.assertRaises(ValueError):
            self.save('accept', 'override')
        self.save('reject', 'decline')

    def test_invalid(self):
        with self.assertRaises(ValueError):
            self.save('score', [], END-1)
        with self.assertRaises(ValueError):
            self.save('score', grid()[1:])
        other = dict(P, start=3300)
        with self.assertRaises(ValueError):
            record(self.db, digest(other), 'seal', other, 1)

    def test_gap_and_stress(self):
        data = grid()
        data[-1][1]['gap'] = True
        self.assertFalse(evaluate(P, data)['holdout']['eligible'])
        self.assertFalse(window(P, [row(1, 1)]*100)['eligible'])

    def test_recovery(self):
        s, o = row(1)
        s['ai'] = 0
        o['ai'] = dict(side=0, net=0, stressed=0)
        o['recheck'] = dict(state='ALIGNED', result=dict(side=1, net=4, stressed=3))
        stats = window(P, [(s, o)])['metrics']
        self.assertEqual(stats['qualified']['points'], -1)
        self.assertEqual(stats['immediateMatched']['points'], -1)
        self.assertEqual(stats['recheck/ALIGNED']['points'], 4)
        self.assertIn('below', window(dict(P, target=201), [(s, o)])['metrics'])

    def test_overlapping_only(self):
        data = grid()
        for s, o in data[::12]:
            o['ai'] = o['technical']
        result = evaluate(P, data)
        self.assertTrue(result['validation']['eligible'])
        self.assertEqual(result['recommendation'], 'HOLD')

    def test_reopen(self):
        import tempfile
        from pathlib import Path
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'audit'
            db = sqlite3.connect(path)
            record(db, KEY, 'seal', P, 1)
            db.close()
            db = sqlite3.connect(path)
            self.addCleanup(db.close)
            record(db, KEY, 'score', grid(), END)
            with self.assertRaises(ValueError):
                record(db, KEY, 'score', [], END)
            db.rollback()
            self.assertEqual(db.execute('SELECT count(*) FROM history').fetchone()[0], 2)
