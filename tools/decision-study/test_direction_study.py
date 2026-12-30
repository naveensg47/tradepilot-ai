"""Synthetic controls, independent of the historical holdout."""
import unittest
import direction_study as d


class Controls(unittest.TestCase):
    def test_closed_candles_only(self):
        t = 100*d.DAY
        bars = {t-i*300: (1, 1, 1, 1) for i in range(1, 1001)}
        bars[t-300] = (2, 2, 2, 2)
        bars[t] = (100, 100, 100, 100)
        self.assertTrue(d.alignment(t, bars, 1)[0])
        self.assertFalse(d.alignment(t, bars, -1)[0])

    def test_funding_and_round_trip(self):
        self.assertEqual(d.funding({25200:.01}, 300, 28800, 100, -1), (-1, 1, 0))
        self.assertEqual(d.funding({}, 300, 28800, 100, -1), (.01, 1, 1))
        self.assertEqual(d.funding({28800:.01}, 300, 28800, 100, 1), (.01, 1, 1))
        self.assertLess(d.outcome('BTCUSD', {}, 0, [(50000,)*4], 1)[0], -58)

    def test_matching_never_crosses_side_or_week(self):
        rows = {(1,1): [(True, [(3,0,0,0,0)]), (False, [(1,0,0,0,0)])],
                (1,-1): [(False, [(100,0,0,0,0)])], (2,1): [(False, [(50,0,0,0,0)])]}
        result = d.compare(rows)
        self.assertEqual(result['arms'][0]['random_net'], 2)
        self.assertEqual(result['excess'], 1)
        self.assertFalse(result['lead'])
