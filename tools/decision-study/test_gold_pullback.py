import unittest
from gold_pullback import pullback


class Reclaim(unittest.TestCase):
    def setUp(self):
        self.bars = {-300*i: (100, 100, 100, 100) for i in range(1, 242)}
        self.bars[-3900] = (102, 102, 102, 102)
        self.bars[-300] = (100, 102, 100, 102)

    def test_both_sides_and_no_future(self):
        self.bars[0] = (2, 2, 2, 2)
        self.assertTrue(pullback(0, self.bars, 1)[0])
        self.assertFalse(pullback(0, self.bars, -1)[0])
        self.bars[-3900] = self.bars[-300] = (98, 98, 98, 98)
        self.assertTrue(pullback(0, self.bars, -1)[0])

    def test_requires_touch_and_recovery(self):
        for i in range(1, 13):
            self.bars[-300*i] = (102, 102, 102, 102)
        self.assertFalse(pullback(0, self.bars, 1)[0])
        self.bars[-300] = (99, 102, 99, 99)
        self.assertFalse(pullback(0, self.bars, 1)[0])
