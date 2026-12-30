import unittest
from unittest.mock import patch
import decision_shadow as s


class Shadow(unittest.TestCase):
    def test_clock_and_outcome_isolation(self):
        t = s.SPLIT
        rows = [('BTCUSD','5m',t+300,'LONG'), ('BTCUSD','5m',t+3300,'SHORT'),
                ('XAUTUSD','5m',t,'declined'), ('BTCUSD','5m',s.END,'LONG')]
        with patch('decision_shadow.prepare', return_value={'trend':'LONG'}) as prepare:
            events = list(s.snapshot('BTCUSD', rows, {}))
        self.assertEqual(prepare.call_count, 1)
        self.assertEqual(prepare.call_args.args[:2], ('BTCUSD', t))
        self.assertEqual(len(events), 2)
        self.assertEqual(events[0]['context'], events[1]['context'])
        self.assertEqual(s.summarize(events), {'distinct_hours':1, 'calls':2,
                                               'covered':2, 'along':1, 'against':1})

    def test_gaps_do_not_create_false_advice(self):
        events = list(s.snapshot('XAUTUSD', [('XAUTUSD','5m',s.SPLIT,'SHORT')], {}))
        self.assertIsNone(events[0]['context'])
        self.assertEqual(s.summarize(events), {'distinct_hours':0, 'calls':1, 'missing':1})

    def test_future_mutation_cannot_change_context(self):
        t = s.SPLIT
        bars = {t-i*300:(50000-i,)*4 for i in range(1, 58*288)}
        for market in s.DEV:
            bars[t] = (100,)*4
            before = s.prepare(market, t, bars, s.ranking(market))
            bars[t] = (100000,)*4
            self.assertEqual(before, s.prepare(market, t, bars, s.ranking(market)))
            self.assertNotIn('order', before)
