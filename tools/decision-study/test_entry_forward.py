"""Fixed-window controls using only synthetic testnet days."""
import io
import unittest
from contextlib import redirect_stdout

import entry_evidence as e


class ForwardComparison(unittest.TestCase):
    def setUp(self):
        self.pairs = [(i, 3, True, 'SCALP') for i in range(30)]
        self.pairs += [(i, -1, False, 'SCALP') for i in range(20)]
        start = int(e.START)
        self.r = dict(symbol='XAUTUSD', direction='LONG', target=110, entry=100,
                      stop=95, plan=True, opened=start+25, plan_id=5, style='INTRADAY',
                      tf='5m', hold_frame='15m', candle=start-300, decided=start+20,
                      allowed=True, actual=2, closed=start+600)
        self.bars = {start+i*300: [100, 102, 99, 101] for i in range(-15, 73)}

    def test_fixed_look_and_breadth(self):
        for day in range(67):
            self.assertIn('HOLD until', e.verdict(self.pairs, [], e.START + day * 86400))
        self.assertIn('REVIEW ONLY', e.verdict(self.pairs, [], e.EVALUATE))
        self.assertIn('too few kept', e.verdict(self.pairs[10:], [], e.EVALUATE))
        self.assertIn('too few skipped', e.verdict(self.pairs[:30], [], e.EVALUATE))

    def test_ties_and_style_composition_cannot_beat_random_skips(self):
        # Perfect-looking advantage explained entirely by unequal style composition.
        pairs = [(day, pnl, keep, 'SCALP' if keep else 'SWING')
                 for day, pnl, keep, _ in self.pairs]
        self.assertIn('random skips competitive', e.verdict(pairs, [], e.EVALUATE))

    def test_flawless_selective_filter_can_pass(self):
        # One trade a day. Every loss is skipped and every win kept, so most days are unchanged.
        pairs = [(d, 10, True, 'SCALP') if d % 5 > 1 else (d, -10, False, 'SCALP') for d in range(60)]
        self.assertIn('REVIEW ONLY', e.verdict(pairs, [], e.EVALUATE))

    def test_gain_from_a_few_whole_days_is_not_steady(self):
        # Three skipped days on which all five trades lost carry the whole gain. The other days are mixed.
        pairs = [(d, -10 if d < 3 else (2 if d % 2 else -1), d >= 12, 'SCALP')
                 for d in range(40) for _ in range(5)]
        gain = -sum(x for _, x, keep, _ in pairs if not keep)
        self.assertIsNotNone(e.shuffle_probability(pairs, gain))
        self.assertIn('no steady gain', e.verdict(pairs, [], e.EVALUATE))

    def test_small_missing_share_is_penalized(self):
        self.assertIn('REVIEW ONLY', e.verdict(self.pairs, [0], e.EVALUATE))
        self.assertIn('too many missing', e.verdict(self.pairs, [1,2,3], e.EVALUATE))
        outlier = self.pairs + [(0, 100, True, 'SCALP')]
        self.assertIn('insufficient', e.verdict(outlier, [0], e.EVALUATE))

    def run_report(self, rows, bars, alerts, asof=e.EVALUATE):
        capture = io.StringIO()
        with redirect_stdout(capture):
            result = e.forward(rows, bars, alerts, asof)
        return result, capture.getvalue()

    def test_missing_prices_are_not_skips(self):
        p = dict(created=e.START-1200, ended=e.START, expiry=e.START+60, trigger=110,
                 atr=4, watch=5, fired=True)
        with redirect_stdout(io.StringIO()):
            unknown = e.alerts([p], {}, e.EVALUATE)
        self.assertIs(unknown[5], e.UNKNOWN)
        pairs, log = self.run_report([self.r], self.bars, unknown)
        self.assertFalse(pairs['prepared plans'])
        self.assertEqual(len(pairs['stressed risk']), 1)
        self.assertIn('prepared plans complete / kept / pending / unknown 0 0 0 1', log)
        pairs, _ = self.run_report([self.r], {}, {5:None})
        self.assertFalse(pairs['stressed risk'])
        self.assertEqual(len(pairs['plain cost']), 1)
        self.assertFalse(pairs['prepared plans'][0][2])

    def test_pending_boundary_and_style(self):
        r = self.r
        rows = [r, dict(r, opened=None), dict(r, decided=e.START-1),
                dict(r, closed=None, plan=False), dict(r, decided=e.END),
                dict(r, allowed=False)]
        pairs, log = self.run_report(rows, self.bars, {5:e.START+30}, e.START+86500)
        self.assertEqual(pairs['prepared plans'], [(0, 2, False, 'INTRADAY')])
        self.assertIn('plain cost complete / kept / pending / unknown 1 1 1 0', log)
        self.assertIn("timing ('INTRADAY'", log)
        _, final = self.run_report(rows, self.bars, {5:None})
        self.assertIn('plain cost complete / kept / pending / unknown 1 1 0 1', final)
        self.assertIn('prepared plans complete / kept / pending / unknown 1 0 0 0', final)
