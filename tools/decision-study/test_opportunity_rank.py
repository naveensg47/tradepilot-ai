import unittest
from unittest.mock import patch
import opportunity_rank as q


class Quality(unittest.TestCase):
    @patch('opportunity_rank.efficiency')
    def test_excludes_current_and_uses_midrank(self, score):
        score.side_effect = lambda s, t, b: int(t >= 0)
        rank = q.ranking('BTCUSD')
        self.assertEqual(rank(0, {}), 1)
        self.assertEqual(rank(84*q.HOUR, {}), .75)
        self.assertEqual(rank(168*q.HOUR, {}), .5)

    def test_missing_and_flat_are_not_zero(self):
        with self.assertRaises(KeyError):
            q.ranking('BTCUSD')(0, {})
        with self.assertRaises(KeyError):
            q.efficiency('BTCUSD', 0, {-i*q.HOUR-300: (10,)*4 for i in range(7)})

    def test_trend_and_costs_use_only_prior_prices(self):
        bars = {-i*q.DAY-300: (49000,)*4 for i in range(50)}
        bars.update({-i*q.HOUR-300: (50000-i*10,)*4 for i in range(7)})
        bars[0] = (1,)*4
        self.assertEqual(q.trend(0, bars), 1)
        self.assertAlmostEqual(q.efficiency('BTCUSD', 0, bars), (60-61)/60)
