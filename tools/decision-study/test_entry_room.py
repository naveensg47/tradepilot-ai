import unittest
from entry_room import quote, room_summary, attribution


class Room(unittest.TestCase):
    def test_both_sides_and_limit_fee(self):
        self.assertLess(quote('BTCUSD',50000,50050,1)[1],0)
        self.assertLess(quote('BTCUSD',50000,49950,-1)[1],0)
        self.assertGreater(quote('BTCUSD',50000,50050,1,True)[1],0)

    def test_invalid_never_flat(self):
        for value in (None, float('nan'), 0, 50001):
            self.assertIsNone(quote('BTCUSD',50000,value,-1))
        self.assertEqual(room_summary([None])['usable'],0)
        self.assertNotIn('nonpositive',room_summary([]))

    def test_cost_attribution_and_failure(self):
        r = dict(symbol='BTCUSD',trade=False,armed=False,proposed=False,direction=None)
        args = (r,(0,(1,1)),[(50000,50002,50000,50001)])
        result = attribution([(*args,(-60,60,-1,1,0))])
        self.assertEqual(result['gross_to_loss'],1)
        with self.assertRaises(ValueError):
            attribution([(*args,(-61,60,-1,1,0))])
