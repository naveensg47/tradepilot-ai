from decimal import Decimal
import unittest
from unittest.mock import patch
import refresh as r

KEY = ('BTCUSD','5m')


def row(t, **kwargs):
    return dict(dict(time=t, open=1, high=2, low=1, close=Decimal('1.234567890123456789')), **kwargs)


class RefreshTests(unittest.TestCase):
    def test_filter_end_and_present(self):
        values = r.collect(KEY,{0,600},lambda *_: [row(t) for t in [900,600,300,0,0]])
        self.assertEqual(set(values), {0,600})
        self.assertEqual(values[0][-2:], (Decimal('1.234567890123456789'),0))

    def test_sparse_pages(self):
        calls = []
        def get(key, start, stop):
            calls.append((start,stop))
            return []
        with patch.object(r.time,'sleep'):
            self.assertEqual(r.collect(KEY,{0,300,300*3000},get), {})
        self.assertEqual(calls, [(0,1999*300),(300*3000,300*3001)])

    def test_invalid_pages(self):
        for rows in ([row(1)], [row(0,low=0)], [row(0,high=1)], [row(0,volume=-1)],
                     [row(0,close='NaN')], [row(0),row(0,close=1)]):
            with self.assertRaises(ValueError):
                r.collect(KEY,{0},lambda *_: rows)

    def test_funding_accepts_negative(self):
        record = row(0,open=-1,low=-2,high=0,close=-1,volume=None)
        self.assertIn(0,r.collect(('FUNDING:XAUTUSD','1h'),{0},lambda *_:[record]))

    def test_check_mode_is_offline(self):
        with patch.object(r,'snapshot',return_value=(r.WARM,r.defaultdict(set),r.defaultdict(set))), \
             patch.object(r,'insert') as insert, patch('builtins.print'):
            r.run(False,lambda *_:self.fail())
            insert.assert_not_called()

    def test_retry_keeps_only_residual(self):
        calls = []
        def get(key,start,stop):
            calls.append((start,stop))
            if len(calls)==1:
                return [row(30000)]
            return [row(30000,close=1), row(30300), row(30600)]
        rows = r.recover(KEY,{30000,30300},get)
        self.assertEqual(set(rows), {30000,30300})
        self.assertEqual(rows[30000][3], row(30000)['close'])
        self.assertLess(calls[1][0], 30000)
        self.assertGreater(calls[1][1], 30600)
