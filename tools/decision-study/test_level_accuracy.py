import unittest
import level_accuracy as a


class Calls(unittest.TestCase):
    def test_same_level_uses_actual_production_scorer(self):
        calls = [(1,100,'BREAK',102),(2,100,'BREAK',102),(3,100,'TURN_BACK',98)]
        bars = {0:(100,105,95,100),300:(99,100,97,99),600:(99,99,97,98)}
        self.assertEqual(a.native_score('BTCUSD',calls,bars), [(calls[2],'RIGHT',900)])
        self.assertEqual(a.strict(calls[2],bars,900,.5),'correct')

    def test_fake_break_needs_prior_penetration(self):
        call = (0,100,'FAKE_BREAK',98)
        b = {0:(99,100,99,100),300:(100,101,97,98)}
        self.assertEqual(a.strict(call,b,600,.5),'ambiguous')
        b[0] = (99,101,99,100)
        self.assertEqual(a.strict(call,b,600,.5),'correct')
        self.assertEqual(a.strict((0,100,'TURN_BACK',98),b,600,.5),'incorrect')

    def test_no_evidence_and_single_day_hold(self):
        self.assertFalse(a.summarize([],{},.5)['screen'])
        calls = [((0,100,'BREAK',102),'RIGHT',300)]*50
        self.assertFalse(a.summarize(calls,{},.5)['screen'])
        self.assertEqual(a.day_test({1:2,2:3}), (2,.25))
