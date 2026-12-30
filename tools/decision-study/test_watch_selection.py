import unittest

import watch_selection as w
from watch_selection import DAY, HOUR, START, END, Moment

BTC = 'BTCUSD'


def read(t, plan=True, **changes):
    return dict(dict(symbol=BTC, boundary=t, decided=t+20, timeframe='5m', model=True,
                     judged=True, proposed=plan, armed=False, trade=False, direction=None,
                     price=100), **changes)


def history():
    bars = {START-i*DAY-300:(90,90,90,90) for i in range(50)}
    bars.update({t:(100,102,99,100) for t in range(START-HOUR,START+9*HOUR,300)})
    return bars


class WatchTests(unittest.TestCase):
    def test_earliest_before_label(self):
        rows = [read(START),read(START,trade=True,decided=START+1),
                read(START+HOUR,False,armed=True),read(START+2*HOUR,False,direction='LONG')]
        chosen, excluded = w.select(BTC,rows,history())
        self.assertEqual(chosen,[])
        self.assertEqual(excluded,dict(repeat=1,not_explicit_false=1,ambiguous=2))

    def test_timing_and_overlap(self):
        rows = [read(START,decided=START),read(START+3300,False),read(START+HOUR,False),
                read(START+2*HOUR, decided=START+2*HOUR+300),read(END-HOUR)]
        chosen, excluded = w.select(BTC,rows,history())
        self.assertEqual([m.entry for m in chosen],[START+300,START+HOUR+300])
        self.assertEqual(excluded,dict(overlap=1,outside_scope=2))

    def test_context_and_market(self):
        for changes in [dict(symbol='XAUTUSD'),dict(price=101),dict(model=False),
                        dict(judged=False),dict(trade=None),dict(timeframe='1h')]:
            self.assertFalse(w.select(BTC,[read(START,**changes)],history())[0])
        bars=history()
        del bars[START-49*DAY-300]
        self.assertFalse(w.select(BTC,[read(START)],bars)[0])

    def test_no_future_inputs_for_selection(self):
        bars=history()
        rows=[read(START),read(START+HOUR,False)]
        before=w.select(BTC,rows,bars)
        after=w.select(BTC,rows,{t:b for t,b in bars.items() if t<START+HOUR})
        self.assertEqual(before,after)

    def test_match_constraints(self):
        p=Moment(START,True,1,1)
        d=Moment(START+HOUR,False,1,2)
        self.assertEqual(w.match([p,d]),[(p,d)])
        for other in [Moment(START+HOUR,False,1,2.01),Moment(START+HOUR,False,-1,1),
                      Moment(START+8*HOUR,False,1,1),Moment(START+DAY,False,1,1)]:
            self.assertEqual(w.match([p,other]),[])
        best=Moment(START+2*HOUR,False,1,1)
        self.assertEqual(w.match([p,d,best]),[(p,best)])

    def test_drop_without_rematching(self):
        bars=history()
        del bars[START+2*HOUR]
        result=w.study(BTC,[read(START),read(START+HOUR,False),read(START+3*HOUR,False)],bars,{})
        self.assertEqual(result['matched'],1)
        self.assertEqual(result['dropped'],{'price_gap':1})
        self.assertEqual(result['scored'],0)
        self.assertEqual(result['status'],'insufficient')

    def test_funding_and_stress(self):
        m=Moment(START+7*HOUR,True,1,1)
        path=[(100,101,99,100)]*12
        self.assertIsNone(w.net(BTC,m,path,{},1))
        rates={START+7*HOUR:.001}
        self.assertAlmostEqual(w.net(BTC,m,path,rates,1),-2-.118-.101)
        self.assertLess(w.net(BTC,m,path,rates,2),w.net(BTC,m,path,rates,1))
        short=Moment(m.close,False,-1,1)
        self.assertAlmostEqual(w.net(BTC,short,path,rates,1),-2-.118+.099)

    def test_thresholds_and_concentration(self):
        days=[i%12 for i in range(30)]
        good=[(2,1,1,0)]*30
        self.assertEqual(w.summarize(days,good)['status'],'fresh_research_only')
        self.assertEqual(w.summarize(days[:-1],good[:-1])['status'],'insufficient')
        self.assertEqual(w.summarize([1]*30,good)['status'],'insufficient')
        self.assertEqual(w.summarize(days,[(2,1,-1,-2)]*30)['status'],'hold')
        concentrated=[(100,0,99,0)]+[(1,2,1,2)]*29
        self.assertLess(w.summarize(days,concentrated)['total_without_best_day'],0)
