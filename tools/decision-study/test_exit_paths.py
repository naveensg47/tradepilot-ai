"""Fixed-path controls using synthetic prices only."""
import unittest
from exit_paths import START, mark, retention, paired, simulate, reference


class Paths(unittest.TestCase):
    def setUp(self):
        self.bars = {START+i*300:(3000,3001,2999,3000) for i in range(-16,26)}
        self.r = dict(symbol='XAUTUSD',direction='LONG',fill=3000,partial_event=False,
                      partial_size=0,managed=True,opened=START+10,closed=START+1200,
                      frame='5m',hold_frame='5m',candle=START-300,decided=START+1,
                      stop=2990,target=3010,pnl=-2,units=1,target_hit=False)

    def test_only_complete_interior_closes(self):
        self.bars[START]=(3000,4000,3000,4000)
        self.bars[START+900]=(3000,4000,3000,4000)
        self.assertLess(mark(self.r,self.bars,{}),0)
        self.bars[START+600]=(3000,3010,3000,3010)
        result = retention([self.r],self.bars,{})
        self.assertEqual(result['finished_nonpositive'],1)
        del self.bars[START+300]
        self.assertEqual(mark(self.r,self.bars,{}),'gap')

    def test_missing_shift_and_partial(self):
        self.assertEqual(mark(dict(self.r,partial_event=True),self.bars,{}),'partial')
        self.assertEqual(mark(dict(self.r,partial_size=None),self.bars,{}),'unknown partial status')
        self.assertEqual(paired(dict(self.r,fill=None),self.bars,{}),'missing shift')
        self.assertEqual(paired(dict(self.r,closed=START+299),self.bars,{}),'closed before replay open')

    def test_paired_stop_first(self):
        self.bars[START+600]=(3000,3012,2989,3005)
        start,end,clock,stop,bracket=paired(self.r,self.bars,{})
        self.assertEqual((start,end),(START+300,START+7200))
        self.assertEqual(stop,bracket)
        self.assertLess(stop[0],clock[0])
        self.assertEqual(stop[1],'stop')

    def test_gap_and_short_limit_penetration(self):
        def short():
            return simulate('XAUTUSD',self.bars,{},START,START+600,-1,2,3010,2990)
        self.bars[START+300]=(3000,3001,2990,3000)
        self.assertEqual(short()[1],'time')
        self.bars[START+300]=(3000,3001,2989,3000)
        self.assertEqual(short()[1],'target')
        self.bars[START+300]=(3020,3020,2999,3000)
        self.assertLess(short()[0],-20)

    def test_missing_random_history_is_not_a_zero_return(self):
        self.assertIsNone(reference(self.r,self.bars,{},START,START+600))

    def test_funding_only_through_actual_simulated_exit(self):
        bars={28200:(3000,3012,2999,3000),28500:(3000,3001,2999,3000)}
        args=('XAUTUSD',bars,{},28200,28800,1,2)
        self.assertEqual(simulate(*args)[2],1)
        self.assertEqual(simulate(*args,2990,3010)[2],0)
