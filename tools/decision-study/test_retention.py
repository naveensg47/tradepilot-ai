import unittest
from unittest.mock import patch

from retention import FIRST, LAST, LOCK, compare, path, report


def replay(closes, rule='F4', short=False, **kwargs):
    d = -1 if short else 1
    row = dict(symbol='XAUTUSD', direction='SHORT' if short else 'LONG',
               fill=3000, target=3000+d*20, units=1, pnl=4, managed=True,
               partial_size=0, partial_event=False, partial_at=None, target_at=None,
               opened=0, closed=300*len(closes))
    row.update(kwargs)
    bars = {300*i: [3000+d*x]*4 for i,x in enumerate(closes) if x is not None}
    return path(row, bars, {}, rule)


class Retention(unittest.TestCase):
    def test_trailing_peak_and_next_open(self):
        base, alt, choices = replay([10,16,8,2,7])
        self.assertEqual(base, 4)
        self.assertEqual(len(choices), 3)
        self.assertEqual(alt, choices[1])
        self.assertLess(alt, 2)

    def test_no_action(self):
        for seq in ([9, 0, 2], [10, 6, 3], [10, 5], [20, 1, 0], [10, 4, 20]):
            self.assertEqual(replay(seq), (4, 4, []))

    def test_clock(self):
        for kwargs in (dict(opened=1), dict(target_at=600), dict(partial_at=600)):
            self.assertEqual(replay([10, 3, 1], **kwargs), (4, 4, []))

    def test_deterioration(self):
        for short in (False, True):
            self.assertTrue(replay([5, 1, -1, 0], 'F5', short)[2])
            self.assertFalse(replay([5, 1, 0, -1], 'F5', short)[2])
            self.assertFalse(replay([1, 1, -1, -2], 'F5', short)[2])

    def test_unknown(self):
        self.assertEqual(replay([10, None, 0]), 'gap')
        self.assertEqual(replay([10, 1, 0], fill=None), 'missing shift')
        self.assertEqual(replay([1], partial_event=True), 'unknown management')

    def test_funding_and_abstention(self):
        self.assertEqual(replay([1], opened=28799, closed=28800), (3.7, 3.7, []))

    def test_penalty(self):
        r = compare([(1, (2, -3, [-3]))], [2], True)
        self.assertEqual((r['penalty'], r['winners_lost'], r['days']), (5, 1, 1))
        self.assertEqual(r['verdict'], 'HOLD')

    def test_gates(self):
        pairs = [(i, (-1, 2, [2, -1])) for i in range(30)]
        self.assertEqual(compare(pairs, [], True)['verdict'], 'REVIEW')
        for data, missing in ((pairs[:29], []), (pairs, [31,32]),
                              (pairs[:1]*30, []),
                              ([(i, (-1, 2, [2])) for i in range(30)], [])):
            self.assertEqual(compare(data, missing, True)['verdict'], 'HOLD')
        self.assertEqual(compare(pairs, [], False)['verdict'], 'descriptive')

    def test_lock(self):
        self.assertEqual(LAST-FIRST, 119*86400)
        with patch('retention.time.time', return_value=LOCK-1):
            with self.assertRaises(SystemExit):
                report(['invalid'], True)
