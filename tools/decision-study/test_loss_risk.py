import unittest
import loss_risk as f


class Risk(unittest.TestCase):
    def setUp(self):
        self.bars = {i*300:(100,101,99,100) for i in range(-24,5)}
        self.bars[-900] = (100,103,97,100)
        self.r = dict(symbol='BTCUSD',direction='LONG',entry=100,stop=96,target=104,
                      thesis=0,created=900,decided=0,opened=10,closed=890)

    def test_predecision_only(self):
        a = f.geometry(self.r,self.bars)
        self.assertEqual(a[:2],('flag','beyond swing'))
        self.bars[0] = (100,500,1,100)
        self.assertEqual(a,f.geometry(dict(self.r,pnl=900),self.bars))
        self.assertEqual(f.geometry(dict(self.r,target=150),self.bars)[0],'clear')

    def test_confirmed_not_recent_and_short(self):
        self.bars[-300] = (100,102,98,100)
        self.assertEqual(f.swing(self.bars,0,1),97)
        self.assertEqual(f.swing(self.bars,0,-1),103)
        self.bars[-300] = (100,104,96,100)
        self.assertIsNone(f.swing(self.bars,0,1))

    def test_wick_boundary_and_gap(self):
        self.assertEqual(f.stop_path(self.r,self.bars),'no observed touch')
        self.bars[0] = (100,101,95,100)
        self.assertEqual(f.stop_path(self.r,self.bars),'boundary only')
        self.bars[300] = self.bars[0]
        self.assertEqual(f.stop_path(self.r,self.bars),'full bar touch')
        del self.bars[600]
        self.assertEqual(f.stop_path(self.r,self.bars),'unknown')

    def test_freeze_plan(self):
        self.bars[900] = (100,101,95,96)
        self.assertEqual(f.stale(self.r,self.bars),'intact')
        self.bars[600] = self.bars[900]
        self.assertEqual(f.stale(self.r,self.bars),'crossed')
