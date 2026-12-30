import unittest
from unittest.mock import patch
import audit as a


class AuditTests(unittest.TestCase):
    def test_gap_runs(self):
        self.assertEqual(a.coverage({0, 900}, 0, 1500, 300),
                         dict(expected=5, missing=3, first_missing=a.iso(300), longest_gap_slots=2))
        self.assertEqual(a.coverage(set(), 100, 0, 300)['expected'], 0)

    def test_exact_funding_lookback(self):
        end = a.START + 8*a.HOUR
        for age, missing in [(0,1), (1,0), (16,0), (17,1)]:
            self.assertEqual(a.carry({end-age*a.HOUR}, a.START, end)['uncovered'], missing)
        self.assertEqual(a.carry(set(), a.START, end-1)['settlements'], 0)

    def test_missing_or_malformed_inputs(self):
        stamp = str(a.FIRST)
        for rows in [[f'OTHER|{stamp}'], [f'BTCUSD|{stamp}.001'], [f'BTCUSD|{stamp}']*2,
                     [f'BTCUSD|{a.LAST}'], [f'FUNDING:BTCUSD|{a.CUTOFF}']]:
            with self.assertRaises(ValueError):
                a.report([str(a.CUTOFF), *rows])
        with self.assertRaises(ValueError):
            a.report([stamp, f'BTCUSD|{stamp}'])

    def test_no_study_execution_or_price_access(self):
        with patch.object(a.subprocess, 'run') as call:
            a.snapshot()
            sql = call.call_args.kwargs['input'].lower()
            self.assertIn('read only', sql)
            self.assertIn('delta:api.india.delta.exchange', sql)
            for field in ('trade ', 'close', 'high', 'low', 'volume', 'open,', 'select *'):
                self.assertNotIn(field, sql)

    def test_projection_and_market_isolation(self):
        lines = [str(a.FIRST)] + [f'BTCUSD|{t}' for t in range(a.WARM, a.FIRST, 300)]
        btc, gold = a.report(lines)['markets']
        self.assertEqual(btc['B']['completed_hours'], 0)
        self.assertEqual(btc['B']['repair_needed'], [])
        self.assertEqual(gold['B']['repair_needed'], ['B2','B5'])
        self.assertTrue(gold['K']['locked'])

    def test_boundary_and_distinct_dependencies(self):
        stamps = set(range(a.WARM, a.LAST, 300))
        stamps.remove(a.FIRST)
        data = a.market('BTCUSD', stamps, set(), a.CUTOFF)
        self.assertEqual(data['B']['missing_boundaries'], [a.iso(a.FIRST)])
        self.assertFalse(data['K']['locked'])
        self.assertEqual(data['B']['repair_needed'], ['B2','B5'])
        stamps.add(a.FIRST)
        stamps.remove(a.FIRST-3*a.DAY-a.HOUR-300)
        gaps = a.dependencies('BTCUSD', stamps, a.FIRST+a.HOUR)
        self.assertEqual(gaps, {'B2':0, 'B5':1})
