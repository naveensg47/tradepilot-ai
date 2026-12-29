"""Offline controls for decision-to-fill timing and same-path replay."""
import unittest
import entry_evidence as e


class EntryStudy(unittest.TestCase):
    def setUp(self):
        self.r = dict(acceptance='immediate', symbol='XAUTUSD', direction='LONG', reference=100, target=110,
                      entry=100, stop=95, plan=False, opened=325, fill=103,
                      tf='5m', candle=0, decided=320)

    def test_time_and_signed_fraction(self):
        self.assertEqual(e.timing(self.r), (5, 3, 30))
        self.assertEqual(e.elapsed(self.r), 25)
        self.assertEqual(e.timing(dict(self.r, direction='SHORT', target=90)), (5, -3, -30))
        self.assertIsNone(e.timing(dict(self.r, fill=None)))
        self.assertIsNone(e.elapsed(dict(self.r, plan=True)))
        self.assertIsNone(e.elapsed(dict(self.r, candle=.001)))

    def test_score_only_isolated(self):
        self.assertEqual(e.group(dict(allowed=False, low=True, vetoes=1)), 'score only')
        self.assertEqual(e.group(dict(allowed=False, low=True, vetoes=2)), 'score plus other')

    def test_cost_gate_never_assumes_a_positive_target_is_enough(self):
        btc = dict(self.r, symbol='BTCUSD', entry=50000, stop=49850, target=50200)
        self.assertGreater(e.payoff(btc, 50)[0], 0)
        self.assertFalse(e.affordable(btc, 50))
        self.assertTrue(e.affordable(self.r, 1))

    def test_gap_and_ambiguous_exit(self):
        both = [[100, 112, 94, 108]]
        self.assertLess(e.net(self.r, 0, both, 1), -5)
        self.assertLess(e.net(self.r, 0, [[100, 101, 99, 100], [90, 98, 90, 94]], 1), -10)
        self.assertIsNone(e.net(self.r, 0, [[111, 112, 110, 110]], 1))
        self.assertIsNone(e.window({0: both[0], 600: both[0]}, 0, 3))

    def test_limit_penetration_funding_and_stress(self):
        path = [[100, 110, 99, 102]]
        plain = e.net(self.r, 0, path, 1)
        self.assertLess(plain, 2)
        self.assertLess(e.net(self.r, 28500, path, 1), plain)
        self.assertLess(e.net(self.r, 0, path, 1, 1.5), plain)
        self.assertGreater(e.net(self.r, 0, [[100, 111, 99, 102]], 1), 9)

    def test_delayed_arms_need_a_closed_bar(self):
        path = [[100, 103, 100, 102], [102, 103, 99, 101]]
        self.assertEqual(e.later(self.r, path, 'confirm'), 1)
        self.assertEqual(e.later(self.r, path, 'pullback'), 2)
        self.assertIsNone(e.later(self.r, [[100, 110, 99, 101]], 'confirm'))

    def test_trend_does_not_use_current_day(self):
        end = 60 * 86400
        bars = {end - 300 - i * 86400: [98, 101, 97, 98] for i in range(50)}
        bars.update({end - 300 * i: [99, 101, 98, 100] for i in range(1, 16)})
        bars[end] = [100, 200, 1, 1]
        self.assertEqual(e.context(dict(self.r, decided=end + 10), bars)[1], 'with')
        del bars[end - 300 - 20 * 86400]
        self.assertEqual(e.context(dict(self.r, decided=end + 10), bars)[1], 'unknown')

    def test_no_anticipation_from_future_or_missing_bars(self):
        p = dict(created=0, ended=901, expiry=1200, trigger=110, atr=4)
        bars = {0: [105, 106, 104, 105], 300: [105, 109, 104, 109]}
        self.assertEqual(e.prepared(p, bars, 900), 600)
        self.assertIsNone(e.prepared(p, bars, 600))
        self.assertIs(e.prepared(p, {300: bars[300]}, 900), e.UNKNOWN)
        self.assertIsNone(e.prepared(p, bars | {300: [105, 111, 104, 109]}, 900))

    def test_limit_wait_is_never_ai_delay(self):
        row = dict(self.r, acceptance='resting', opened=920)
        self.assertEqual(e.decision_time(row), 20)
        self.assertIsNone(e.elapsed(row))
        self.assertIsNone(e.timing(row))

    def test_last_check_and_style_horizons(self):
        row = dict(self.r, plan=True, triggered=310, look_entry=101, price_after=102, look_target=111)
        self.assertEqual(e.decision_time(row), 10)
        self.assertEqual(e.second_move(row), (1, 10))
        for frame, count in [('5m', 23), ('15m', 71), ('1h', 287)]:
            self.assertEqual(e.horizon(dict(row, hold_frame=frame)), (600, count))
