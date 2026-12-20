import unittest
from price_improvement import D, limit_price, filled, summarize


class Pricing(unittest.TestCase):
    def test_tick_rounding_penetration_and_expiry(self):
        for side in (1, -1):
            limit, tick = limit_price('XAUTUSD', side, 100)
            self.assertEqual(side*(100-limit), D('.15'))
            self.assertEqual(limit_price('BTCUSD', side, 100)[1], D('.5'))
            touch = [limit]*4
            cross = [limit-side*tick]*4
            self.assertFalse(filled(side, [touch]*3+[cross], limit, tick))
            self.assertTrue(filled(side, [cross], limit, tick))
            self.assertFalse(filled(side, [cross], limit, tick*2))

    def test_decomposition_and_missing_path(self):
        signal = (99, 102, 98, 100)
        rows = [None, (1,signal,[(100,105,99,102)]*12),
                (1,signal,[(100,105,100,102)]*12)]
        cut,n,fills,wins,base,limit,*_,pricing,selection = summarize('XAUTUSD',rows,1,1)
        self.assertEqual((cut,n,fills,wins),(1,2,1,1))
        self.assertAlmostEqual(limit-base,pricing+selection,places=5)
        self.assertLess(selection,0)
