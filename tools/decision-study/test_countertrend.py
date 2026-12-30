import unittest
from unittest.mock import patch
import countertrend as c


class Countertrend(unittest.TestCase):
    def test_symmetric_and_strict(self):
        bars = {-i*300: (100, 101, 99, 100) for i in range(1, 301)}
        self.assertFalse(c.sweep(0, bars, 1)[0])
        bars[-300] = (100, 102, 99, 100)
        self.assertEqual(c.sweep(0, bars, 1), (True, (-1,)))
        self.assertFalse(c.sweep(0, bars, -1)[0])
        bars[-300] = (100, 102, 99, 101)
        self.assertFalse(c.sweep(0, bars, 1)[0])
        bars[-300] = (100, 100, 98, 100)
        self.assertTrue(c.sweep(0, bars, -1)[0])
        del bars[-600]
        with self.assertRaises(KeyError):
            c.sweep(0, bars, -1)

    def test_controls_trade_against_trend(self):
        path = [(3000,3010,3000,3010)]
        self.assertLess(c.against('XAUTUSD', {}, 0, path, 1, -1)[0], -10)

    @patch('countertrend.history', return_value=({}, {}))
    def test_lock_before_query_and_refuse_partial_final(self, history):
        with self.assertRaisesRegex(ValueError, 'until'):
            c.evaluate('final', 'BTCUSD', None, None, c.LAST-1)
        history.assert_not_called()
        with self.assertRaisesRegex(ValueError, 'incomplete'):
            c.evaluate('final', 'BTCUSD', None, None, c.LAST)

    def final(self, missing):
        """Flat prices over the whole window, without the candles of the given hours."""
        bars = {t: (100, 100, 100, 100) for t in range(c.FIRST, c.LAST, 300)}
        for i in range(missing):
            del bars[c.FIRST + (i + 1) * c.HOUR + 300]
        rows = {(week, 1): [(True, [(1, 0, 0, 0, 0)]), (False, [(0, 0, 0, 0, 0)])] for week in range(17)}
        with (patch('countertrend.history', return_value=(bars, {})),
              patch('countertrend.observations', return_value=(rows, {'gap': missing}))):
            return c.evaluate('final', 'BTCUSD', lambda s: c.sweep, None, c.LAST)

    def test_few_missing_hours_are_reported_and_many_hold(self):
        self.assertEqual((c.LAST - c.FIRST) / (7 * c.DAY), 17)
        self.assertEqual(self.final(28)['excluded'], {'gap': 28})
        with self.assertRaisesRegex(ValueError, 'too many missing'):
            self.final(29)
