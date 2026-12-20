import unittest
import json
from recovery import reclaim, review


class Recovery(unittest.TestCase):
    def test_reclaim_both_sides_next_open(self):
        for side in [-1, 1]:
            bars = [[100,110,90,100-side],[100,110,90,100+side]]+[[100+3*side,110,90,100+7*side]]*10
            self.assertEqual(reclaim(side, bars, 1), (2,3))
            row = dict(symbol='BTCUSD', fee='1', side=str(side), ai='0', bars=json.dumps(bars))
            result = review([row, dict(row, ai=''), dict(row, ai='1'), dict(row, bars='')])
            self.assertEqual((result['pairs'],result['excluded'],result['fills']), (1,1,1))
            self.assertEqual(result['immediate_same_fills'], 6)

    def test_expiry_and_missing(self):
        bars = [[100,102,98,99]]*4 + [[100,102,98,101]]*8
        self.assertEqual(reclaim(1, bars, 1), (None,0))
        with self.assertRaises(ValueError):
            reclaim(1, bars[:-1], 1)
        with self.assertRaises(ValueError):
            review([])
