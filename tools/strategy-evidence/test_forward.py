import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import forward as k
from test_study import trade


class ForwardTests(unittest.TestCase):
    def test_every_gate(self):
        baseline = dict(eligible=150, changed=30, days=12, delta_R=1, double_fee_delta_R=1,
                        delta_without_best_day_R=1, whole_day_p=.025, random_tail=.025)
        self.assertEqual(k.holds(baseline, 0, 0), [])
        for field, bad in dict(eligible=149, changed=29, days=11, delta_R=0,
                               double_fee_delta_R=-1, delta_without_best_day_R=None,
                               whole_day_p=.0251, random_tail=None).items():
            self.assertEqual(k.holds({**baseline, field:bad}, 0, 0), [field])
        self.assertEqual(k.holds(baseline, 7, 7), [])
        self.assertEqual(k.holds(baseline, 8, 8), ['excluded_closed', 'missing_funding'])

    def test_creation_and_settlement_boundaries(self):
        row = trade(0, checked=k.START, created=k.START, opened=k.END, closed=k.CUTOFF-1,
                    updated=k.CUTOFF-1, copies=1)
        rows = [row, dict(row, checked=k.START-1), dict(row, updated=k.CUTOFF),
                dict(row, origin='FIXED'), dict(row, origin='UNKNOWN')]
        result = k.evaluate(map(json.dumps, rows))
        btc = result['BTCUSD']
        self.assertEqual(btc['sizing']['eligible'], 1)
        self.assertEqual(btc['excluded_closed'], 3)
        self.assertEqual(btc['excluded'], dict(early_check=1, clock=1, fixed=1, unverified=1))
        self.assertIn('missing_funding', btc['holds'])
        self.assertEqual(result['XAUTUSD']['created'], 0)
        self.assertEqual(result['XAUTUSD']['verdict'], 'HOLD')
        for t in (k.START-1, k.END):
            with self.assertRaises(ValueError):
                k.market([dict(row, created=t)], {})

    def test_early_no_query(self):
        with patch.object(k.time, 'time', return_value=k.CUTOFF-1), patch.object(k, 'snapshot') as query:
            self.assertIn('HOLD', k.run())
            query.assert_not_called()

    def test_failure_retry_and_no_overwrite(self):
        with tempfile.TemporaryDirectory() as folder, patch.object(k.time, 'time', return_value=k.CUTOFF), \
             patch.object(k, 'RECEIPT', Path(folder)/'receipt.json') as file, \
             patch.object(k, 'snapshot', side_effect=[RuntimeError, []]) as query:
            with self.assertRaises(RuntimeError):
                k.run()
            self.assertFalse(file.exists())
            k.run()
            self.assertEqual(file.stat().st_mode & 0o777, 0o600)
            self.assertEqual(json.loads(file.read_text())['markets']['BTCUSD']['verdict'], 'HOLD')
            self.assertIn('Already assessed', k.run())
            self.assertEqual(query.call_count, 2)
