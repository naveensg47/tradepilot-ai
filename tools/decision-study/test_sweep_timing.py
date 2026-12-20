import unittest
from sweep_timing import entries, replay, net


class Timing(unittest.TestCase):
    def test_delay_and_limit(self):
        self.assertEqual(entries(1, (98,103,95,102), [(102,104,101,103),(105,106,99,100)]),
                         (102,100,105))
        self.assertEqual(entries(-1, (102,105,98,98), [(101,102,98,99)]*3),
                         (101,101,None))
        self.assertEqual(entries(1, (98,103,95,102), [(103,104,101,102)]*3),
                         (103,None,None))
        self.assertEqual(net('BTCUSD', 1, None, 100, 1), 0)

    def test_truncated_and_duplicate(self):
        rows = [f'BTCUSD,{i*300},10,11,9,10' for i in range(20)]
        rows.append('BTCUSD,6000,9,12,8,11')
        self.assertEqual(list(replay(rows))[0][4:7], (1,0,0))
        with self.assertRaises(ValueError):
            list(replay(rows + rows))
