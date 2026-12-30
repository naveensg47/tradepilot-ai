from dataclasses import replace
import unittest

import flow_recovery as q

T = q.START
IDEA = q.Idea(T,True,1,.01,100,90,115,T+3600)
BARS = [(100,104,99,103)]*12


def row(t=T, veto=True, **changes):
    return dict(dict(created=t,claimed=t,decided=t,expiry=t+3600,reviewed=None,
                     direction='LONG',atr=1,armed=100,stop=90,trigger=100,target=115,
                     gate='ORDER_FLOW_AGAINST' if veto else None,
                     outcome='SKIPPED' if veto else 'SIGNAL'),**changes)


class FlowTests(unittest.TestCase):
    def test_review_and_overlap(self):
        rows = [row(reviewed=T+299,waited_ms=1000,review_ok=True),row(T+600,False),
                row(T+3900,False),row(q.END-3600)]
        kept, counts = q.select(rows)
        self.assertEqual([m.start for m in kept],[T+600,T+4200])
        self.assertEqual(counts,dict(overlap=1,boundary=1))

    def test_exclusions(self):
        rows = [row(stop=101), row(atr=0), row(gate='OTHER'),row(outcome='SIGNAL'),
                row(claimed=T-1),row(reviewed=T,review_ok=False)]
        self.assertEqual(q.select(rows)[1],dict(invalid_levels=2,other_or_conflicting=2,
                                               clock=1,review=1))

    def test_entry_guards(self):
        for op,reason in [(90,'outside'),(105,'time'),(106,'chase'),(115,'outside')]:
            bars=[(op,op,op,op)]+BARS[1:]
            self.assertEqual(q.replay('BTCUSD',IDEA,bars,{}).reason,reason)
        self.assertEqual(q.replay('BTCUSD',replace(IDEA,expiry=T+900),BARS,{},True).reason,'expired')

    def test_confirmation_uses_first_bar_and_waits(self):
        bars = [BARS[0],(102,103,98,99),(104,104,101,103)]+BARS[3:]
        value=q.replay('BTCUSD',IDEA,bars,{},True)
        self.assertTrue(value.entered)
        self.assertAlmostEqual(value.net,102-105-.00059*(105+102))
        bars[1]=(102,116,98,99)
        self.assertEqual(q.replay('BTCUSD',IDEA,bars,{},True).reason,'prior_boundary')
        bars[1]=BARS[0]
        bars[0]=(104,104,101,103)
        self.assertEqual(q.replay('BTCUSD',IDEA,bars,{},True).reason,'unconfirmed')

    def test_same_bar_and_adverse_gap(self):
        result=q.replay('BTCUSD',IDEA,[(100,115,89,103)]+BARS[1:],{})
        self.assertEqual(result.reason,'both_stop_first')
        self.assertAlmostEqual(result.net,89-101-.00059*190)
        self.assertAlmostEqual(result.stress,88-102-.00118*190)
        short=replace(IDEA,side=-1,stop=110,target=85)
        result=q.replay('BTCUSD',short,[BARS[0],(115,116,112,113)]+BARS[2:],{})
        self.assertAlmostEqual(result.net,99-116-.00059*215)
        result=q.replay('BTCUSD',short,[BARS[0],(80,82,79,81)]+BARS[2:],{})
        self.assertAlmostEqual(result.net,99-86-.00059*185)

    def test_funding(self):
        idea=replace(IDEA,time=T+7*q.HOUR,expiry=T+9*q.HOUR)
        self.assertIsNone(q.replay('BTCUSD',idea,BARS,{}))
        net=q.replay('BTCUSD',idea,BARS,{T+7*q.HOUR:.001}).net
        self.assertAlmostEqual(net,102-101-.00059*203-.101)

    def test_no_rematching_missing_history(self):
        rows=[row(),row(T+3600,False),row(T+7200,False)]
        bars={t:BARS[0] for t in range(T+300,T+11100,300)}
        del bars[T+3900]
        result=q.study('BTCUSD',rows,bars,{})
        self.assertEqual(result['matched_before_prices'],1)
        self.assertEqual(result['matched_signal_minus_veto']['n'],0)
        self.assertEqual(result['excluded']['price_gap'],1)
        self.assertEqual(result['immediate_signal']['n'],1)

    def test_thresholds_and_inactive(self):
        samples=[(i%12,1,1,True) for i in range(30)]
        self.assertEqual(q.contrast(samples)['status'],'fresh_research_only')
        self.assertEqual(q.contrast(samples[:-1]+[(11,0,0,False)])['status'],'insufficient')
        self.assertEqual(q.contrast([(i,1,-1,True) for i in range(30)])['status'],'hold')
        self.assertIsNone(q.contrast([])['p'])

    def test_saved_costs_are_not_skill(self):
        samples=[(i%12,1,1,True) for i in range(30)]
        for move,status in [(0,'hold'),(1,'hold'),(-1,'fresh_research_only')]:
            result=q.contrast(samples)
            q.beyond_costs(result,[(i%12,move) for i in range(30)])
            self.assertEqual((result['status'],result['before_cost_points']),(status,-30*move))
        self.assertEqual(q.replay('BTCUSD',IDEA,BARS,{}).gross,3)
