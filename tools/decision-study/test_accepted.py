import unittest
from accepted import START, END, exclusion, net, mechanism, alignment, invalidation, at_fill, stats, load


class Accepted(unittest.TestCase):
    def setUp(self):
        self.r = dict(strategy=False, retry=False, allowed=True, matched=True,
                      affirmative=True, plan=False, plan_origin=False, units=.1, fees=.2,
                      pnl=-.1, venue_entry=100, venue_exit=101, direction='LONG',
                      status='CLOSED', decided=START,created=START+600,opened=START+900,
                      closed=START+1800,thesis=START,thesis_stop=98,stop=99,fill=100)

    def test_positive_provenance_required(self):
        self.assertIsNone(exclusion(self.r))
        for change in [dict(strategy=True),dict(retry=True),dict(allowed=False),dict(plan=True),
                       dict(affirmative=False),dict(closed=END),dict(units=0),dict(matched=False)]:
            self.assertIsNotNone(exclusion(dict(self.r,**change)))
        self.assertIsNone(exclusion(dict(self.r,plan=True,plan_origin=True,affirmative=False)))

    def test_commission_once(self):
        self.assertEqual(net(self.r),-1)
        self.assertEqual(mechanism(self.r),'fees consumed gross')
        self.assertEqual(mechanism(dict(self.r,fees=1)),'unreconciled')
        self.assertEqual(mechanism(dict(self.r,fees=None)),'unknown components')

    def test_clock_and_missing_history(self):
        bars = {START:(100,)*4,START+300:(99,)*4,START+600:(90,)*4}
        self.assertEqual(invalidation(self.r,bars),'intact')
        bars[START+300]=(97,)*4
        self.assertEqual(invalidation(self.r,bars),'crossed')
        del bars[START]
        self.assertEqual(invalidation(self.r,bars),'unknown')
        self.assertEqual(invalidation(dict(self.r,thesis=START+500),bars),'no full bar')

    def test_opposition_is_not_a_stop_breach(self):
        r = dict(self.r,local_side='DOWN',higher_side='DOWN')
        self.assertEqual(alignment(r),'opposed')
        self.assertEqual(at_fill(r),'inside')
        self.assertEqual(at_fill(dict(r,fill=None)),'unknown')
        self.assertEqual(at_fill(dict(r,direction='SHORT')),'beyond stop')

    def test_intervals_and_duplicate_guard(self):
        self.assertEqual(stats([]),{'n':0})
        self.assertGreater(stats([self.r])['win95'][1],.7)
        with self.assertRaises(ValueError):
            load(['{"copies":2}'])
