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
        base, alt, age, choices = replay([10,16,8,2,7])
        self.assertEqual(base, 4)
        self.assertEqual(sorted(choices), [2, 3, 4])
        self.assertEqual((age, alt), (3, choices[3]))
        self.assertLess(alt, 2)

    def test_no_action(self):
        for seq in ([9, 0, 2], [10, 6, 3], [10, 5], [20, 1, 0], [10, 4, 20]):
            self.assertEqual(replay(seq)[:3], (4, 4, None))

    def test_clock(self):
        for kwargs in (dict(opened=1), dict(target_at=600), dict(partial_at=600)):
            self.assertEqual(replay([10, 3, 1], **kwargs)[:3], (4, 4, None))

    def test_deterioration(self):
        for short in (False, True):
            self.assertEqual(replay([5, 1, -1, 0], 'F5', short)[2], 3)
            self.assertIsNone(replay([5, 1, 0, -1], 'F5', short)[2])
            self.assertIsNone(replay([1, 1, -1, -2], 'F5', short)[2])

    def test_unknown(self):
        self.assertEqual(replay([10, None, 0]), 'gap')
        self.assertEqual(replay([10, 1, 0], fill=None), 'missing shift')
        self.assertEqual(replay([1], partial_event=True), 'unknown management')

    def test_funding_and_abstention(self):
        self.assertEqual(replay([1], opened=28799, closed=28800), (3.7, 3.7, None, {}))

    def test_penalty(self):
        r = compare([(1, (2, -3, 2, {2: -3}))], [2], True)
        self.assertEqual((r['penalty'], r['winners_lost'], r['days']), (5, 1, 1))
        self.assertEqual(r['verdict'], 'HOLD')

    def test_gates(self):
        def cohort(base, alt):
            return ([(i, (base, alt, 2, {2: alt})) for i in range(30)] +
                    [(i, (base, base, None, {2: base-1})) for i in range(30)])
        pairs = cohort(-1, 2)
        self.assertEqual(compare(pairs, [], True)['verdict'], 'REVIEW')
        for data, missing in ((pairs[1:], []), (pairs, [31, 32, 33, 34]),
                              ([(1, x) for _, x in pairs], []), (pairs[:30], [])):
            self.assertEqual(compare(data, missing, True)['verdict'], 'HOLD')
        self.assertEqual(compare(pairs, [], False)['verdict'], 'descriptive')
        self.assertEqual(compare(cohort(-4, -1), [], True)['verdict'], 'LESS LOSS')

    def test_control_uses_trades_open_at_the_same_age(self):
        early = (1, (0, 5, 2, {2: 5}))
        r = compare([early, (2, (0, 0, None, {2: 1, 3: 90})), (3, (0, 0, None, {}))], [], True)
        self.assertEqual((r['changed'], r['random_delta']), (1, 3))

    def test_lock(self):
        self.assertEqual(LAST-FIRST, 119*86400)
        with patch('retention.time.time', return_value=LOCK-1):
            with self.assertRaises(SystemExit):
                report(['invalid'], True)
