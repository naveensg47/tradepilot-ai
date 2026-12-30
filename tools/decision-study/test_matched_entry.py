import unittest
from unittest.mock import patch

from accepted import DAY, END
from matched_entry import match, summarize


class MatchedEntry(unittest.TestCase):
    def setUp(self):
        self.day = END-2*DAY
        self.row = dict(opened=self.day+1, hold_frame='5m', symbol='BTCUSD',
                        direction='LONG', entry=90000, stop=89900, target=90200)
        self.bars = {self.day+i*300: (90000, 90010, 89990, 90000)
                     for i in range(-15, 320)}

    def test_day_alignment_and_costs(self):
        actual, pool = match(self.row, self.bars, {})
        self.assertEqual(len(pool), 288)
        self.assertEqual(actual, pool[1])
        gross, fees, carry, net, _ = actual
        self.assertGreater(fees, 0)
        self.assertLess(gross, 0)
        self.assertAlmostEqual(net, gross-fees-carry)

    @patch('matched_entry.components', return_value=(1, 1, 0, 'time', 0))
    def test_short_geometry(self, simulate):
        self.row.update(direction='SHORT', stop=90100, target=89800)
        match(self.row, self.bars, {})
        for call in simulate.call_args_list:
            symbol, _, _, start, end, d, atr, stop, target = call.args
            self.assertEqual((symbol, d, end-start, atr), ('BTCUSD', -1, 7200, 20))
            self.assertEqual(stop-target, 300)
            self.assertLess(stop, 90100)

    def test_gap(self):
        del self.bars[self.day+24*300]
        self.assertEqual(match(self.row, self.bars, {}), 'missing path or cutoff')

    def test_cutoff(self):
        self.row.update(opened=END-300)
        self.assertEqual(match(self.row, self.bars, {}), 'missing path or cutoff')

    def test_equal_trade_weights(self):
        a, b = (1, 0, 0, 1, 0), (3, 0, 0, 3, 0)
        result = summarize([(a, [a]*2), (b, [b]*100)], [1, 2])
        self.assertEqual(result['random']['net'], 2)
        self.assertEqual(result['random_at_least_observed'], 1)

    def test_same_day_trades_count_once(self):
        good, bad = (1, 0, 0, 1, 0), (-1, 0, 0, -1, 0)
        pairs = [(good, [good, bad])]*6
        self.assertLess(summarize(pairs, [1]*6)['random_at_least_observed'], .05)
        self.assertEqual(summarize(pairs, [1]*6)['whole_day_p'], .5)
        self.assertEqual(summarize(pairs, range(6))['whole_day_p'], 1/64)
