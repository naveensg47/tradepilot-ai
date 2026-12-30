"""Synthetic checks only. Execute the same compiled Java rule used by the report."""
import unittest

from study import START, compare, exclusion, history, outcome, record, weights, without_best_day


def trade(i, value=-1, setup='A', **changes):
    at=START+100+i*100
    row=dict(symbol='BTCUSD', origin='AI', setup=setup, style='SCALP', sequence_no=i,
             checked=at, created=at+1, opened=at+2, closed=at+5, updated=at+6,
             ledger_r=str(value), net=value, stress=value-0.1, day=i, pnl=value,
             entry=100, exit=100+value+0.1, units=1, fees=0.1, risk=1, direction='LONG',
             status='CLOSED', authorized=True, aligned_side=True, aligned_plan=True,
             over_risk=False, filled=1, contracts=1, provisional=False, later=False)
    return {**row, **changes}


class StudyTests(unittest.TestCase):
    def test_history_has_no_lookahead_and_is_bounded(self):
        current=trade(110)
        rows=[trade(i) for i in range(70)] + [
            trade(80, updated=current['checked']),trade(81,closed=current['checked']),
            trade(82,symbol='XAUTUSD'),trade(83,origin='FIXED'),current,trade(111)]
        self.assertEqual([p['sequence_no'] for p in history(rows,current)],list(range(69,9,-1)))

    def test_exact_minimum_and_fallback(self):
        same=[trade(i) for i in range(8)]
        others=[trade(i,1,'B') for i in range(8,18)]
        rows=same+others+[trade(19),trade(20,style=None),trade(21,origin='PLAN')]
        choices=weights(rows)
        self.assertEqual(choices[7],(1,1,False))
        self.assertEqual(choices[8],(.5,.5,False))
        self.assertEqual(choices[18],(1,.5,True))
        self.assertFalse(choices[19][2])
        self.assertFalse(choices[20][2])
        self.assertEqual(choices[18], weights(rows[:18]+[trade(19,999)])[18])

    def test_strategy_identity_and_restoration(self):
        history_rows=[trade(i, origin='ADOPTED',fingerprint='first') for i in range(8)]
        rest=[trade(i,1,origin='ADOPTED',fingerprint='second') for i in range(8,18)]
        self.assertEqual(weights(history_rows+rest)[-1],(1,1,True))
        self.assertEqual(weights(history_rows+rest+[trade(20,origin='ADOPTED',fingerprint='first')])[-1],
                         (1,.5,True))

    def test_controls_and_randomization(self):
        rows=[trade(i) for i in range(8)]+[trade(i,1,'B') for i in range(8,18)]+[trade(18)]
        result=compare(rows)
        self.assertEqual(result['status'],'insufficient')
        self.assertGreater(result['changed'],0)
        self.assertEqual(result,compare(rows))
        self.assertEqual(result['alternative_R']-result['baseline_R'],result['delta_R'])
        self.assertIsNone(compare(rows[:3])['random_tail'])
        self.assertEqual(compare([trade(1,origin='FIXED')])['eligible'],0)

    def test_net_fees_funding_and_days(self):
        item=trade(0,1)
        self.assertIsNone(exclusion(item))
        end=(START//28800+1)*28800
        item.update(closed=end,updated=end)
        result=outcome(item,{end-3600:.001})
        self.assertAlmostEqual(result['net'],.9)
        self.assertAlmostEqual(result['stress'],.8)
        self.assertAlmostEqual(record([result])['gross_R'],1.1)
        self.assertIsNone(record([result])['net_without_best_day_R'])
        self.assertEqual(without_best_day([trade(1),trade(1),trade(2)],[1,3,-2]),-2)

    def test_unsupported_results_are_not_losses(self):
        for fields in [dict(origin='UNKNOWN'),dict(provisional=True),dict(pnl=9),dict(fees=None),
                       dict(authorized=False),dict(later=True),dict(risk=0),dict(aligned_plan=False)]:
            self.assertIsNotNone(exclusion(trade(2,**fields)))
        self.assertIsNone(record([]))
