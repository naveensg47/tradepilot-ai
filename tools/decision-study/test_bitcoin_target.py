import unittest
from bitcoin_target import bracket, volatility
from direction_study import compare


class BitcoinTarget(unittest.TestCase):
    def test_only_past_range(self):
        bars = {-i * 300: (1000, 1100, 990, 1000) for i in range(1, 170)}
        bars[0] = (1, 20000, 1, 1)
        self.assertEqual(volatility(0, bars, 1), (True, ((110, 200), (110, 220))))

    def test_stop_wins_tie_and_gap(self):
        path = [(50000, 50300, 49800, 50200)]
        pnl = bracket('BTCUSD', {}, 0, path, 1, (100, 200))[0]
        self.assertLess(pnl, -160)
        gap = [(50000, 50001, 49999, 50000), (49700, 50000, 49700, 50000)]
        self.assertLess(bracket('BTCUSD', {}, 0, gap, 1, (100, 200))[0], -300)

    def test_short_target_requires_penetration(self):
        def score(low):
            return bracket('BTCUSD', {}, 0, [(50000, 50010, low, 50000)], -1, (100, 200))[0]
        self.assertLess(score(49799), 0)
        self.assertGreater(score(49798.5), 0)

    def test_random_statistic_is_paired_difference(self):
        arm = lambda x: (x, 0, 0, 0, 0)
        result = compare({(1,1): [(True, [arm(5), arm(7)]), (False, [arm(3), arm(3)])]})
        self.assertEqual(result['excess'], 1)
