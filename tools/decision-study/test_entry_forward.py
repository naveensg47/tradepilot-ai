"""Prospective regression tests with synthetic testnet days only."""
import io
import unittest
from contextlib import redirect_stdout

import entry_evidence as e


class ForwardComparison(unittest.TestCase):
    def test_no_activity_and_all_skipped_hold(self):
        self.assertEqual(e.verdict([], 0)[-1], 'HOLD')
        skipped = [(i, -10, False) for i in range(50)]
        self.assertEqual(e.verdict(skipped, 0)[-1], 'HOLD')

    def test_breadth_and_missing_results(self):
        pairs = [(i, 3, True) for i in range(30)] + [(i, -1, False) for i in range(20)]
        self.assertEqual(e.verdict(pairs, 0), (30, 50, 30, 70, 90, 'REVIEW ONLY'))
        self.assertEqual(e.verdict(pairs, 1)[-1], 'HOLD')
        self.assertEqual(e.verdict([(1, x, k) for _, x, k in pairs], 0)[-1], 'HOLD')
        losses = [(day, -1, k) for day, _, k in pairs]
        self.assertEqual(e.verdict(losses, 0)[-1], 'HOLD')

    def test_only_completed_testnet_days_and_no_future_alert(self):
        start = int(e.START)
        r = dict(symbol='XAUTUSD', direction='LONG', reference=100, target=110,
                 entry=100, stop=95, plan=True, opened=start+25, fill=103,
                 plan_id=5, decided=start+20, allowed=True, actual=2, closed=start+600)
        bars = {start+i*300: [100, 102, 99, 101] for i in range(-15, 13)}
        rows = [r, dict(r, opened=None), dict(r, decided=start-1),
                dict(r, closed=start+86400), dict(r, actual=None),
                dict(r, decided=start+86401), dict(r, allowed=False)]
        capture = io.StringIO()
        with redirect_stdout(capture):
            result = e.forward(rows, bars, {5:start+30}, start+86500)
        self.assertEqual(result['cost'], [(0, 2, True)])
        self.assertEqual(result['prepared plans'], [(0, 2, False)])
        self.assertIn('missing context 2', capture.getvalue())
        self.assertIn('SIMULATION ONLY', capture.getvalue())

    def test_alert_does_not_use_end_of_day_to_predict(self):
        plan = dict(created=0, ended=901, expiry=1200, trigger=110, atr=4)
        bars = {0: [105,106,104,105], 300: [105,109,104,109]}
        self.assertEqual(e.prepared(plan, bars, 650), e.prepared(dict(plan, ended=None), bars, 650))
