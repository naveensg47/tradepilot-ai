from collections import Counter, defaultdict
import unittest

from plan_conversion import END, START, execution, path, report, summarize


def plan(**kw):
    return dict(dict(symbol='BTCUSD', copies=1, created=START, expiry=START+180,
                     closed=START+180, verified=True, retry=False, status='EXPIRED',
                     detail='timeout', direction='LONG', atr=2, armed=95, stop=90,
                     target=110, trigger=100), **kw)


class Plans(unittest.TestCase):
    def test_no_partial_or_incomplete_bars(self):
        bars={START:(95,101),START+60:(95,99)}
        self.assertEqual(path(plan(),bars,START+1,START+179),('no_touch',None,1))
        self.assertEqual(path(plan(),bars,START,START+180)[0],'missing')
        self.assertEqual(path(plan(),bars,START+1,START+60)[0],'no_full_minute')
        self.assertEqual(path(plan(),bars,END-60,END+60)[0],'censored')

    def test_first_event_and_invalidation(self):
        bars={START:(89,99), START+60:(91,100)}
        self.assertEqual(path(plan(),bars,START,START+120)[0],'stop_first')
        self.assertEqual(path(plan(),bars,START,START+120,True)[0],'touch')
        bars[START]=(89,101)
        self.assertEqual(path(plan(),bars,START,START+120)[0],'ambiguous')
        self.assertEqual(path(plan(stop=96),bars,START,START+120)[0],'touch')

    def test_short_and_pullback(self):
        bars={START:(100,106)}
        short=plan(direction='SHORT',armed=105,stop=110,target=90)
        self.assertEqual(path(short,bars,START,START+60),('touch',START+60,None))
        self.assertEqual(path(plan(armed=105),bars,START,START+60)[0],'touch')

    def test_timeout_is_not_a_chase(self):
        bars={START+i*60:(95,99) for i in range(18)}
        bars[START+17*60]=(95,100)
        rows=[plan(),plan(detail='jump',closed=START+30),plan(retry=True),
              plan(verified=False),plan(closed=END)]
        data=summarize('BTCUSD',{},rows,bars)
        self.assertEqual(data['groups']['timeout_transition'],{'no_touch to touch':1})
        self.assertEqual(data['groups']['state'],{'EXPIRED_timeout':1,'EXPIRED_jump':1,'censored':1})
        self.assertEqual(data['metrics']['remaining_atr']['median'],.5)

    def test_trigger_is_not_a_signal(self):
        row=plan(status='FIRED',closed=START+61,detail='unknown',verdict=None,shared=False,
                 decision_ok=True,decided=START+62,outcome='SKIPPED',gate='ORDER_FLOW_AGAINST')
        data=summarize('BTCUSD',{},[row],{START:(92,100)})
        self.assertEqual(data['groups']['conversion'],{'armed':1,'fired':1})
        self.assertEqual(data['metrics']['bar_end_to_claim_seconds']['median'],1)
        row['shared']=True
        self.assertEqual(execution(row,defaultdict(Counter),{}),'unverified_decision')

    def test_adjustment_and_clock_guards(self):
        row=plan(closed=START+60,verdict=None,shared=False,decision_ok=True,decided=START+61,
                 outcome='SIGNAL',checked=START+62,mode='EXCHANGE',allowed=True,ordered=START+63,
                 trade_ok=True,later=False,filled=1,contracts=2,opened=START+70,fill=None)
        for changes, result in [({},'fill_without_price'),({'opened':START},'invalid_fill'),
                                ({'fill':110},'nonpositive_room'),({'filled':3},'invalid_fill')]:
            self.assertEqual(execution(dict(row,**changes),defaultdict(Counter),defaultdict(list)),result)

    def test_ambiguous_and_duplicate(self):
        with self.assertRaises(ValueError):
            summarize('BTCUSD',{},[plan(copies=2)],{})
        with self.assertRaises(ValueError):
            list(report(['["BTCUSD",1796947200,1,2]']*2))
