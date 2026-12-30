import unittest

from lifecycle import decompose, quote, summarize


def event(kind, t):
    return dict(kind=kind, at=t, bid=2999, ask=3001, observed=t, received=t, exchange=t-1)


def order(**changes):
    row = dict(symbol='XAUTUSD', direction='LONG', status='CLOSED', later=False,
               decided=280, created=290, opened=310, closed=1000, expires=309,
               entry=3002, planned=3003, fill=3002, exit=3006, managed=True,
               partial_size=0, managed_exit=True, contracts=2, filled=2, units=1,
               fees=1, pnl=3, provisional=False, authorized=True, over_risk=False,
               aligned_plan=True, aligned_side=True,
               events=[event('SENT', 300), event('ACCEPTED', 301), event('FILLED', 310),
                       event('EXIT_SENT', 980), event('CLOSED', 1000)])
    row.update(changes)
    return row


class Lifecycle(unittest.TestCase):
    def report(self, r):
        return summarize([r], {600: (3002, 3012, 3000, 3011)}, {})

    def test_touch_and_mid_have_consistent_signs(self):
        self.assertEqual(decompose((9, 11), 1, 12), (1, 1, 2))
        self.assertEqual(decompose((9, 11), -1, 8), (1, 1, 2))
        self.assertEqual(decompose((9, 11), -1, 11), (1, -2, -1))

    def test_age_and_crossed_book(self):
        for change in [dict(exchange=0), dict(exchange=11), dict(bid=3002),
                       dict(ask=None), dict(received=12), dict(observed=None)]:
            self.assertIsNone(quote(dict(event('SENT', 10), **change)))

    def test_closed_round_trip(self):
        r = self.report(order())
        m = r['measurements']
        self.assertEqual(m['entry_from_mid']['mean'], 2)
        self.assertEqual(m['managed_exit_from_mid']['mean'], -6)
        self.assertEqual(m['first_seen_past_expiry_s']['mean'], 1)
        self.assertEqual(m['accepted_to_first_fill_seen_s']['mean'], 9)
        self.assertEqual(m['round_trip_fee_points']['mean'], 1)
        self.assertEqual(m['retained_positive_points']['mean'], 3)
        self.assertEqual(r['counts']['positive_peak'], 1)
        self.assertNotIn('sent_after_expiry', r['counts'])

    def test_gap_and_lost_gain(self):
        r = order(exit=3001, pnl=-2)
        self.assertEqual(self.report(r)['measurements']['retained_pct']['mean'], 0)
        self.assertIn('peak_excluded_gap', summarize([r], {}, {})['counts'])

    def test_provisional_partial_retry_and_bad_accounting(self):
        retry = order()
        retry['events'].append(event('EXIT_SENT', 990))
        for row in [order(partial_size=1), order(provisional=True), order(pnl=15),
                    order(fees=None), order(managed_exit=None), retry]:
            self.assertNotIn('managed_exit_from_mid', self.report(row)['measurements'])
        self.assertEqual(self.report(order(pnl=15))['counts']['unreconciled'], 1)

    def test_unknown_quote_not_zero_and_no_lookahead(self):
        for detail in [dict(exchange=None), dict(observed=320, received=320, exchange=319)]:
            r = order()
            r['events'][0].update(detail)
            self.assertNotIn('entry_from_mid', self.report(r)['measurements'])
        self.assertNotIn('entry_from_mid', self.report(order(planned=3002))['measurements'])

    def test_expiry_is_not_a_fill(self):
        r = order(status='EXPIRED', filled=0, opened=None,
                  events=[event('SENT',300),event('EXPIRED',325)])
        result = self.report(r)
        self.assertEqual(result['counts']['ended_unfilled'], 1)
        self.assertEqual(result['measurements']['send_to_unfilled_end_s']['mean'],25)
        self.assertNotIn('entry_from_mid', result['measurements'])

    def test_cutoff_and_uncertain_geometry(self):
        self.assertEqual(self.report(order(later=True))['measurements'], {})
        result = self.report(order(over_risk=True, aligned_plan=None, authorized=False))
        for field in ('over_risk_disagreement', 'aligned_plan_unknown', 'unverified_approval'):
            self.assertEqual(result['counts'][field], 1)
