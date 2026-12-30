import unittest
import blocked_levels as b


class Levels(unittest.TestCase):
    def setUp(self):
        self.row = dict(symbol='BTCUSD',boundary=0,decided=2,setup_direction='LONG',
                        setup_target=50100,price=50000,levels_above=[],levels_below=[])
        self.bars = {i*300:(50000,50100,49999,50000) for i in range(-1,13)}

    def check(self, **changes):
        return b.evaluate(dict(self.row,**changes),self.bars,{})

    def test_no_profit_from_the_break_candle(self):
        self.bars[300] = (50000,50200,49999,50200)
        self.bars[600] = (50200,50200,49999,50000)
        r = self.check()
        self.assertEqual(r['entry'],600)
        self.assertLess(r['after'][0],-250)

    def test_touch_and_last_break_are_not_entries(self):
        first = self.check()
        self.assertTrue(first['touched'])
        self.assertIsNone(first['entry'])
        self.bars[3600] = (50000,50200,49999,50200)
        last = self.check()
        self.assertIsNone(last['after'])
        stats = b.metrics([first,last])
        self.assertEqual((stats['broke'],stats['entered'],stats['per_opportunity']),(1,0,0))
        self.assertIsNone(stats['continuation'])

    def test_gap_invalidation_and_close(self):
        self.assertEqual(self.check(price=49999),'unverified close')
        self.assertEqual(self.check(setup_target=0),'missing or invalid setup')
        self.bars[300] = (50100,50200,50000,50100)
        self.assertEqual(self.check(),'already through')
        del self.bars[600]
        self.assertEqual(self.check(),'incomplete path')

    def test_short_and_price_label_collision(self):
        self.bars[300] = (50000,50000,49800,49800)
        levels = [dict(price=49900,kind=kind) for kind in ('SWING_LOW','TODAY_LOW')]
        r = self.check(setup_direction='SHORT',setup_target=49900,levels_below=levels)
        self.assertEqual((r['kind'],r['entry']),('ambiguous',600))
        self.assertEqual(b.kind(self.row,1,50100),'unknown')

    def test_missing_control_is_a_hold(self):
        self.assertFalse(b.controls('BTCUSD',{}, {},[])['screen'])
        with self.assertRaises(ValueError):
            b.report('BTCUSD',[],{}, {})
