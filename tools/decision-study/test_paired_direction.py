import unittest
from unittest.mock import patch

from accepted import END, DAY
from matched_entry import match
from paired_direction import pair, summarize


class DirectionTest(unittest.TestCase):
    def setUp(self):
        self.start = END-DAY
        self.row = dict(opened=self.start-1, hold_frame='5m', symbol='BTCUSD',
                        direction='LONG', entry=90000, stop=89900, target=90200)
        self.bars = {self.start+i*300: (90000, 90010, 89990, 90000)
                     for i in range(-15, 288)}

    @patch('matched_entry.components', return_value=(1, 1, 0, 'time', 0))
    def test_mirrored_short(self, simulate):
        self.row.update(direction='SHORT', stop=90100, target=89800)
        pair(self.row, self.bars, {})
        first, second = [call.args for call in simulate.call_args_list]
        self.assertEqual(first[:5], second[:5])
        self.assertEqual(first[3:5], (self.start, self.start+7200))
        self.assertEqual((first[5], second[5]), (-1, 1))
        self.assertEqual(first[6], second[6])
        for args in first, second:
            d, _, stop, target = args[5:]
            self.assertEqual(d*(target-stop), 300)
            self.assertGreater(d*(stop+d*100-90000), 0)
        self.assertAlmostEqual(first[7]+second[7], 180000)

    def test_same_ai_and_adverse_fills(self):
        ai, opposite = pair(self.row, self.bars, {})
        self.assertEqual(ai, match(self.row, self.bars, {})[0])
        for gross, fees, carry, net, _ in ai, opposite:
            self.assertLess(gross, 0)
            self.assertGreater(fees, 0)
            self.assertAlmostEqual(net, gross-fees-carry)

    def test_signed_funding(self):
        self.row['opened'] += 7*3600
        a, b = pair(self.row, self.bars, {self.start+7*3600: .001})
        self.assertGreater(a[2], 0)
        self.assertLess(b[2], 0)

    def test_gap_excludes_pair(self):
        del self.bars[self.start+300]
        self.assertEqual(pair(self.row, self.bars, {}), 'missing path or cutoff')

    def test_random_expectation_and_reproducibility(self):
        a, b = (4, 1, 0, 3, 0), (-4, 1, 0, -5, 0)
        result = summarize([(a, b)]*3, [1, 1, 2])
        self.assertEqual(result, summarize([(a, b)]*3, [1, 1, 2]))
        self.assertEqual(result['random'], -1)
        self.assertEqual(result['ai_minus_random'], 4)
        self.assertAlmostEqual(result['random_at_least_ai'], .125, delta=.02)
        self.assertEqual(summarize([(a, a)], [1])['random_at_least_ai'], 1)
        self.assertEqual((result['days'], result['whole_day_p']), (2, .25))
